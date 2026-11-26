package com.ffdl.webjudicial.historico.service;

import java.math.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.*;

/** Inspeccion de tres expresiones conocidas; sin evaluador de formulas o compensacion de totales. */
public final class HistoricalMoraTotalReview {
    public TotalCheck inspectForDistribution(Row row, Map<String,Integer> columns, Set<String> duplicates,
                                            Mora mora, Map<String,Component> components) {
        var previous = inspect(row, columns, duplicates, mora);
        var current = inspect(row, columns, duplicates, mora, components);
        if (previous.state() != TotalState.CHANGED_REVIEW || current.state() != TotalState.UNCHANGED) return current;
        return new TotalCheck(current.sourceId(), current.location(), current.column(), TotalState.RETAINED_REVIEW,
                "PREVIOUS_TOTAL_DIFFERENCE_UNRESOLVED", current.originalStored(), current.originalChain(),
                current.normalizedChain(), current.visibleDifference());
    }

    public TotalCheck inspect(Row row,Map<String,Integer> columns,Set<String> duplicates,Mora mora) {
        return inspect(row,columns,duplicates,mora,Map.of());
    }
    public TotalCheck inspect(Row row,Map<String,Integer> columns,Set<String> duplicates,Mora mora,Map<String,Component> components) {
        int col=columns.getOrDefault("totaacobrar",-1)+1;
        boolean componentChange=components.values().stream().anyMatch(Component::accepted);
        if(mora.state()!=MoraState.NORMALIZED)return result(mora,col,componentChange?TotalState.UNVERIFIED_REVIEW:TotalState.NOT_APPLICABLE,
                componentChange?"MORA_ABSENT_OR_INVALID_TOTAL_UNVERIFIED":"NO_ACCEPTED_MORA_DIFFERENCE");
        if(!mora.changed()&&!componentChange)return result(mora,col,TotalState.NOT_APPLICABLE,"NO_ACCEPTED_MORA_DIFFERENCE");
        String[] keys={"capital","gastosadminitrativos","mora","saldosegunelsistema","gastosdecobranza","costasprocesales","edictos","totaacobrar"};
        for(String key:keys)if(!columns.containsKey(key)||duplicates.contains(key))return result(mora,col,TotalState.UNVERIFIED_REVIEW,"MORA_TOTAL_HEADERS_UNVERIFIED");
        int k=columns.get(keys[0]),l=columns.get(keys[1]),m=columns.get(keys[2]),n=columns.get(keys[3]),o=columns.get(keys[4]),p=columns.get(keys[5]),q=columns.get(keys[6]),r=columns.get(keys[7]);
        int rn=row.getRowNum()+1;
        String saldoPlus="SUM("+ref(k,rn)+"+"+ref(l,rn)+"+"+ref(m,rn)+")";
        String saldoRange=l==k+1&&m==l+1?"SUM("+ref(k,rn)+":"+ref(m,rn)+")":saldoPlus;
        String costasPlus="SUM("+ref(n,rn)+"+"+ref(o,rn)+")*0.1";
        String costasRange=o==n+1?"SUM("+ref(n,rn)+":"+ref(o,rn)+")*0.1":costasPlus;
        String totalPlus="SUM("+ref(n,rn)+"+"+ref(o,rn)+"+"+ref(p,rn)+"+"+ref(q,rn)+")";
        String totalRange=o==n+1&&p==o+1&&q==p+1?"SUM("+ref(n,rn)+":"+ref(q,rn)+")":totalPlus;
        if(!matches(row.getCell(n),saldoPlus,saldoRange)||!matches(row.getCell(p),costasPlus,costasRange)||!matches(row.getCell(r),totalPlus,totalRange))
            return result(mora,col,TotalState.UNVERIFIED_REVIEW,"MORA_TOTAL_FORMULA_NOT_RECOGNIZED");
        try {
            BigDecimal capital=literal(row.getCell(k)),gastos=literal(row.getCell(l)),cobranza=literal(row.getCell(o));
            Cell edictosCell=row.getCell(q);
            // Solo semantica diagnostica de SUM(rango); no convierte datos financieros ausentes en cero.
            BigDecimal edictos=edictosCell==null||edictosCell.getCellType()==CellType.BLANK?BigDecimal.ZERO:literal(edictosCell);
            BigDecimal saldoCache=stored(row.getCell(n)),costasCache=stored(row.getCell(p)),totalCache=stored(row.getCell(r));
            if(capital==null||gastos==null||cobranza==null||edictos==null||saldoCache==null||costasCache==null||totalCache==null)
                return result(mora,col,TotalState.UNVERIFIED_REVIEW,"MORA_TOTAL_COMPONENT_OR_CACHE_MISSING");
            BigDecimal saldo=capital.add(gastos).add(mora.original());
            BigDecimal costas=saldo.add(cobranza).multiply(new BigDecimal("0.1"));
            BigDecimal original=saldo.add(cobranza).add(costas).add(edictos);
            if(!atCents(saldo).equals(atCents(saldoCache))||!atCents(costas).equals(atCents(costasCache))||!atCents(original).equals(atCents(totalCache)))
                return result(mora,col,TotalState.UNVERIFIED_REVIEW,"MORA_TOTAL_CACHE_CONTRADICTS_COMPONENTS");
            Component capitalDecision=components.get("demandados.capital"),gastosDecision=components.get("demandados.gastos_administrativos");
            BigDecimal normalizedCapital=capitalDecision!=null&&capitalDecision.accepted()?capitalDecision.normalized():capital;
            BigDecimal normalizedGastos=gastosDecision!=null&&gastosDecision.accepted()?gastosDecision.normalized():gastos;
            BigDecimal diagnostic=normalizedCapital.add(normalizedGastos).add(mora.normalized()).add(cobranza).multiply(new BigDecimal("1.1")).add(edictos);
            BigDecimal difference=atCents(diagnostic).subtract(atCents(totalCache));
            boolean changed=difference.signum()!=0;
            return new TotalCheck(mora.sourceId(),mora.location(),col,changed?TotalState.CHANGED_REVIEW:TotalState.UNCHANGED,
                    changed?"MORA_DEPENDENT_TOTAL_CHANGED_MANUAL_REVIEW":"MORA_TOTAL_UNCHANGED_AT_CENTS_CACHE_ONLY",totalCache,original,diagnostic,difference);
        }catch(NumberFormatException|ArithmeticException e){return result(mora,col,TotalState.UNVERIFIED_REVIEW,"MORA_TOTAL_COMPONENT_INVALID");}
    }
    private BigDecimal atCents(BigDecimal n){return n.setScale(2,RoundingMode.HALF_UP);}
    private BigDecimal literal(Cell c){return c!=null&&c.getCellType()==CellType.NUMERIC&&!DateUtil.isCellDateFormatted(c)?decimal((XSSFCell)c):null;}
    private BigDecimal stored(Cell c){return c!=null&&c.getCellType()==CellType.FORMULA&&c.getCachedFormulaResultType()==CellType.NUMERIC?decimal((XSSFCell)c):null;}
    private BigDecimal decimal(XSSFCell c) {
        String raw=c.getRawValue();if(raw==null||raw.length()>128)return null;
        BigDecimal n=new BigDecimal(raw);return n.precision()<=64&&Math.abs((long)n.scale())<=128?n:null;
    }
    private String ref(int col,int row){return CellReference.convertNumToColString(col)+row;}
    private boolean matches(Cell cell,String...expected) {
        if(cell==null||cell.getCellType()!=CellType.FORMULA)return false;
        String actual=cell.getCellFormula().replace("$","").replace(" ","").toUpperCase(Locale.ROOT);
        return Arrays.asList(expected).contains(actual);
    }
    private TotalCheck result(Mora m,int col,TotalState state,String cause){return new TotalCheck(m.sourceId(),m.location(),col,state,cause,null,null,null,null);}
}
