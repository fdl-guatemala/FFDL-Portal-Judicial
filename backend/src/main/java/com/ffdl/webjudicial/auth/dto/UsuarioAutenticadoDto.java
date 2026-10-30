package com.ffdl.webjudicial.auth.dto;

public record UsuarioAutenticadoDto(
        Integer id, String nombre, String correo, Integer rolId, String rol, Integer sucursalId
) {}
