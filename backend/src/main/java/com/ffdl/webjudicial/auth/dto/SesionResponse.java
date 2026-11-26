package com.ffdl.webjudicial.auth.dto;

import java.time.Instant;

public record SesionResponse(UsuarioAutenticadoDto usuario, Instant expiresAt, boolean persistente,
                             VistaPreviaDto vistaPrevia, boolean historicalExcel) {
    public SesionResponse(UsuarioAutenticadoDto usuario, Instant expiresAt, boolean persistente, VistaPreviaDto vistaPrevia) {
        this(usuario, expiresAt, persistente, vistaPrevia, false);
    }
    public SesionResponse(UsuarioAutenticadoDto usuario, Instant expiresAt, boolean persistente) {
        this(usuario, expiresAt, persistente, VistaPreviaDto.inactiva(false, "0"));
    }
}
