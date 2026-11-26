package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Action;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Position;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

record HistoricalActionSource(String sheetName, boolean date1904, OriginalCell date, OriginalCell description,
                              String analysisStatus, String analysisReason, Position associatedCase,
                              List<IdentityCell> identityEvidence) {
    record IdentityCell(String field, int row, OriginalCell original) {}
    record OriginalCell(Integer column, String type, String text, String format, String cachedType, String cachedText) {
        @Override public String toString() { return "HistoricalOriginalCell[redacted]"; }

        OriginalCell forBranch() {
            return new OriginalCell(null, type, "FORMULA".equals(type) ? null : text, null, null, null);
        }
    }

    static HistoricalActionSource from(XSSFWorkbook book, Row row, Integer date, Integer description, Action action,
                                       Position associatedCase, List<IdentityCell> identityEvidence) {
        if (row == null || date == null || description == null || date.equals(description) || identityEvidence == null) return null;
        var originalDate = cell(row, date);
        var originalDescription = cell(row, description);
        if (originalDate.text() == null && originalDescription.text() == null) return null;
        return new HistoricalActionSource(row.getSheet().getSheetName(), book.isDate1904(), originalDate,
                originalDescription, action.status().name(), action.reason(), associatedCase, identityEvidence);
    }

    static List<IdentityCell> identityEvidence(Sheet sheet, HistoricalWorkbookReader reader) {
        var evidence = new HistoricalEvidence(reader);
        var fields = new ArrayList<IdentityCell>();
        int size = 0;
        // Same identifying fields and inspection window as HistoricalEvidence.ficha.
        for (int row = 0; row < Math.min(4, sheet.getLastRowNum()); row++) {
            var labels = sheet.getRow(row);
            var values = sheet.getRow(row + 1);
            if (labels == null || values == null) continue;
            for (var label : labels) {
                String field = evidence.field(reader.text(label));
                if (field == null) continue;
                var original = cell(values, label.getColumnIndex());
                size += (original.text() == null ? 0 : original.text().length()) +
                        (original.cachedText() == null ? 0 : original.cachedText().length()) +
                        (original.format() == null ? 0 : original.format().length());
                if (fields.size() >= 24 || size > 16_384) return null;
                fields.add(new IdentityCell(field, values.getRowNum() + 1, original));
            }
        }
        return List.copyOf(fields);
    }

    private static OriginalCell cell(Row row, int column) {
        var cell = (XSSFCell) row.getCell(column);
        if (cell == null) return new OriginalCell(column + 1, "ABSENT", null, null, null, null);
        CellType type = cell.getCellType();
        String value = switch (type) {
            case STRING -> cell.getStringCellValue();
            case FORMULA -> cell.getCellFormula();
            case BOOLEAN, ERROR, NUMERIC -> cell.getRawValue();
            default -> null;
        };
        String format = cell.getCellStyle().getDataFormatString();
        if (type != CellType.FORMULA) return new OriginalCell(column + 1, type.name(), value, format, null, null);
        var cached = cell.getCachedFormulaResultType();
        String cachedValue = cached == CellType.STRING ? cell.getStringCellValue() : cell.getRawValue();
        return new OriginalCell(column + 1, type.name(), value, format, cached.name(), cachedValue);
    }

    @Override public String toString() { return "HistoricalActionSource[redacted]"; }

    HistoricalActionSource forBranch() {
        return new HistoricalActionSource(null, date1904, date.forBranch(), description.forBranch(),
                analysisStatus, analysisReason, null, List.of());
    }
}
