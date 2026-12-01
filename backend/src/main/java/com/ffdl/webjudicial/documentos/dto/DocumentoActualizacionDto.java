package com.ffdl.webjudicial.documentos.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties({"id", "ruta", "tipo", "tamanoBytes", "categoria", "subidoPor", "subidoEn"})
public record DocumentoActualizacionDto(
        @NotNull @Positive Integer casoId,
        @Positive Integer demandadoId,
        @NotBlank @Size(max = 255) String nombre,
        @NotNull @Positive Integer categoriaId,
        @PositiveOrZero Long version
) {}
