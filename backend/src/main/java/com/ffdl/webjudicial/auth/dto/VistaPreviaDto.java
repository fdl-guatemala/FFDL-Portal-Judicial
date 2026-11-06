package com.ffdl.webjudicial.auth.dto;

/** Contexto de autorizacion; nunca representa otra cuenta de usuario. */
public record VistaPreviaDto(boolean disponible, boolean activa, Integer rolId, String rol,
                             Integer sucursalId, String revision) {
    public static VistaPreviaDto inactiva(boolean disponible, String revision) {
        return new VistaPreviaDto(disponible, false, null, null, null, revision);
    }
}
