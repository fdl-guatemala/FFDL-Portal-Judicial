package com.ffdl.webjudicial.auth.dto;

import java.time.Instant;

public record SesionResponse(UsuarioAutenticadoDto usuario, Instant expiresAt, boolean persistente,
                             VistaPreviaDto vistaPrevia) {
    public SesionResponse(UsuarioAutenticadoDto usuario, Instant expiresAt, boolean persistente) {
        this(usuario, expiresAt, persistente, VistaPreviaDto.inactiva(false, "0"));
    }
}
