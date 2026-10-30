package com.ffdl.webjudicial.sucursales.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SucursalDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotBlank @Size(max = 10) String codigo,
        @NotBlank @Size(max = 100) String nombre
) {
}
