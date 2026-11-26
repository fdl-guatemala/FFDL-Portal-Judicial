package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import java.util.*;

/** Groups the complete authorized capture, before HTTP pagination. */
public final class HistoricalCatalogGroups {
    private HistoricalCatalogGroups() {}

    private record Key(String sourceDigest, String catalog, String original) {}
    private record Entry(Case item, Catalog reference) {}

    public static List<CatalogGroupDetail> from(HistoricalPreviewStore.Capture capture) {
        var entries = new LinkedHashMap<Key, List<Entry>>();
        for (var item : capture.cases()) {
            for (var ref : item.catalogs()) {
                var value = ref.source();
                if (value == null || !"STRING".equals(value.type()) || value.original() == null || value.original().isBlank()) continue;
                var key = new Key(capture.sourceDigest(), ref.catalog(), value.original());
                entries.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new Entry(item, ref));
            }
        }
        var groups = new ArrayList<CatalogGroupDetail>();
        entries.forEach((key, rows) -> groups.add(group(groups.size() + 1, key, rows)));
        return List.copyOf(groups);
    }

    public static CatalogGroupDetail recheck(CatalogGroupDetail detail, HistoricalPreviewCatalogs.Snapshot current) {
        if (detail.selectableDestinationId() == null) return detail;
        var group = detail.group();
        var original = new SourceValue(null, "STRING", group.original());
        var comparison = current.compare(group.catalog(), CatalogStatus.PENDING, original);
        if (comparison.candidateCount() == 1 && detail.candidates().equals(comparison.evidence())) return detail;
        var cells = detail.cells().stream().map(cell -> cell.blockedReason() != null ? cell :
                new CatalogOccurrence(cell.cellId(), cell.caseNumber(), cell.origin(), "CATALOG_EVIDENCE_CHANGED")).toList();
        return new CatalogGroupDetail(new CatalogGroup(group.number(), group.catalog(), group.original(),
                group.occurrences(), 0, group.comparisons()), cells, detail.candidates(), null);
    }

    private static CatalogGroupDetail group(int number, Key key, List<Entry> rows) {
        var candidates = new TreeMap<Integer, CatalogCandidate>();
        var comparisons = EnumSet.noneOf(ComparisonStatus.class);
        for (Entry row : rows) {
            comparisons.add(row.reference().comparison().status());
            row.reference().comparison().evidence().forEach(candidate -> candidates.put(candidate.id(), candidate));
        }
        Integer destination = candidates.size() == 1 ? candidates.firstKey() : null;
        var cells = rows.stream().map(row -> {
            var origin = row.reference().source().origin();
            return new CatalogOccurrence(row.item().number() + ":" + key.catalog(), row.item().number(),
                    origin.sheet() > 0 ? origin : null, blocker(row, destination));
        }).toList();
        int eligible = (int) cells.stream().filter(cell -> cell.blockedReason() == null).count();
        return new CatalogGroupDetail(new CatalogGroup(number, key.catalog(), key.original(), cells.size(), eligible,
                List.copyOf(comparisons)), cells, List.copyOf(candidates.values()), eligible == 0 ? null : destination);
    }

    private static String blocker(Entry row, Integer destination) {
        if (row.item().branchId() == null) return "BRANCH_UNVERIFIED";
        var ref = row.reference();
        var comparison = ref.comparison();
        if (ref.status() == CatalogStatus.CONFLICT || comparison.status() == ComparisonStatus.MULTIPLE)
            return "AMBIGUOUS_REFERENCE";
        if (ref.status() != CatalogStatus.PENDING || destination == null || comparison.candidateCount() != 1 ||
                !(comparison.status() == ComparisonStatus.LITERAL || comparison.status() == ComparisonStatus.PROPOSAL))
            return "CANDIDATE_UNVERIFIED";
        return comparison.evidence().stream().anyMatch(candidate -> candidate.id() == destination && destination > 0 &&
                ref.catalog().equals(candidate.catalog())) ? null : "CANDIDATE_UNVERIFIED";
    }
}
