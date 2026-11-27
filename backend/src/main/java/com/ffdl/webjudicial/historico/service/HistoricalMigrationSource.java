package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.CaseDistribution;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.Component;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import java.time.LocalDate;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Internal, transient projection of the H2A evidence needed by the isolated writer. */
record HistoricalMigrationSource(CaseDistribution distribution, Map<String, Boolean> flags,
                                 Map<String, HistoricalApprovedRules.Mark> marks, LocalDate transfer,
                                 LocalDate presentation, boolean invalidDates) {
    static HistoricalMigrationSource read(XSSFWorkbook book, HistoricalWorkbookReader reader, String source,
                                           Location location, Row row, Map<String, Integer> columns,
                                           Set<String> duplicates, HistoricalActionReport actions) {
        Integer col = columns.get("mora");
        var mora = new HistoricalMoraNormalizer().read(source, location, col == null ? 0 : col + 1,
                cell(row, columns, "mora"), duplicates.contains("mora"));
        var components = new HashMap<String, Component>();
        var normalizer = new HistoricalComponentNormalizer();
        Map.of("capital", "demandados.capital", "gastosadminitrativos", "demandados.gastos_administrativos")
                .forEach((key, target) -> {
                    var component = cell(row, columns, key);
                    if (component != null && !duplicates.contains(key)) {
                        var value = normalizer.inspect(source, location, component.getColumnIndex() + 1, target, component);
                        if (value != null) components.put(target, value);
                    }
                });
        var totals = new HistoricalMoraTotalReview().inspectForDistribution(row, columns, duplicates, mora, components);
        var distribution = new HistoricalDistributionPlanner(reader)
                .plan(book, source, location, row, columns, duplicates, mora, components, totals, actions);
        var flags = new HashMap<String, Boolean>();
        var marks = new TreeMap<String, HistoricalApprovedRules.Mark>();
        var approved = new HistoricalApprovedRules();
        HistoricalEligibilityPlanner.FLAGS.forEach((target, key) -> {
            var mark = approved.mark(cell(row, columns, key), columns.get(key), duplicates.contains(key));
            marks.put(target, mark);
            Boolean value = HistoricalApprovedRules.importValue(target, mark);
            if (value != null) flags.put(target, value);
        });
        var transferKeys = List.of("fechadetrasaladoajuridico", "fechadetrasladoajuridico", "fechadetrasladojuridico")
                .stream().filter(columns::containsKey).toList();
        String transferKey = transferKeys.isEmpty() ? "" : transferKeys.getFirst();
        String presentationKey = "fechadepresentaciondelademanda";
        var transferCell = cell(row, columns, transferKey);
        var presentationCell = cell(row, columns, presentationKey);
        var transfer = reader.parseDate(transferCell, book.isDate1904());
        var presentation = reader.parseDate(presentationCell, book.isDate1904());
        return new HistoricalMigrationSource(distribution, Map.copyOf(flags), Collections.unmodifiableMap(marks), transfer, presentation,
                transferKeys.size() > 1 || duplicates.contains(transferKey) || duplicates.contains(presentationKey) ||
                (!reader.blank(transferCell) && transfer == null) || (!reader.blank(presentationCell) && presentation == null));
    }

    private static Cell cell(Row row, Map<String, Integer> columns, String key) {
        Integer index = columns.get(key);
        return index == null ? null : row.getCell(index);
    }

    @Override public String toString() { return "HistoricalMigrationSource[redacted]"; }
}
