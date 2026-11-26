package com.ffdl.webjudicial.historico.service;

import java.math.*;
import java.util.*;
import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.*;

/** Regla aprobada H2A.5: reparto en centavos, sin minimos ni porcentajes por persona. */
public final class HistoricalEqualDistribution {
    public List<Share> distribute(Amount component,List<Member> members) {
        if(members.isEmpty()||members.size()>10000)throw new IllegalArgumentException("Integrantes sin confirmar");
        var ordered=members.stream().sorted(Comparator.comparingInt(Member::sourceOrder)).toList();
        if(ordered.stream().map(Member::originKey).distinct().count()!=ordered.size()||ordered.stream().map(Member::sourceOrder).distinct().count()!=ordered.size())throw new IllegalArgumentException("Origen duplicado");
        BigDecimal total=CalculoFinanciero.base(component.normalized());
        if(component.original()!=null&&component.original().signum()<0)throw new IllegalArgumentException("Negativos no admitidos por el modelo");
        BigInteger cents=total.movePointRight(2).toBigIntegerExact();
        BigInteger[] division=cents.divideAndRemainder(BigInteger.valueOf(ordered.size()));
        int surplus=division[1].intValueExact();var out=new ArrayList<Share>();
        for(int i=0;i<ordered.size();i++) {
            var member=ordered.get(i);boolean extra=i<surplus;
            BigDecimal amount=new BigDecimal(division[0].add(extra?BigInteger.ONE:BigInteger.ZERO),2);
            // Diferencia exacta frente a cuota ideal: numerator / n. Evita aproximar 1/3.
            BigDecimal numerator=amount.multiply(BigDecimal.valueOf(ordered.size())).subtract(total);
            out.add(new Share(member.originKey(),member.sourceOrder(),component.component(),amount,numerator,ordered.size(),extra));
        }
        if(out.stream().map(Share::amount).reduce(BigDecimal.ZERO,BigDecimal::add).compareTo(total)!=0)throw new IllegalStateException("Reparto no conserva el total");
        return List.copyOf(out);
    }
    /** Solo con una regla de gasto ya confirmada. Se aplica una vez al caso, antes del reparto. */
    public BigDecimal caseExpense(BigDecimal base,BigDecimal rate,BigDecimal minimum) {
        Objects.requireNonNull(base);Objects.requireNonNull(rate);Objects.requireNonNull(minimum);
        CalculoFinanciero.base(base);CalculoFinanciero.base(minimum);
        if(rate.signum()<0||rate.compareTo(BigDecimal.ONE)>0)throw new IllegalArgumentException("Porcentaje invalido");
        return CalculoFinanciero.base(base.multiply(rate).max(minimum).setScale(2,RoundingMode.HALF_UP));
    }
}
