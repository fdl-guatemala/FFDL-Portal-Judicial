package com.ffdl.webjudicial.historico.dto;

import java.math.BigDecimal;
import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

/** Procedencia sensible en memoria. Exportacion completa solo a un destino privado autorizado. */
public record HistoricalFinancialReport(List<Mora> mora,List<TotalCheck> totals,List<Component> components) {
    public HistoricalFinancialReport {mora=List.copyOf(mora);totals=List.copyOf(totals);components=List.copyOf(components);}
    public HistoricalFinancialReport(List<Mora> mora,List<TotalCheck> totals){this(mora,totals,List.of());}
    public enum MoraState { NORMALIZED, ABSENT, REJECTED, REVIEW }
    public enum TotalState { UNCHANGED, CHANGED_REVIEW, RETAINED_REVIEW, UNVERIFIED_REVIEW, NOT_APPLICABLE }
    public record Component(String sourceId,Location location,int column,String target,boolean accepted,String cause,
                            String originalRaw,BigDecimal original,BigDecimal normalized,BigDecimal difference) {
        public String normalizedDigest(){return hash("H2A-field\0"+target+"\0"+normalized.toPlainString());}
        @Override public String toString(){return "Component[redacted]";}
    }
    public record Mora(String sourceId,Location location,int column,MoraState state,String cause,
                       String originalRaw,BigDecimal original,BigDecimal normalized,BigDecimal difference) {
        public boolean changed(){return difference!=null&&difference.signum()!=0;}
        public String normalizedDigest(){return normalized==null?null:hash("H2A-field\0demandados.mora\0"+normalized.toPlainString());}
        @Override public String toString(){return "Mora[redacted]";}
    }
    /** Los candidatos de total son diagnosticos: nunca se convierten en payload a PostgreSQL. */
    public record TotalCheck(String sourceId,Location location,int column,TotalState state,String cause,
                             BigDecimal originalStored,BigDecimal originalChain,BigDecimal normalizedChain,
                             BigDecimal visibleDifference) {
        @Override public String toString(){return "TotalCheck[redacted]";}
    }
    public static HistoricalFinancialReport empty(){return new HistoricalFinancialReport(List.of(),List.of());}
    public BigDecimal accumulatedDifference(){return mora.stream().filter(m->m.state()==MoraState.NORMALIZED).map(Mora::difference).reduce(BigDecimal.ZERO,BigDecimal::add);}
    @Override public String toString(){return "HistoricalFinancialReport[moraCount="+mora.size()+",totalCount="+totals.size()+",componentCount="+components.size()+"]";}
    public String csv(String snapshot) {
        var out=new StringBuilder("snapshot,kind,sheet,row,column,source_id,state,cause,original_digest,normalized_digest,difference\n");
        for(var m:mora)out.append(snapshot).append(",MORA,").append(m.location().sheet()).append(',').append(m.location().row()).append(',')
                .append(m.column()).append(',').append(m.sourceId()).append(',').append(m.state()).append(',').append(m.cause()).append(',')
                .append(m.originalRaw()==null?"":hash(snapshot+"\0"+m.sourceId()+"\0"+m.originalRaw())).append(',')
                .append(Objects.toString(m.normalizedDigest(),"")).append(',').append(number(m.difference())).append('\n');
        for(var t:totals)out.append(snapshot).append(",TOTAL_DIAGNOSTIC,").append(t.location().sheet()).append(',').append(t.location().row()).append(',')
                .append(t.column()).append(',').append(t.sourceId()).append(',').append(t.state()).append(',').append(t.cause()).append(",,,")
                .append(number(t.visibleDifference())).append('\n');
        for(var c:components)out.append(snapshot).append(",COMPONENT_").append(c.target()).append(',').append(c.location().sheet()).append(',').append(c.location().row()).append(',')
                .append(c.column()).append(',').append(c.sourceId()).append(',').append(c.accepted()?"ACCEPTED_REPRESENTATION":"REJECTED").append(',').append(c.cause()).append(',')
                .append(hash(snapshot+"\0"+c.sourceId()+"\0"+c.originalRaw())).append(',').append(c.normalizedDigest()).append(',').append(number(c.difference())).append('\n');
        return out.toString();
    }
    public String restrictedCsv(String snapshot) {
        var out=new StringBuilder("snapshot,kind,sheet,row,column,source_id,state,cause,original_raw,original_amount,normalized_amount,difference,original_total_cache,original_total_chain,diagnostic_total_chain,visible_total_difference\n");
        for(var m:mora)out.append(snapshot).append(",MORA,").append(m.location().sheet()).append(',').append(m.location().row()).append(',')
                .append(m.column()).append(',').append(m.sourceId()).append(',').append(m.state()).append(',').append(m.cause()).append(',')
                .append('"').append(Objects.toString(m.originalRaw(),"").replace("\"","\"\"")).append('"').append(',')
                .append(number(m.original())).append(',').append(number(m.normalized())).append(',').append(number(m.difference())).append(",,,,\n");
        for(var t:totals)out.append(snapshot).append(",TOTAL_DIAGNOSTIC,").append(t.location().sheet()).append(',').append(t.location().row()).append(',')
                .append(t.column()).append(',').append(t.sourceId()).append(',').append(t.state()).append(',').append(t.cause()).append(",,,,,")
                .append(number(t.originalStored())).append(',').append(number(t.originalChain())).append(',').append(number(t.normalizedChain())).append(',')
                .append(number(t.visibleDifference())).append('\n');
        for(var c:components)out.append(snapshot).append(",COMPONENT_").append(c.target()).append(',').append(c.location().sheet()).append(',').append(c.location().row()).append(',')
                .append(c.column()).append(',').append(c.sourceId()).append(',').append(c.accepted()?"ACCEPTED_REPRESENTATION":"REJECTED").append(',').append(c.cause()).append(',')
                .append(c.originalRaw()).append(',').append(number(c.original())).append(',').append(number(c.normalized())).append(',').append(number(c.difference())).append(",,,,\n");
        return out.toString();
    }
    private static String number(BigDecimal n){return n==null?"":n.toPlainString();}
}
