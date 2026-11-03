package com.ffdl.webjudicial.usuarios.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

public record UsuarioDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotBlank @Size(max = 100) String nombre,
        @NotBlank @Email @Size(max = 150) String correo,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @NotBlank @Size(max = 72) String contrasena,
        @NotNull @Positive Integer rolId,
        @Positive Integer sucursalId,
        Boolean activo,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) LocalDateTime creadoEn,
        @PositiveOrZero Long version
) {
    @Override
    public String toString() { return "UsuarioDto[credenciales protegidas]"; }
}
