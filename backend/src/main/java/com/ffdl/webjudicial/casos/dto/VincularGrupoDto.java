package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record VincularGrupoDto(@NotNull @PositiveOrZero Long versionCaso,
                              @NotNull @Valid GrupoNuevoDto grupo) {}
