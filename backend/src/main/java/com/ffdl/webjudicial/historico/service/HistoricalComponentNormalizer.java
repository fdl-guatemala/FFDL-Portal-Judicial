package com.ffdl.webjudicial.historico.service;

import java.math.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFCell;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.Component;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;

/** Solo residuos de representacion de capital/administrativos; no autoriza redondeo financiero general. */
public final class HistoricalComponentNormalizer {
    public Component inspect(String source,Location location,int column,String target,Cell cell) {
        if(!target.equals("demandados.capital")&&!target.equals("demandados.gastos_administrativos"))throw new IllegalArgumentException("Componente fuera de alcance");
        if(cell==null||cell.getCellType()!=CellType.NUMERIC||DateUtil.isCellDateFormatted(cell))return null;
        try {
            String raw=((XSSFCell)cell).getRawValue();if(raw==null||raw.length()>128)return null;
            BigDecimal original=new BigDecimal(raw);
            if(original.precision()>64||Math.abs((long)original.scale())>128)return null;
            if(original.stripTrailingZeros().scale()<=2)return null;
            var a=HistoricalAmountDiagnostic.analyze(raw);
            boolean accepted=a.classification()==HistoricalAmountDiagnostic.Classification.REPRESENTATION_COMPATIBLE
                    &&a.difference().abs().compareTo(new BigDecimal("0.005"))<0;
            return new Component(source,location,column,target,accepted,
                    accepted?"REPRESENTATION_ONLY_ACCEPTED":"SIGNIFICANT_COMPONENT_DIFFERENCE_NOT_APPROVED",
                    raw,original,a.comparisonAtTwoDecimals(),a.difference());
        }catch(NumberFormatException|ArithmeticException e){return null;}
    }
}
