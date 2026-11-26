package com.ffdl.webjudicial.historico.service;

import java.time.LocalDate;
import java.util.Set;
import org.apache.poi.ss.usermodel.*;

/** H2A.8: valores de simulacion; nunca aplica defaults de la entidad judicial. */
public final class HistoricalApprovedRules {
    public static final String VERSION="H2A.8-1";
    private final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    public record Mark(Boolean value,String cause) {}
    public record Presentation(Mark mark,LocalDate date,String dateState) {}
    public Mark mark(String field,Cell cell,boolean uniqueHeader) {
        if(!uniqueHeader)return new Mark(null,"HEADER_ABSENT_OR_AMBIGUOUS");
        if(reader.blank(cell))return new Mark(null,"UNKNOWN_EMPTY_NOT_FALSE");
        if(cell.getCellType()==CellType.FORMULA)return new Mark(null,"FORMULA_NOT_EVALUATED");
        if(cell.getCellType()==CellType.BOOLEAN)return new Mark(cell.getBooleanCellValue(),"EXPLICIT_BOOLEAN");
        if(cell.getCellType()!=CellType.STRING)return new Mark(null,"UNKNOWN_UNSUPPORTED_MARK");
        String value=reader.normalize(reader.text(cell));
        if(Set.of("si","true","v").contains(value))return new Mark(true,"EXPLICIT_AFFIRMATIVE");
        if(Set.of("no","false","f").contains(value))return new Mark(false,"EXPLICIT_NEGATIVE");
        if(value.equals("x")&&Set.of("demanda_presentada","cancelado","transaccion").contains(field))return new Mark(true,"APPROVED_X_IN_VERIFIED_FIELD");
        return new Mark(null,"UNKNOWN_UNAPPROVED_MARK");
    }
    public Presentation presentation(Cell mark,boolean uniqueMarkHeader,Cell date,boolean uniqueDateHeader,boolean date1904) {
        LocalDate parsed=uniqueDateHeader?reader.parseDate(date,date1904):null;
        String state=!uniqueDateHeader?"DATE_HEADER_ABSENT_OR_AMBIGUOUS":reader.blank(date)?"DATE_ABSENT_NULL":date.getCellType()==CellType.FORMULA?"DATE_FORMULA_NOT_EVALUATED":parsed==null?"DATE_INVALID_OR_AMBIGUOUS":"VALID_ORIGINAL_DATE";
        return new Presentation(mark("demanda_presentada",mark,uniqueMarkHeader),parsed,state);
    }
}
