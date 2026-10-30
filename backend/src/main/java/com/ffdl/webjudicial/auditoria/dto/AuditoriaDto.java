package com.ffdl.webjudicial.auditoria.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.Map;

public record AuditoriaDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Long id,
        @NotNull @Positive Integer usuarioId,
        @NotBlank @Size(max = 20) String accion,
        @NotBlank @Size(max = 50) String tabla,
        @NotNull @Positive Integer registroId,
        Map<String, Object> valorAnterior,
        Map<String, Object> valorNuevo,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) LocalDateTime fecha
) {}
