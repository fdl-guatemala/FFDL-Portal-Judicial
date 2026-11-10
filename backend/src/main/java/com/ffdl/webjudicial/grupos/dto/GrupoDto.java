package com.ffdl.webjudicial.grupos.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GrupoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotBlank @Size(max = 30) String codigo,
        @Size(max = 150) String nombre,
        @jakarta.validation.constraints.PositiveOrZero Long version,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer casoId
) {
    public GrupoDto(Integer id, String codigo, String nombre, Long version) {
        this(id, codigo, nombre, version, null);
    }
}
