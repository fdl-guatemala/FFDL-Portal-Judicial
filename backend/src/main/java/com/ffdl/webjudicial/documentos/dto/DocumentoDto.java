package com.ffdl.webjudicial.documentos.dto;

import java.time.LocalDateTime;

public record DocumentoDto(
        Integer id,
        Integer casoId,
        Integer demandadoId,
        String nombre,
        String ruta,
        String tipo,
        Integer categoriaId,
        String categoria,
        Integer tamanoBytes,
        Integer subidoPor,
        LocalDateTime subidoEn,
        Long version
) {}
