package com.ffdl.webjudicial.auth.dto;

import java.time.Instant;

public record SesionResponse(UsuarioAutenticadoDto usuario, Instant expiresAt, boolean persistente) {}
