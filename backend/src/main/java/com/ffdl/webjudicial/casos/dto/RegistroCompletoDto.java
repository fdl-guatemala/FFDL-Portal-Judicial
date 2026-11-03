package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record RegistroCompletoDto(@NotNull @Valid CasoDto caso, @Valid GrupoNuevoDto grupo,
                                 @NotEmpty List<@NotNull @Valid DemandadoRegistroDto> demandados) {}
