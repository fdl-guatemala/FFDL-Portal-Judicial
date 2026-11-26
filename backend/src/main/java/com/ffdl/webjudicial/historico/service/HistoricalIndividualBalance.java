package com.ffdl.webjudicial.historico.service;

import java.math.BigDecimal;
import java.util.*;
import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;
import org.springframework.web.server.ResponseStatusException;

/** Adaptador historico de solo calculo: exige bases individuales explicitas antes de llamar al calculador habitual. */
public final class HistoricalIndividualBalance {
    public enum Base { CAPITAL, ADMINISTRATIVOS, MORA, COBRANZA, EDICTOS, COSTAS }
    public record Result(boolean calculable,List<Base> missing,List<String> causes,CalculoFinanciero.Resultado calculated) {
        public Result {missing=List.copyOf(missing);causes=List.copyOf(causes);}
        @Override public String toString(){return "IndividualBalance[calculable="+calculable+",redacted]";}
    }
    public Result assess(boolean individuallyVerified,Map<Base,BigDecimal> bases) {
        var missing=Arrays.stream(Base.values()).filter(b->bases.get(b)==null).toList();
        if(!individuallyVerified)return new Result(false,missing,List.of("INDIVIDUAL_MEMBERSHIP_OR_OWNERSHIP_UNVERIFIED"),null);
        if(!missing.isEmpty())return new Result(false,missing,List.of("EXPLICIT_INDIVIDUAL_BASES_MISSING"),null);
        try {
            // El calculador totaliza cobranza/edictos directamente. Validar tambien esas
            // bases con la misma regla vigente evita aceptar signos o precision invalidos.
            for(var base:Base.values())CalculoFinanciero.base(bases.get(base));
            // No se invoca la sobrecarga que introduce costas 500, ni base(null) que introduce cero.
            var result=CalculoFinanciero.calcular(bases.get(Base.CAPITAL),bases.get(Base.ADMINISTRATIVOS),bases.get(Base.MORA),
                    bases.get(Base.COBRANZA),bases.get(Base.EDICTOS),bases.get(Base.COSTAS));
            return new Result(true,List.of(),List.of(),result);
        }catch(ResponseStatusException e){return new Result(false,List.of(),List.of("INDIVIDUAL_BASE_PRECISION_SIGN_OR_RANGE_INVALID"),null);}
    }
}
