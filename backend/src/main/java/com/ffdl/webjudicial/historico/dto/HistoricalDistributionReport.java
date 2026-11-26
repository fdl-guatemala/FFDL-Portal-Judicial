package com.ffdl.webjudicial.historico.dto;

import java.math.BigDecimal;
import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.5. Importes y nombres solo en memoria; exportacion publica sin datos personales. */
public record HistoricalDistributionReport(List<CaseDistribution> cases) {
    public static final String EDICTOS_EMPTY_INFERRED_ZERO="HISTORICAL_EDICTOS_EMPTY_INFERRED_ZERO";
    public HistoricalDistributionReport {cases=List.copyOf(cases);}
    public record Member(String originKey,int sourceOrder,String name) {
        public Member {requireHash(originKey);if(sourceOrder<1||name==null||name.isBlank())throw new IllegalArgumentException("Integrante insuficiente");}
        @Override public String toString(){return "Member[redacted]";}
    }
    public record Parties(String state,String cause,String evidenceDigest,Location evidenceLocation,List<Member> members,Integer candidateCount) {
        public Parties {members=List.copyOf(members);}
        @Override public String toString(){return "Parties[state="+state+",count="+members.size()+"]";}
    }
    public record Amount(String component,String originKey,BigDecimal original,BigDecimal normalized,String cause) {
        public Amount {
            requireHash(originKey);Objects.requireNonNull(component);Objects.requireNonNull(normalized);Objects.requireNonNull(cause);
            if(original==null&&!(component.equals("edictos")&&cause.equals(EDICTOS_EMPTY_INFERRED_ZERO)&&normalized.equals(BigDecimal.ZERO.setScale(2))))
                throw new IllegalArgumentException("Original ausente fuera de la regla de Edictos");
        }
        public boolean inferredFromEmpty(){return original==null;}
        public BigDecimal normalizationDifference(){return original==null?null:normalized.subtract(original);}
        @Override public String toString(){return "Amount[redacted]";}
    }
    public record Share(String memberKey,int order,String component,BigDecimal amount,BigDecimal roundingNumerator,int denominator,boolean remainderCent) {
        @Override public String toString(){return "Share[redacted]";}
    }
    public record Balance(String memberKey,BigDecimal saldo,BigDecimal total) {
        @Override public String toString(){return "Balance[redacted]";}
    }
    public record CaseDistribution(String sourceId,Location location,Parties parties,String state,List<String> causes,
            List<Amount> components,List<Share> shares,List<Balance> balances,BigDecimal originalClaim,BigDecimal originalTotal,Map<String,BigDecimal> sourceOriginals) {
        public CaseDistribution {causes=List.copyOf(causes);components=List.copyOf(components);shares=List.copyOf(shares);balances=List.copyOf(balances);sourceOriginals=Collections.unmodifiableMap(new TreeMap<>(sourceOriginals));}
        public String responsibilityScope(){return "SOLIDARY_CASE";}
        @Override public String toString(){return "CaseDistribution[source="+sourceId+",state="+state+",redacted]";}
    }
    public static HistoricalDistributionReport empty(){return new HistoricalDistributionReport(List.of());}
    public long identifiedMembers(){return cases.stream().mapToLong(c->c.parties().members().size()).sum();}
    public long balancesProposed(){return cases.stream().flatMap(c->c.balances().stream()).filter(b->b.saldo()!=null).count();}
    public String csv(String snapshot) {
        var out=new StringBuilder("snapshot,sheet,row,source_id,kind,member_key,order,component,state,cause,amount_digest,rounding_numerator,denominator,remainder_cent\n");
        for(var c:cases) {
            String prefix=snapshot+","+c.location().sheet()+","+c.location().row()+","+c.sourceId()+",";
            out.append(prefix).append("CASE,,,CASE,").append(c.state()).append(',').append(String.join("|",c.causes())).append(",,,,\n");
            out.append(prefix).append("PARTIES,,,COUNT_").append(c.parties().state().equals("CONFIRMED")?c.parties().members().size():"UNKNOWN").append(',').append(c.parties().state()).append(',')
                    .append(c.parties().cause()).append("|EVIDENCE_SHEET_").append(c.parties().evidenceLocation().sheet()).append("_ROW_").append(c.parties().evidenceLocation().row())
                    .append(',').append(Objects.toString(c.parties().evidenceDigest(),"")).append(",,,\n");
            for(var a:c.components())out.append(prefix).append("COMPONENT,,,").append(a.component()).append(",CASE_AMOUNT,").append(a.cause()).append(',').append(hash(snapshot+"\0"+a.originKey()+"\0"+a.normalized())).append(",,,\n");
            for(var s:c.shares())out.append(prefix).append("SHARE,").append(s.memberKey()).append(',').append(s.order()).append(',').append(s.component()).append(",PROPOSED,EQUAL_CENTS_STABLE_ORIGIN,").append(hash(snapshot+"\0"+s.memberKey()+"\0"+s.component()+"\0"+s.amount())).append(',').append(s.roundingNumerator().toPlainString()).append(',').append(s.denominator()).append(',').append(s.remainderCent()).append('\n');
            for(var b:c.balances())out.append(prefix).append("BALANCE,").append(b.memberKey()).append(",,SALDO,").append(b.saldo()==null?"PENDING":"PROPOSED").append(",TOTAL_").append(b.total()==null?"PENDING":"PROPOSED").append(',').append(b.saldo()==null?"":hash(snapshot+"\0"+b.memberKey()+"\0SALDO\0"+b.saldo())).append(",,,\n");
        }
        return out.toString();
    }
    /** Destino privado externo: conserva originales, normalizados y cada importe propuesto. */
    public String restrictedCsv(String snapshot) {
        var out=new StringBuilder("snapshot,sheet,row,source_id,kind,member_key,component,original,normalized,normalization_difference,individual_amount,rounding_numerator,denominator,saldo,total\n");
        for(var c:cases) {
            String p=snapshot+","+c.location().sheet()+","+c.location().row()+","+c.sourceId()+",";
            if(c.originalClaim()!=null)out.append(p).append("ORIGINAL_CLAIM,,REFERENCE_ONLY,").append(c.originalClaim().toPlainString()).append(",,,,,,,\n");
            if(c.originalTotal()!=null)out.append(p).append("ORIGINAL_TOTAL,,REFERENCE_ONLY,").append(c.originalTotal().toPlainString()).append(",,,,,,,\n");
            for(var original:c.sourceOriginals().entrySet())out.append(p).append("SOURCE,,").append(original.getKey()).append(',').append(original.getValue().toPlainString()).append(",,,,,,,\n");
            for(var a:c.components())out.append(p).append("COMPONENT,,").append(a.component()).append(',').append(a.original()==null?"":a.original().toPlainString()).append(',').append(a.normalized().toPlainString()).append(',').append(a.normalizationDifference()==null?"":a.normalizationDifference().toPlainString()).append(",,,,,\n");
            for(var s:c.shares())out.append(p).append("SHARE,").append(s.memberKey()).append(',').append(s.component()).append(",,,,").append(s.amount().toPlainString()).append(',').append(s.roundingNumerator().toPlainString()).append(',').append(s.denominator()).append(",,\n");
            for(var b:c.balances())out.append(p).append("BALANCE,").append(b.memberKey()).append(",,,,,,,,").append(b.saldo()==null?"":b.saldo().toPlainString()).append(',').append(b.total()==null?"":b.total().toPlainString()).append('\n');
        }
        return out.toString();
    }
}
