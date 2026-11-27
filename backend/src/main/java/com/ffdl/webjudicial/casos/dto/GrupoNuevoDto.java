package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.constraints.*;

public record GrupoNuevoDto(@Null Integer id, @NotBlank @Size(max = 30) String codigo,
                            @Size(max = 150) @Pattern(regexp = "(?sU).*\\S.*") String nombre) {}
