package com.ffdl.webjudicial.demandados.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;

public record DemandadoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotNull @Positive Integer casoId,
        @NotBlank @Size(max = 150) String nombre,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) BigDecimal montoDemanda,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal capital,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal gastosAdministrativos,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal mora,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) BigDecimal saldoSistema,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) BigDecimal gastosCobranza,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal costasProcesales,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal edictos,
        @Size(max = 30) String origenDatos,
        @Size(max = 150) String referenciaOrigen,
        @PositiveOrZero Long version,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @Size(max = 36) String procedenciaCartera
) {
    @Override public String toString() { return "DemandadoDto[datos reservados]"; }

    public DemandadoDto(Integer id, Integer casoId, String nombre, BigDecimal montoDemanda,
                        BigDecimal capital, BigDecimal gastosAdministrativos, BigDecimal mora, BigDecimal saldoSistema,
                        BigDecimal gastosCobranza, BigDecimal costasProcesales, BigDecimal edictos,
                        String origenDatos, String referenciaOrigen, Long version) {
        this(id,casoId,nombre,montoDemanda,capital,gastosAdministrativos,mora,saldoSistema,gastosCobranza,
                costasProcesales,edictos,origenDatos,referenciaOrigen,version,null);
    }

    @JsonProperty(value = "totalCobrar", access = JsonProperty.Access.READ_ONLY)
    public BigDecimal totalCobrar() {
        return CalculoFinanciero.total(saldoSistema, gastosCobranza, costasProcesales, edictos);
    }
}
