package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.legacy.dto.LegacyReport;
import java.util.List;
import java.util.Map;

/** Resultado interno. Los valores de origen se limitan a texto y números de celdas conocidas. */
public record LegacyWorkbookAnalysis(LegacyReport report, List<Row> rows) {
    public LegacyWorkbookAnalysis {
        rows = List.copyOf(rows);
    }

    public record Row(LegacyValidator.Record record, Map<String, String> originals, boolean migrationColumnPresent) {
        public Row {
            originals = Map.copyOf(originals);
        }
    }
}
