package com.ffdl.webjudicial.historico.service;

import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in snapshot of five allowlisted catalogs for the historical review. */
@Service
@ConditionalOnProperty(name = "historico.preview.catalog-comparison.enabled", havingValue = "true")
public class HistoricalPreviewCatalogs {
    static final List<String> TABLES = List.of("juzgados", "oficiales", "tipos_juicio", "tipos_garantia", "estados");
    private static final String FINGERPRINT_VERSION = "sha256-v1";
    private static final int MAX_ROWS = 1_000;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final UUID originRef;

    public HistoricalPreviewCatalogs(DataSource source, Clock clock,
            @Value("${historico.preview.catalog-comparison.origin-ref:}") String originRef) {
        this.jdbc = new JdbcTemplate(source);
        this.clock = clock;
        this.originRef = originRef.isBlank() ? null : UUID.fromString(originRef);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public Snapshot snapshot() {
        return readSnapshot(TABLES);
    }

    Snapshot snapshotUnderCatalogLock(String catalog) {
        return TABLES.contains(catalog) ? readSnapshot(List.of(catalog)) : Snapshot.unavailable();
    }

    private Snapshot readSnapshot(List<String> tables) {
        var started = clock.instant();
        var catalogs = new HashMap<String, List<CatalogRow>>();
        for (String table : tables) {
            String finalState = table.equals("estados") ? "es_final" : "null::boolean";
            var values = jdbc.query("select id, nombre, " + finalState + " as final_state from public." + table
                            + " order by id limit ?", (row, index) -> new CatalogRow(row.getInt("id"),
                            row.getString("nombre"), row.getObject("final_state", Boolean.class)), MAX_ROWS + 1);
            if (values.size() > MAX_ROWS) return Snapshot.unavailable();
            catalogs.put(table, values);
        }
        return new Snapshot(started, originRef, catalogs);
    }

    public record CatalogRow(int id, String name, Boolean finalState) {
        @Override public String toString() { return "CatalogRow[redacted]"; }
    }

    public static final class Snapshot {
        private static final CatalogComparison NOT_CHECKED = new CatalogComparison(
                ComparisonStatus.NOT_CHECKED, false, 0, List.of(), List.of(), CatalogApplicability.NOT_CHECKED);
        private final CatalogSnapshotInfo info;
        private final HistoricalWorkbookReader normalization = new HistoricalWorkbookReader();
        private final Map<String, Map<String, List<Integer>>> matches = new HashMap<>();
        private final Map<String, Map<Integer, CatalogCandidate>> records = new HashMap<>();

        public Snapshot(Instant queriedAt, UUID originRef, Map<String, List<CatalogRow>> catalogs) {
            var digests = new ArrayList<CatalogDigest>();
            new TreeMap<>(catalogs).forEach((kind, values) -> {
                var ordered = values.stream().sorted(Comparator.comparingInt(CatalogRow::id)).toList();
                var byId = new HashMap<Integer, CatalogCandidate>();
                var content = new StringBuilder(FINGERPRINT_VERSION + "\0catalog\0" + kind + "\0");
                for (var row : ordered) {
                    // V1 frames the unnormalized name by its UTF-16 length and hashes the canonical string in UTF-8.
                    char marker = row.finalState() == null ? '-' : row.finalState() ? '1' : '0';
                    var canonical = row.id() + ":" + row.name().length() + ":" + row.name() + marker;
                    String fingerprint = hash(FINGERPRINT_VERSION + "\0record\0" + kind + "\0" + canonical);
                    byId.put(row.id(), new CatalogCandidate(kind, row.id(), row.name(), row.finalState(), fingerprint));
                    content.append(fingerprint);
                }
                records.put(kind, Map.copyOf(byId));
                matches.put(kind, ordered.stream().collect(Collectors.groupingBy(row -> normalization.normalize(row.name()),
                        Collectors.mapping(CatalogRow::id, Collectors.toUnmodifiableList()))));
                digests.add(new CatalogDigest(kind, hash(content.toString())));
            });
            this.info = queriedAt == null ? null : new CatalogSnapshotInfo("JUDICIAL_CATALOGS", queriedAt, originRef,
                    FINGERPRINT_VERSION, CatalogContinuity.UNVERIFIED, List.copyOf(digests));
        }

        public static Snapshot unavailable() { return new Snapshot(null, null, Map.of()); }
        public CatalogSnapshotInfo info() { return info; }
        public Optional<CatalogCandidate> candidate(String kind, int id) {
            return Optional.ofNullable(records.getOrDefault(kind, Map.of()).get(id));
        }

        public CatalogComparison compare(String kind, CatalogStatus status, SourceValue source) {
            if (info == null || !matches.containsKey(kind) || status != CatalogStatus.PENDING
                    || source == null || !"STRING".equals(source.type()))
                return NOT_CHECKED;
            var options = matches.get(kind)
                    .getOrDefault(normalization.normalize(source.original()), List.of());
            boolean exact = options.stream().map(id -> candidate(kind, id).orElseThrow().name())
                    .anyMatch(source.original()::equals);
            var comparison = switch (options.size()) {
                case 0 -> ComparisonStatus.NO_MATCH;
                case 1 -> exact ? ComparisonStatus.LITERAL : ComparisonStatus.PROPOSAL;
                default -> ComparisonStatus.MULTIPLE;
            };
            var evidence = options.stream().limit(5).map(id -> candidate(kind, id).orElseThrow()).toList();
            var applicability = switch (options.size()) {
                case 0 -> CatalogApplicability.NO_CANDIDATE;
                case 1 -> CatalogApplicability.BLOCKED_UNVERIFIED_CONTINUITY;
                default -> CatalogApplicability.AMBIGUOUS;
            };
            return new CatalogComparison(comparison, exact, options.size(), evidence.stream().map(CatalogCandidate::name).toList(),
                    evidence, applicability);
        }
    }
}
