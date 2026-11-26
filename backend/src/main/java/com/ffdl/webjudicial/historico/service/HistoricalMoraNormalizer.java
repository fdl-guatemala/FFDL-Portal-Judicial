package com.ffdl.webjudicial.historico.service;

import java.math.*;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFCell;

/** Regla aprobada solo para mora historica. No llama a calculos del Portal ni almacena entidades. */
public final class HistoricalMoraNormalizer {
    public static BigDecimal normalize(BigDecimal original) {
        return original==null?null:original.setScale(2,RoundingMode.HALF_UP);
    }
    public Mora read(String source,Location location,int column,Cell cell,boolean duplicate) {
        if(duplicate)return rejected(source,location,column,"DUPLICATE_HEADER");
        if(cell==null||cell.getCellType()==CellType.BLANK||cell.getCellType()==CellType.STRING&&cell.getStringCellValue().isBlank())
            return new Mora(source,location,column,MoraState.ABSENT,"ABSENT_NOT_ZERO",null,null,null,null);
        if(cell.getCellType()==CellType.FORMULA)
            return new Mora(source,location,column,MoraState.REVIEW,"FORMULA_MORA_NOT_EVALUATED",null,null,null,null);
        try {
            String raw;
            if(cell.getCellType()==CellType.NUMERIC&&!DateUtil.isCellDateFormatted(cell))raw=((XSSFCell)cell).getRawValue();
            else if(cell.getCellType()==CellType.STRING) {
                raw=cell.getStringCellValue().strip();
                if(!raw.matches("[+-]?[0-9]+([.,][0-9]+)?"))return rejected(source,location,column,"MORA_INVALID_FORMAT");
            } else return rejected(source,location,column,"MORA_INVALID_TYPE");
            if(raw==null||raw.length()>128)return rejected(source,location,column,"MORA_INVALID_FORMAT");
            var original=new BigDecimal(raw.replace(',','.'));
            if(original.precision()>64||Math.abs((long)original.scale())>128)return rejected(source,location,column,"MORA_INVALID_PRECISION");
            var normalized=normalize(original);var difference=normalized.subtract(original);
            // La regla de redondeo no autoriza negativos ni relaja NUMERIC(12,2).
            String failure=original.signum()<0?"NEGATIVE_MORA_NOT_ALLOWED":
                    original.compareTo(new BigDecimal("9999999999.99"))>0||normalized.compareTo(new BigDecimal("9999999999.99"))>0?"MORA_OUT_OF_RANGE":null;
            return new Mora(source,location,column,failure==null?MoraState.NORMALIZED:MoraState.REJECTED,
                    failure==null?"HISTORICAL_MORA_HALF_UP":failure,raw,original,normalized,difference);
        }catch(NumberFormatException|ArithmeticException e){return rejected(source,location,column,"MORA_INVALID_FORMAT");}
    }
    private Mora rejected(String source,Location loc,int column,String cause) {
        return new Mora(source,loc,column,MoraState.REJECTED,cause,null,null,null,null);
    }
}
