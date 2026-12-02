package com.ffdl.webjudicial.demandados.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Cálculo de importes individuales y lectura de sus componentes almacenados. */
public final class CalculoFinanciero {
    private static final BigDecimal LIMITE = new BigDecimal("9999999999.99");
    private static final BigDecimal COSTAS_INICIALES = new BigDecimal("500.00");
    public static final BigDecimal GASTOS_COBRANZA_ALTA_MANUAL = new BigDecimal("350.00");
    public static final String VERSION_ASIGNACION_CARTERA = "CARTERA-1";

    private CalculoFinanciero() {}

    /** Único punto de correspondencia M4.6. Cambiar la regla exige cambiar su versión.
     * Suma exacta: no redondea ni altera los cuatro componentes de la fuente.
     * La validación monetaria judicial sigue en base()/calcular() al guardar.
     */
    public static AsignacionCartera asignarCartera(BigDecimal capVencid, BigDecimal gaEnmora,
                                                 BigDecimal gaVencido, BigDecimal intMorato) {
        return new AsignacionCartera(VERSION_ASIGNACION_CARTERA,
                java.util.Objects.requireNonNull(capVencid),
                java.util.Objects.requireNonNull(gaEnmora).add(java.util.Objects.requireNonNull(gaVencido)),
                java.util.Objects.requireNonNull(intMorato));
    }

    public record AsignacionCartera(String version, BigDecimal capital,
                                   BigDecimal gastosAdministrativos, BigDecimal mora) {
        public java.util.Map<String, BigDecimal> valores() {
            return java.util.Map.of("capital",capital,"gastosAdministrativos",gastosAdministrativos,"mora",mora);
        }
        public java.util.Map<String, BigDecimal> diferencias(BigDecimal capitalGuardado,
                BigDecimal gastosGuardados, BigDecimal moraGuardada) {
            return java.util.Map.of("capital",capitalGuardado.subtract(capital),
                    "gastosAdministrativos",gastosGuardados.subtract(gastosAdministrativos),
                    "mora",moraGuardada.subtract(mora));
        }
        @Override public String toString() { return "AsignacionCartera[datos reservados]"; }
    }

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
        BigDecimal total = total(saldo, cobranza == null ? BigDecimal.ZERO : cobranza,
                costas, edictos == null ? BigDecimal.ZERO : edictos);
        validar(saldo);
        validar(costas);
        validar(total);
        return new Resultado(saldo, costas, total);
    }

    /** Usa los componentes almacenados y propaga el desconocimiento de cualquiera de ellos. */
    public static BigDecimal total(BigDecimal saldo, BigDecimal cobranza, BigDecimal costas, BigDecimal edictos) {
        if (saldo == null || cobranza == null || costas == null || edictos == null) return null;
        return saldo.add(cobranza).add(costas).add(edictos).setScale(2, RoundingMode.HALF_UP);
    }

    public record Resultado(BigDecimal saldoSistema, BigDecimal costasProcesales, BigDecimal totalCobrar) {}
}
