package com.ffdl.webjudicial.categoriasdocumentos.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoriaDocumentoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotBlank @Size(max = 100) String nombre
) {}
