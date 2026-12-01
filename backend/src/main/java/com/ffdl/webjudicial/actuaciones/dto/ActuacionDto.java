package com.ffdl.webjudicial.actuaciones.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record ActuacionDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotNull @Positive Integer casoId,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer demandadoId,
        @NotNull LocalDate fecha,
        @NotBlank String descripcion,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer usuarioId,
        @PositiveOrZero Long version
) {}
