package com.ffdl.webjudicial.documentos.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

public record DocumentoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotNull @Positive Integer casoId,
        @Positive Integer demandadoId,
        @NotBlank @Size(max = 255) String nombre,
        @NotBlank @Size(max = 500) String ruta,
        @NotBlank @Size(max = 100) String tipo,
        @NotNull @Positive Integer categoriaId,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) String categoria,
        @NotNull @Positive Integer tamanoBytes,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer subidoPor,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) LocalDateTime subidoEn,
        @PositiveOrZero Long version
) {
    public DocumentoDto(Integer id, Integer casoId, Integer demandadoId, String nombre, String ruta,
                        String tipo, Integer tamanoBytes, Integer subidoPor, LocalDateTime subidoEn,
                        Long version) {
        this(id, casoId, demandadoId, nombre, ruta, tipo, null, "Otro", tamanoBytes, subidoPor, subidoEn, version);
    }
}
