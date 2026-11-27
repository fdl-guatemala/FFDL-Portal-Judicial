package com.ffdl.webjudicial.historico.service;

import java.time.LocalDate;
import java.util.Set;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFCell;

/** Interpretación de marcas del Excel histórico, con procedencia independiente del valor interpretado. */
public final class HistoricalApprovedRules {
    public static final String VERSION="marcas-4";
    public static final String NO_APLICA = "NO_APLICA";
    private static final Set<String> INITIALIZED_FLAGS = Set.of("archivado", "transaccion");
    private final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    public record Mark(Boolean value, String cause, int column, String originalType, String original) {
        public String originalDigest() {
            return com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash(originalType + "\0" + original);
        }
        @Override public String toString() { return "HistoricalMark[redacted]"; }
    }
    public record Presentation(Mark mark,LocalDate date,String dateState) {}
    public static boolean initializedOnImport(String field) {
        return INITIALIZED_FLAGS.contains(field);
    }

    public static Boolean importValue(String field, Mark mark) {
        if (initializedOnImport(field) && (mark.column() == 0 || mark.value() != null)) return false;
        return mark.value();
    }

    public static String importCause(String field, Mark mark) {
        return initializedOnImport(field) && importValue(field, mark) != null
                ? "INITIALIZED_FALSE_WEBJUDICIAL" : mark.cause();
    }

    public Mark mark(Cell cell, Integer column, boolean duplicateHeader) {
        if (column == null) return new Mark(null, "COLUMN_ABSENT", 0, "COLUMN_ABSENT", null);
        int excelColumn = column + 1;
        String type = cell == null ? "CELL_ABSENT" : cell.getCellType().name();
        String original = cell == null ? null : switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case FORMULA -> cell.getCellFormula();
            case BOOLEAN -> cell instanceof XSSFCell xssf ? xssf.getRawValue() : Boolean.toString(cell.getBooleanCellValue());
            case NUMERIC -> cell instanceof XSSFCell xssf ? xssf.getRawValue() : Double.toString(cell.getNumericCellValue());
            case ERROR -> cell instanceof XSSFCell xssf ? xssf.getRawValue() : Byte.toString(cell.getErrorCellValue());
            default -> null;
        };
        if (duplicateHeader) return new Mark(null, "DUPLICATE_HEADER", excelColumn, type, original);
        if (reader.blank(cell))
            return new Mark(false, "APPROVED_EMPTY_FALSE", excelColumn, type, original);
        if (cell.getCellType() == CellType.BOOLEAN)
            return new Mark(cell.getBooleanCellValue(), "EXPLICIT_BOOLEAN", excelColumn, type, original);
        if (cell.getCellType() == CellType.FORMULA)
            return new Mark(null, "FORMULA_NOT_EVALUATED", excelColumn, type, original);
        if (cell.getCellType() == CellType.STRING) {
            String token = original.strip();
            if (token.equalsIgnoreCase("X")) return new Mark(true, "APPROVED_X_TRUE", excelColumn, type, original);
            if (token.equalsIgnoreCase("N/A")) return new Mark(false, NO_APLICA, excelColumn, type, original);
        }
        return new Mark(null, "MARK_REQUIRES_INTERPRETATION", excelColumn, type, original);
    }
    public Presentation presentation(Cell mark, Integer markColumn, boolean duplicateMarkHeader,
                                     Cell date,boolean uniqueDateHeader,boolean date1904) {
        LocalDate parsed=uniqueDateHeader?reader.parseDate(date,date1904):null;
        String state=!uniqueDateHeader?"DATE_HEADER_ABSENT_OR_AMBIGUOUS":reader.blank(date)?"DATE_ABSENT_NULL":date.getCellType()==CellType.FORMULA?"DATE_FORMULA_NOT_EVALUATED":parsed==null?"DATE_INVALID_OR_AMBIGUOUS":"VALID_ORIGINAL_DATE";
        return new Presentation(mark(mark,markColumn,duplicateMarkHeader),parsed,state);
    }
}
