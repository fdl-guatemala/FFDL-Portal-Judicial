package com.ffdl.webjudicial.casos.dto;

import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/** No admite asignaciones a demandados/casos existentes. Los derivados no son entradas. */
public record DemandadoRegistroDto(
        @Null Integer id, @Null Integer casoId,
        @NotBlank @Size(max = 150) String nombre,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal montoDemanda,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal capital,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal gastosAdministrativos,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal mora,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal gastosCobranza,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal edictos,
        @Size(max = 30) String origenDatos, @Size(max = 150) String referenciaOrigen) {
    public DemandadoDto paraCaso(Integer nuevoCasoId) {
        return new DemandadoDto(null, nuevoCasoId, nombre, montoDemanda, capital, gastosAdministrativos,
                mora, null, gastosCobranza, null, edictos, origenDatos, referenciaOrigen, null);
    }
}
