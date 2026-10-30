package com.ffdl.webjudicial.auth.dto;

public record LoginResponse(String accessToken, String tokenType, long expiresIn, UsuarioAutenticadoDto usuario) {
    @Override
    public String toString() { return "LoginResponse[token protegido]"; }
}
