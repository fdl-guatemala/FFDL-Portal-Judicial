package com.ffdl.webjudicial.historico.service;

import java.math.*;

/** Diagnostico solamente. Nunca devuelve un importe para persistir ni altera el lector financiero. */
public final class HistoricalAmountDiagnostic {
    private HistoricalAmountDiagnostic() {}
    public enum Classification { CENT_EXACT, REPRESENTATION_COMPATIBLE, SIGNIFICANT_DECIMAL_DIFFERENCE, OUT_OF_TARGET_RANGE }
    public record Analysis(BigDecimal original,BigDecimal comparisonAtTwoDecimals,BigDecimal difference,
                           BigDecimal tolerance,Classification classification) {
        @Override public String toString(){return "Analysis[redacted]";}
    }
    public static Analysis analyze(String raw) {
        BigDecimal original=new BigDecimal(raw);
        // HALF_UP solo como escenario comparativo; no es una regla aprobada de importacion.
        BigDecimal comparison=original.setScale(2,RoundingMode.HALF_UP);
        BigDecimal difference=comparison.subtract(original);
        double binary=original.doubleValue();
        if(!Double.isFinite(binary))throw new IllegalArgumentException("Valor fuera de diagnostico binario");
        BigDecimal tolerance=BigDecimal.valueOf(Math.ulp(binary)).multiply(BigDecimal.TWO);
        Classification classification;
        if(original.signum()<0||original.compareTo(new BigDecimal("9999999999.99"))>0)classification=Classification.OUT_OF_TARGET_RANGE;
        else if(difference.signum()==0)classification=Classification.CENT_EXACT;
        else if(difference.abs().compareTo(tolerance)<=0)classification=Classification.REPRESENTATION_COMPATIBLE;
        else classification=Classification.SIGNIFICANT_DECIMAL_DIFFERENCE;
        return new Analysis(original,comparison,difference,tolerance,classification);
    }
}
