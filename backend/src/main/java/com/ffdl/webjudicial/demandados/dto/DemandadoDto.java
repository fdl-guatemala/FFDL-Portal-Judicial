package com.ffdl.webjudicial.demandados.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record DemandadoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotNull @Positive Integer casoId,
        @NotBlank @Size(max = 150) String nombre,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal montoDemanda,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal capital,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal gastosAdministrativos,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal mora,
        @Digits(integer = 10, fraction = 2) BigDecimal saldoSistema,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal gastosCobranza,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal costasProcesales,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal edictos,
        @Size(max = 30) String origenDatos,
        @Size(max = 150) String referenciaOrigen,
        @PositiveOrZero Long version
) {}
