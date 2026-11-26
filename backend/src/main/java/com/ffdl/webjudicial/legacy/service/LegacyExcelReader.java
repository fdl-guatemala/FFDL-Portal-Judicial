package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.legacy.dto.LegacyReport;
import com.ffdl.webjudicial.legacy.dto.LegacyReport.Issue;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import static com.ffdl.webjudicial.legacy.dto.LegacyReport.Severity.*;

/** Lector reutilizable para una futura carga manual; nunca evalúa fórmulas. */
public final class LegacyExcelReader {
    public static final int MAX_BYTES = 20 * 1024 * 1024;
    public static final int MAX_ROWS = 50_000;
    private final LegacyValidator validator;
    public LegacyExcelReader(LegacyValidator validator) { this.validator = validator; }

    public LegacyReport read(byte[] bytes) {
        return read(bytes, null);
    }

    public LegacyWorkbookAnalysis analyze(byte[] bytes) {
        var rows = new ArrayList<LegacyWorkbookAnalysis.Row>();
        LegacyReport report = read(bytes, rows);
        return new LegacyWorkbookAnalysis(report, report.fileValid() ? rows : List.of());
    }

    private LegacyReport read(byte[] bytes, List<LegacyWorkbookAnalysis.Row> details) {
        if (bytes.length == 0) return LegacyReport.fileError("EMPTY_FILE");
        if (bytes.length > MAX_BYTES) return LegacyReport.fileError("FILE_TOO_LARGE");
        // Limita también el tamaño descomprimido antes de construir el modelo en memoria.
        if (!boundedZip(bytes)) return LegacyReport.fileError("CORRUPT_OR_UNSUPPORTED_XLSX");
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (workbook.getWorkbookType() != org.apache.poi.xssf.usermodel.XSSFWorkbookType.XLSX)
                return LegacyReport.fileError("WORKBOOK_TYPE_UNSUPPORTED");
            if (workbook.getNumberOfSheets() != 1) return LegacyReport.fileError("EXPECTED_ONE_SHEET");
            var sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS) return LegacyReport.fileError("TOO_MANY_ROWS");
            if (sheet.getNumMergedRegions() > 0) return LegacyReport.fileError("MERGED_CELLS_UNSUPPORTED");
            var header = sheet.getRow(0);
            if (header == null) return LegacyReport.fileError("HEADER_MISSING");
            Map<String, Integer> columns = new LinkedHashMap<>();
            var issues = new ArrayList<Issue>();
            for (var cell : header) {
                if (cell.getCellType() == CellType.BLANK) continue;
                if (cell.getCellType() != CellType.STRING) return LegacyReport.fileError("HEADER_INVALID");
                String name = cell.getStringCellValue().strip().toLowerCase(Locale.ROOT);
                if (name.isEmpty()) continue;
                if (columns.putIfAbsent(name, cell.getColumnIndex()) != null)
                    return LegacyReport.fileError("DUPLICATE_HEADER");
                if (!LegacyValidator.COLUMNS.contains(name))
                    issues.add(new Issue(0, "", WARNING, "UNKNOWN_COLUMN"));
            }
            for (String required : LegacyValidator.COLUMNS)
                if (!required.equals("codcre_mig") && !columns.containsKey(required)) issues.add(new Issue(0, required, ERROR, "COLUMN_MISSING"));
            if (issues.stream().anyMatch(i -> i.severity() == ERROR)) return new LegacyReport(0, 0, 0, 0, issues);
            var rows = new ArrayList<LegacyValidator.Record>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                var row = sheet.getRow(index);
                if (row == null || blank(row)) continue;
                for (var cell : row) {
                    if (!columns.containsValue(cell.getColumnIndex()) && cell.getCellType() != CellType.BLANK
                            && !(cell.getCellType() == CellType.STRING && cell.getStringCellValue().isBlank()))
                        issues.add(new Issue(index + 1, "", ERROR, "DATA_WITHOUT_HEADER"));
                }
                var values = new HashMap<String, String>();
                var originals = details == null ? null : new HashMap<String, String>();
                for (String name : LegacyValidator.COLUMNS) {
                    Cell cell = columns.containsKey(name) ? row.getCell(columns.get(name)) : null;
                    if (originals != null && cell != null) {
                        if (cell.getCellType() == CellType.STRING) originals.put(name, cell.getStringCellValue());
                        else if (cell instanceof org.apache.poi.xssf.usermodel.XSSFCell xssf
                                && cell.getCellType() == CellType.NUMERIC && xssf.getRawValue() != null)
                            originals.put(name, xssf.getRawValue());
                    }
                    try { values.put(name, value(cell, name, workbook.isDate1904())); }
                    catch (IllegalArgumentException e) {
                        values.put(name, "");
                        issues.add(new Issue(index + 1, name, ERROR, "CELL_TYPE_OR_FORMAT_INVALID"));
                    }
                }
                var record = new LegacyValidator.Record(index + 1, values);
                rows.add(record);
                if (details != null)
                    details.add(new LegacyWorkbookAnalysis.Row(record, originals, columns.containsKey("codcre_mig")));
            }
            if (rows.isEmpty()) return LegacyReport.fileError("NO_DATA_ROWS");
            return validator.validate(rows, issues);
        } catch (Exception e) {
            // No propagar mensajes de POI, rutas, contenido ni excepciones a logs.
            return LegacyReport.fileError("CORRUPT_OR_UNSUPPORTED_XLSX");
        }
    }
    private boolean boundedZip(byte[] bytes) {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            long expanded = 0;
            int entries = 0;
            byte[] buffer = new byte[8192];
            Set<String> names = new HashSet<>();
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > 1000 || !names.add(entry.getName())) return false;
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    expanded += read;
                    if (expanded > 100L * 1024 * 1024) return false;
                }
            }
            return entries > 0;
        } catch (Exception e) { return false; }
    }
    private boolean blank(Row row) {
        for (var cell : row) {
            if (cell.getCellType() == CellType.BLANK) continue;
            if (cell.getCellType() == CellType.STRING && cell.getStringCellValue().isBlank()) continue;
            return false;
        }
        return true;
    }
    private String value(Cell cell, String column, boolean date1904) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return "";
        if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue().strip();
        if (cell.getCellType() != CellType.NUMERIC) throw new IllegalArgumentException();
        double number = cell.getNumericCellValue();
        if (!Double.isFinite(number)) throw new IllegalArgumentException();
        if (LegacyValidator.DATES.contains(column)) {
            if (!DateUtil.isCellDateFormatted(cell) || !DateUtil.isValidExcelDate(number)
                    || number != Math.floor(number) || (!date1904 && number == 60))
                throw new IllegalArgumentException();
            return DateUtil.getLocalDateTime(number, date1904).toLocalDate().toString();
        }
        if (DateUtil.isCellDateFormatted(cell)) throw new IllegalArgumentException();
        if (column.equals("cod_opera")) {
            String format = cell.getCellStyle().getDataFormatString();
            if (!Set.of("General", "0").contains(format)) throw new IllegalArgumentException();
            try {
                var raw = new BigDecimal(((org.apache.poi.xssf.usermodel.XSSFCell) cell).getRawValue());
                var integer = raw.toBigIntegerExact();
                if (integer.signum() < 0 || integer.toString().length() > 15) throw new IllegalArgumentException();
                return integer.toString();
            } catch (ArithmeticException e) { throw new IllegalArgumentException(); }
        }
        if (LegacyValidator.AMOUNTS.contains(column))
            return new BigDecimal(((org.apache.poi.xssf.usermodel.XSSFCell) cell).getRawValue()).toPlainString();
        if (Set.of("codcre_mig", "cod_regist").contains(column)) throw new IllegalArgumentException();
        return BigDecimal.valueOf(number).stripTrailingZeros().toPlainString();
    }
}
