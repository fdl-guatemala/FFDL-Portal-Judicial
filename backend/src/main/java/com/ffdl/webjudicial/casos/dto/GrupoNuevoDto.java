package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.constraints.*;

public record GrupoNuevoDto(@Null Integer id, @NotBlank @Size(max = 30) String codigo,
                            @NotBlank @Size(max = 150) String nombre) {}
