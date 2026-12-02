package com.ffdl.webjudicial.casos.dto;

import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/** No admite asignaciones a demandados/casos existentes. Los derivados no son entradas. */
public record DemandadoRegistroDto(
        @Null Integer id, @Null Integer casoId,
        @NotBlank @Size(max = 150) String nombre,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) BigDecimal montoDemanda,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal capital,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal gastosAdministrativos,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal mora,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) BigDecimal gastosCobranza,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal edictos,
        @Size(max = 30) String origenDatos, @Size(max = 150) String referenciaOrigen,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal costasProcesales,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @Size(max = 36) String procedenciaCartera) {
    @Override public String toString() { return "DemandadoRegistroDto[datos reservados]"; }

    public DemandadoRegistroDto(Integer id, Integer casoId, String nombre, BigDecimal montoDemanda,
            BigDecimal capital, BigDecimal gastosAdministrativos, BigDecimal mora, BigDecimal gastosCobranza,
            BigDecimal edictos, String origenDatos, String referenciaOrigen, BigDecimal costasProcesales) {
        this(id,casoId,nombre,montoDemanda,capital,gastosAdministrativos,mora,gastosCobranza,
                edictos,origenDatos,referenciaOrigen,costasProcesales,null);
    }
    public DemandadoRegistroDto(Integer id, Integer casoId, String nombre, BigDecimal montoDemanda,
            BigDecimal capital, BigDecimal gastosAdministrativos, BigDecimal mora, BigDecimal gastosCobranza,
            BigDecimal edictos, String origenDatos, String referenciaOrigen) {
        this(id, casoId, nombre, montoDemanda, capital, gastosAdministrativos, mora, gastosCobranza,
                edictos, origenDatos, referenciaOrigen, null, null);
    }
    public DemandadoDto paraCaso(Integer nuevoCasoId) {
        return new DemandadoDto(null, nuevoCasoId, nombre, montoDemanda, capital, gastosAdministrativos,
                mora, null, gastosCobranza, costasProcesales, edictos, origenDatos, referenciaOrigen, null, procedenciaCartera);
    }
}
