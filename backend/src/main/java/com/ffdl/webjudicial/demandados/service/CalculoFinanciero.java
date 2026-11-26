package com.ffdl.webjudicial.demandados.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Importes individuales: seis conceptos, sin porcentajes ni suma de metadatos. */
public final class CalculoFinanciero {
    private static final BigDecimal LIMITE = new BigDecimal("9999999999.99");
    public static final BigDecimal COSTAS_INICIALES = new BigDecimal("500.00");

    private CalculoFinanciero() {}

    public static BigDecimal base(BigDecimal valor) {
        BigDecimal normalizado = valor == null ? new BigDecimal("0.00") : valor;
        validar(normalizado);
        try {
            return normalizado.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Los importes admiten dos decimales");
        }
    }

    public static void validar(BigDecimal valor) {
        if (valor != null && (valor.signum() < 0 || valor.compareTo(LIMITE) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Importe fuera del rango numeric(12,2)");
        }
    }

    public static Resultado calcular(BigDecimal capital, BigDecimal administrativos, BigDecimal mora,
                                     BigDecimal cobranza, BigDecimal edictos) {
        return calcular(capital, administrativos, mora, cobranza, edictos, null);
    }

    public static Resultado calcular(BigDecimal capital, BigDecimal administrativos, BigDecimal mora,
                                     BigDecimal cobranza, BigDecimal edictos, BigDecimal costasIngresadas) {
        BigDecimal saldo = base(capital).add(base(administrativos)).add(base(mora));
        BigDecimal costas = costasIngresadas == null
                ? saldo.multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP)
                        .max(COSTAS_INICIALES)
                : base(costasIngresadas);
        BigDecimal total = total(saldo, cobranza, costas, edictos);
        validar(saldo);
        validar(costas);
        validar(total);
        return new Resultado(saldo, costas, total);
    }

    /** Usa los derivados almacenados. Un saldo historico desconocido conserva total desconocido. */
    public static BigDecimal total(BigDecimal saldo, BigDecimal cobranza, BigDecimal costas, BigDecimal edictos) {
        if (saldo == null || costas == null) return null;
        return saldo.add(cobranza == null ? BigDecimal.ZERO : cobranza).add(costas)
                .add(edictos == null ? BigDecimal.ZERO : edictos).setScale(2, RoundingMode.HALF_UP);
    }

    public record Resultado(BigDecimal saldoSistema, BigDecimal costasProcesales, BigDecimal totalCobrar) {}
}
