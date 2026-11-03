package com.ffdl.webjudicial.demandados.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Calculos individuales. Entradas de dos decimales; costas HALF_UP antes de sumar el total. */
public final class CalculoFinanciero {
    private static final BigDecimal LIMITE = new BigDecimal("9999999999.99");
    private static final BigDecimal PORCENTAJE = new BigDecimal("0.10");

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
        BigDecimal saldo = base(capital).add(base(administrativos)).add(base(mora));
        BigDecimal costas = saldo.add(base(cobranza)).multiply(PORCENTAJE).setScale(2, RoundingMode.HALF_UP);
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
