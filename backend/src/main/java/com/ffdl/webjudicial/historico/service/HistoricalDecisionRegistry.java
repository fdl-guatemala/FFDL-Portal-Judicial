package com.ffdl.webjudicial.historico.service;

import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import com.ffdl.webjudicial.historico.service.HistoricalDecisionContinuity.Stamp;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewCatalogs.Snapshot;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewStore.Scope;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewStore.Stored;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("historical-decisions-lab")
@ConditionalOnProperty(name = "historico.decisions.enabled", havingValue = "true")
public class HistoricalDecisionRegistry {
    private static final String TABLE = "historico7a.propuesta";
    // La huella de acreditación queda en el evento de propuesta del registro existente.
    private static final String EXPLICIT_REASON = "EQUIVALENCIA_EXPLICITA sha256:";
    private static final String SELECT_PROPOSAL = """
            select p.*, exists (select 1 from historico7a.evento e
                where e.propuesta_id=p.id and e.version=0
                  and e.motivo ~ '^%s[a-f0-9]{64} ') as equivalencia
            from historico7a.propuesta p
            """.formatted(EXPLICIT_REASON);
    private static final String VISIBLE = """
            not exists (select 1 from historico7a.celda c left join public.sucursales s
              on s.id=c.sucursal_id and s.codigo=c.codigo_sucursal
              where c.propuesta_id=p.id and (s.id is null or not (
                c.referencia || ':' || c.sucursal_id = any(string_to_array(?, ',')))))
            """;
    private static final RowMapper<Proposal> PROPOSAL = (row, index) -> new Proposal(row.getInt("id"),
            row.getObject("referencia", UUID.class), row.getInt("destino"), State.valueOf(row.getString("estado")), row.getInt("version"),
            row.getObject("generacion", UUID.class), row.getLong("revision"), row.getString("huella_catalogo"),
            row.getString("huella_destino"), row.getBoolean("equivalencia"));
    private final JdbcTemplate sql;
    private final HistoricalDecisionContinuity continuity;
    private final HistoricalPreviewCatalogs catalogs;
    private final AuditoriaService audit;

    public HistoricalDecisionRegistry(DataSource source, HistoricalDecisionContinuity continuity,
                                      HistoricalPreviewCatalogs catalogs, AuditoriaService audit) {
        this.sql = new JdbcTemplate(source);
        this.continuity = continuity;
        this.catalogs = catalogs;
        this.audit = audit;
    }

    public enum Operation { PROPOSE, APPROVE, REJECT, REVOKE }
    public enum State { PROPOSED, APPROVED, REJECTED, REVOKED }
    public record Equivalence(String destinationName, String evidenceSha256) {
        @Override public String toString() { return "HistoricalEquivalence[redacted]"; }
    }
    public record Command(UUID requestId, Operation operation, UUID proposalId, Integer version,
                          Integer destinationId, List<String> cellIds, boolean confirmed, String reason,
                          Equivalence equivalence) {
        @Override public String toString() { return "HistoricalDecisionCommand[redacted]"; }
    }
    public record Receipt(UUID id, int version, State state) {}
    public record Event(State state, int actorId, OffsetDateTime at, String reason) {
        @Override public String toString() { return "HistoricalDecisionEvent[redacted]"; }
    }
    public record History(UUID id, int version, State state, int destinationId, List<String> cellIds,
                          boolean applicable, List<Event> events) {}
    private record Cell(String id, String reference, int branch, String code) {
        String scopeKey() { return reference + ":" + branch; }
    }
    private record Group(String key, String catalog, String literal, Stored stored, CatalogGroupDetail detail,
                         Map<String, Cell> cells) {
        String scopeKeys() { return cells.values().stream().map(Cell::scopeKey).collect(Collectors.joining(",")); }
    }
    private record Proposal(int id, UUID reference, int destination, State state, int version, UUID generation, long revision,
                            String catalogHash, String destinationHash, boolean explicit) {}
    private record Replay(Receipt receipt, String signature) {}
    private record Change(int id, Receipt receipt) {}

    @Transactional(readOnly = true, timeout = 4)
    public List<History> history(Stored capture, int number, int page) {
        if (page < 0 || page > 10_000) throw error(HttpStatus.BAD_REQUEST, "PAGE_INVALID");
        var group = group(capture, number);
        var current = continuity.stamp();
        return sql.query(SELECT_PROPOSAL + " where p.grupo=? and " + VISIBLE +
                        " order by p.id desc limit 20 offset ?", PROPOSAL, group.key(), group.scopeKeys(), page * 20)
                .stream().map(row -> history(group, row, current)).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 5)
    public Receipt record(Stored stored, int number, Scope scope, Command command, Runnable revalidate) {
        validate(command);
        if (command.equivalence() != null) requireAdmin(scope);
        int actor = scope.owner();
        var group = group(stored, number);
        sql.execute("set local transaction_timeout = '4s'");
        sql.execute("set local lock_timeout = '250ms'");
        continuity.lock(group.catalog());
        sql.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", row -> { }, group.key());
        revalidate.run();
        var cells = command.cellIds().stream().map(group.cells()::get).toList();
        if (cells.contains(null)) throw error(HttpStatus.NOT_FOUND, "DECISION_NOT_AVAILABLE");
        String signature = signature(group, cells, command);
        var replay = sql.query("""
                select p.referencia, e.version, e.estado, e.huella_solicitud
                from historico7a.evento e join historico7a.propuesta p on p.id=e.propuesta_id
                where p.grupo=? and e.actor_id=? and e.solicitud=? and 
                """ + VISIBLE, (row, index) -> new Replay(new Receipt(row.getObject(1, UUID.class), row.getInt(2),
                State.valueOf(row.getString(3))), row.getString(4)), group.key(), actor, command.requestId(), group.scopeKeys());
        if (!replay.isEmpty()) {
            if (!signature.equals(replay.getFirst().signature())) throw conflict("REQUEST_ALREADY_USED");
            return replay.getFirst().receipt();
        }
        Change change = command.operation() == Operation.PROPOSE
                ? propose(group, cells, command) : transition(group, cells, scope, command);
        Receipt result = change.receipt();
        sql.update("""
                insert into historico7a.evento(propuesta_id,version,estado,actor_id,solicitud,huella_solicitud,motivo)
                values (?,?,?,?,?,?,?)
                """, change.id(), result.version(), result.state().name(), actor, command.requestId(), signature, eventReason(command));
        audit.crear(new AuditoriaDto(null, actor, result.state().name(), "historico7a.propuesta", change.id(),
                result.version() == 0 ? null : Map.of("version", result.version() - 1,
                        "estado", result.state() == State.REVOKED ? State.APPROVED.name() : State.PROPOSED.name()),
                Map.of("estado", result.state().name(), "version", result.version()), null));
        revalidate.run();
        if (command.operation() == Operation.APPROVE || command.operation() == Operation.PROPOSE) {
            var current = continuity.stamp();
            var proposal = sql.queryForObject(SELECT_PROPOSAL + " where p.id=?", PROPOSAL, change.id());
            if (!current(proposal, group.catalog(), current)) throw conflict("DECISION_CONTINUITY_UNVERIFIED");
        }
        return result;
    }

    private Change propose(Group group, List<Cell> cells, Command command) {
        var explicit = command.equivalence() != null;
        var eligible = group.detail().cells().stream()
                .filter(cell -> explicit ? "CANDIDATE_UNVERIFIED".equals(cell.blockedReason()) : cell.blockedReason() == null)
                .map(CatalogOccurrence::cellId).collect(Collectors.toSet());
        if (explicit ? !eligible.containsAll(command.cellIds()) || !group.detail().group().comparisons().equals(List.of(ComparisonStatus.NO_MATCH))
                : !eligible.equals(Set.copyOf(command.cellIds())) || !Objects.equals(group.detail().selectableDestinationId(), command.destinationId()))
            throw conflict("DECISION_EVIDENCE_CHANGED");
        var stamp = continuity.stamp();
        var expected = group.stored().continuity();
        var revision = stamp == null ? null : stamp.revisions().get(group.catalog());
        if (expected == null || revision == null || !stamp.generation().equals(expected.generation()) ||
                !revision.equals(expected.revisions().get(group.catalog()))) throw conflict("DECISION_CONTINUITY_UNVERIFIED");
        String catalogHash = catalogHash(group.stored().capture().summary().catalogSnapshot(), group.catalog());
        var candidate = verifyCurrent(group, command.destinationId(), catalogHash, explicit);
        if (explicit ? !candidate.name().equals(command.equivalence().destinationName())
                : !candidate.equals(group.detail().candidates().getFirst())) throw conflict("DECISION_EVIDENCE_CHANGED");
        rejectOverlap(group, cells, 0, true, explicit ? command.destinationId() : null);
        var change = sql.queryForObject("""
                insert into historico7a.propuesta(grupo,archivo,literal,catalogo,destino,generacion,
                    revision,version_huella,huella_catalogo,huella_destino)
                values (?,?,?,?,?,?,?,'sha256-v1',?,?) returning id, referencia
                """, (row, index) -> new Change(row.getInt(1), new Receipt(row.getObject(2, UUID.class), 0, State.PROPOSED)),
                group.key(), group.stored().capture().sourceDigest(), group.literal(), group.catalog(),
                command.destinationId(), stamp.generation(), revision, catalogHash, candidate.fingerprint());
        sql.batchUpdate("insert into historico7a.celda(propuesta_id,referencia,sucursal_id,codigo_sucursal) values (?,?,?,?)",
                cells.stream().map(cell -> new Object[]{change.id(), cell.reference(), cell.branch(), cell.code()}).toList());
        return change;
    }

    private Change transition(Group group, List<Cell> cells, Scope scope, Command command) {
        var existing = sql.query(SELECT_PROPOSAL + " where p.referencia=? and p.grupo=? and " + VISIBLE,
                PROPOSAL, command.proposalId(), group.key(), group.scopeKeys()).stream().findFirst()
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "DECISION_NOT_AVAILABLE"));
        if (existing.explicit()) requireAdmin(scope);
        if (existing.destination() != command.destinationId() ||
                !Set.copyOf(storedReferences(existing.id())).equals(cells.stream().map(Cell::reference).collect(Collectors.toSet())))
            throw conflict("DECISION_EVIDENCE_CHANGED");
        boolean revoking = command.operation() == Operation.REVOKE;
        if (existing.version() != command.version() || existing.state() != (revoking ? State.APPROVED : State.PROPOSED))
            throw conflict("DECISION_VERSION_CHANGED");
        State state = switch (command.operation()) {
            case APPROVE -> State.APPROVED;
            case REJECT -> State.REJECTED;
            case REVOKE -> State.REVOKED;
            case PROPOSE -> throw new IllegalStateException();
        };
        if (state == State.APPROVED) {
            if (!current(existing, group.catalog(), continuity.stamp())) throw conflict("DECISION_CONTINUITY_UNVERIFIED");
            var candidate = verifyCurrent(group, existing.destination(), existing.catalogHash(), existing.explicit());
            if (!existing.destinationHash().equals(candidate.fingerprint())) throw conflict("DECISION_EVIDENCE_CHANGED");
            rejectOverlap(group, cells, existing.id(), false, existing.explicit() ? existing.destination() : null);
        }
        int version = existing.version() + 1;
        if (sql.update("update " + TABLE + " set estado=?,version=? where id=? and version=?",
                state.name(), version, existing.id(), existing.version()) != 1) throw conflict("DECISION_VERSION_CHANGED");
        return new Change(existing.id(), new Receipt(existing.reference(), version, state));
    }

    private CatalogCandidate verifyCurrent(Group group, int destination, String catalogHash, boolean explicit) {
        var snapshot = catalogs.snapshotForCatalog(group.catalog());
        if (catalogHash == null || !catalogHash.equals(catalogHash(snapshot.info(), group.catalog())))
            throw conflict("DECISION_EVIDENCE_CHANGED");
        return candidate(snapshot, group.catalog(), new SourceValue(null, "STRING", group.detail().group().original()),
                destination, explicit).orElseThrow(() -> conflict("DECISION_EVIDENCE_CHANGED"));
    }

    private static Optional<CatalogCandidate> candidate(Snapshot snapshot, String catalog, SourceValue source,
                                                         int destination, boolean explicit) {
        var comparison = snapshot.compare(catalog, CatalogStatus.PENDING, source);
        if (!explicit) return comparison.candidateCount() == 1 && comparison.evidence().getFirst().id() == destination
                ? Optional.of(comparison.evidence().getFirst()) : Optional.empty();
        if (comparison.status() != ComparisonStatus.NO_MATCH || "estados".equals(catalog)) return Optional.empty();
        return snapshot.candidate(catalog, destination).filter(target -> snapshot.compare(catalog, CatalogStatus.PENDING,
                new SourceValue(null, "STRING", target.name())).candidateCount() == 1);
    }

    record ApprovedTarget(UUID reference, int id) {}

    ApprovedTarget migrationTarget(Stored stored, Case item, Catalog reference, Stamp stamp, boolean locked,
                                   Map<String, Snapshot> snapshots) {
        var capture = stored.capture();
        var position = capture.cellOrigins().get(item.number() + ":" + reference.catalog());
        String code = stored.branchCodes().get(item.branchId());
        if (position == null || code == null || stamp == null || reference.status() != CatalogStatus.PENDING ||
                reference.source() == null || !"STRING".equals(reference.source().type())) return null;
        String key = hash(capture.sourceDigest() + "\0" + reference.catalog() + "\0" + hash(reference.source().original()));
        String ref = hash(key + ":" + position.sheet() + ":" + position.row() + ":" + position.column());
        var proposals = sql.query(SELECT_PROPOSAL + """
                join historico7a.celda c on c.propuesta_id=p.id
                 where p.grupo=? and p.catalogo=? and p.estado='APPROVED' and c.referencia=?
                   and c.sucursal_id=? and c.codigo_sucursal=?
                """ + (locked ? " for share of p" : ""), PROPOSAL, key, reference.catalog(), ref, item.branchId(), code);
        if (proposals.size() != 1) return null;
        var approved = proposals.getFirst();
        String catalog = reference.catalog();
        if (!current(approved, catalog, stamp) ||
                !approved.catalogHash().equals(catalogHash(capture.summary().catalogSnapshot(), catalog))) return null;
        var evidence = reference.comparison().evidence().stream()
                .filter(target -> target.id() == approved.destination() && approved.destinationHash().equals(target.fingerprint()))
                .findFirst();
        if (approved.explicit() ? reference.comparison().status() != ComparisonStatus.NO_MATCH : evidence.isEmpty()) return null;
        if (locked || approved.explicit()) {
            var snapshot = snapshots.computeIfAbsent(catalog, catalogs::snapshotForCatalog);
            if (!approved.catalogHash().equals(catalogHash(snapshot.info(), catalog))) return null;
            evidence = candidate(snapshot, catalog, reference.source(), approved.destination(), approved.explicit());
        }
        if (evidence.filter(target -> approved.destinationHash().equals(target.fingerprint())).isEmpty()) return null;
        return new ApprovedTarget(approved.reference(), approved.destination());
    }

    private void rejectOverlap(Group group, List<Cell> cells, int excluding, boolean includeDrafts, Integer explicitDestination) {
        String references = cells.stream().map(Cell::reference).collect(Collectors.joining(","));
        if (Boolean.TRUE.equals(sql.queryForObject("""
                select exists (select 1 from historico7a.propuesta p join historico7a.celda c on p.id=c.propuesta_id
                 where p.grupo=? and p.id<>? and (p.estado='APPROVED' or (? and p.estado='PROPOSED'))
                   and (c.referencia=any(string_to_array(?, ',')) or p.destino<>?))
                """, Boolean.class, group.key(), excluding, includeDrafts, references, explicitDestination))) throw conflict("DECISION_CONFLICT");
    }

    private History history(Group group, Proposal proposal, Stamp stamp) {
        var byReference = group.cells().values().stream().collect(Collectors.toMap(Cell::reference, Function.identity()));
        var cells = storedReferences(proposal.id()).stream().map(byReference::get).map(Cell::id).toList();
        var events = sql.query("""
                select estado,actor_id,fecha,motivo from historico7a.evento where propuesta_id=? order by version
                """, (row, index) -> new Event(State.valueOf(row.getString(1)), row.getInt(2),
                row.getObject(3, OffsetDateTime.class), row.getString(4)), proposal.id());
        boolean applicable = proposal.state() == State.APPROVED && current(proposal, group.catalog(), stamp) &&
                Objects.equals(proposal.catalogHash(), catalogHash(group.stored().capture().summary().catalogSnapshot(), group.catalog()));
        if (applicable && proposal.explicit()) {
            var snapshot = catalogs.snapshotForCatalog(group.catalog());
            applicable = proposal.catalogHash().equals(catalogHash(snapshot.info(), group.catalog())) &&
                    candidate(snapshot, group.catalog(), new SourceValue(null, "STRING", group.detail().group().original()),
                            proposal.destination(), true).filter(c -> c.fingerprint().equals(proposal.destinationHash())).isPresent();
        } else if (applicable) {
            applicable = group.detail().candidates().stream().anyMatch(c -> c.id() == proposal.destination()
                    && c.fingerprint().equals(proposal.destinationHash()));
        }
        return new History(proposal.reference(), proposal.version(), proposal.state(), proposal.destination(), cells, applicable, events);
    }

    private List<String> storedReferences(int id) {
        return sql.queryForList("select referencia from historico7a.celda where propuesta_id=? order by referencia", String.class, id);
    }

    private static boolean current(Proposal row, String catalog, Stamp stamp) {
        return stamp != null && row.generation().equals(stamp.generation()) && Objects.equals(row.revision(), stamp.revisions().get(catalog));
    }

    private static String catalogHash(CatalogSnapshotInfo snapshot, String catalog) {
        if (snapshot == null || !"sha256-v1".equals(snapshot.fingerprintVersion())) return null;
        return snapshot.catalogs().stream().filter(value -> value.catalog().equals(catalog)).map(CatalogDigest::fingerprint).findFirst().orElse(null);
    }

    private static Group group(Stored stored, int number) {
        var capture = stored.capture();
        var groups = HistoricalCatalogGroups.from(capture);
        if (number < 1 || number > groups.size()) throw error(HttpStatus.NOT_FOUND, "GROUP_NOT_AVAILABLE");
        var detail = groups.get(number - 1);
        String literal = hash(detail.group().original());
        String catalog = detail.group().catalog();
        String key = hash(capture.sourceDigest() + "\0" + catalog + "\0" + literal);
        var byCase = capture.cases().stream().filter(item -> item.branchId() != null)
                .collect(Collectors.toMap(Case::number, Case::branchId));
        var cells = new LinkedHashMap<String, Cell>();
        for (var cell : detail.cells()) {
            Integer branch = byCase.get(cell.caseNumber());
            String code = branch == null ? null : stored.branchCodes().get(branch);
            var position = capture.cellOrigins().get(cell.cellId());
            if (code != null && position != null)
                cells.put(cell.cellId(), new Cell(cell.cellId(), hash(key + ":" +
                        position.sheet() + ":" + position.row() + ":" + position.column()), branch, code));
        }
        return new Group(key, catalog, literal, stored, detail, cells);
    }

    private static String signature(Group group, List<Cell> cells, Command command) {
        return hash(group.key() + "\0" + command.operation() + ":" + command.proposalId() + ":" +
                command.version() + ":" + command.destinationId() + "\0" +
                cells.stream().map(Cell::scopeKey).sorted().collect(Collectors.joining(",")) + "\0" + eventReason(command) +
                (command.equivalence() == null ? "" : "\0" + command.equivalence().destinationName()));
    }

    private static String eventReason(Command command) {
        return (command.equivalence() == null ? "" : EXPLICIT_REASON + command.equivalence().evidenceSha256() + " ")
                + command.reason().strip();
    }

    private static void validate(Command request) {
        if (request == null || request.requestId() == null || request.operation() == null || !request.confirmed() ||
                request.reason() == null || request.reason().isBlank() || request.reason().length() > 300 ||
                request.reason().strip().startsWith(EXPLICIT_REASON) ||
                request.destinationId() == null || request.destinationId() < 1 ||
                request.cellIds() == null || request.cellIds().isEmpty() || request.cellIds().size() > 2000 ||
                request.cellIds().stream().anyMatch(id -> id == null || !id.matches("[0-9]{1,4}:[a-z_]{1,16}")) ||
                new HashSet<>(request.cellIds()).size() != request.cellIds().size() ||
                (request.operation() == Operation.PROPOSE ? request.version() != null || request.proposalId() != null :
                        request.version() == null || request.version() < 0 || request.proposalId() == null))
            throw error(HttpStatus.BAD_REQUEST, "DECISION_REQUEST_INVALID");
        var equivalence = request.equivalence();
        if (equivalence != null && (request.operation() != Operation.PROPOSE || equivalence.destinationName() == null ||
                equivalence.destinationName().isBlank() || equivalence.destinationName().length() > 150 ||
                equivalence.evidenceSha256() == null || !equivalence.evidenceSha256().matches("[a-f0-9]{64}") ||
                eventReason(request).length() > 300)) throw error(HttpStatus.BAD_REQUEST, "DECISION_REQUEST_INVALID");
    }

    private static void requireAdmin(Scope scope) {
        if (!scope.global()) throw error(HttpStatus.FORBIDDEN, "EXPLICIT_EQUIVALENCE_ADMIN_REQUIRED");
    }

    private static ResponseStatusException conflict(String code) { return error(HttpStatus.CONFLICT, code); }
    private static ResponseStatusException error(HttpStatus status, String code) { return new ResponseStatusException(status, code); }
}
