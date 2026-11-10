package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record RegistroCompletoDto(@NotNull @Valid CasoDto caso, @Positive Integer grupoId,
                                 @Valid GrupoNuevoDto grupo,
                                 @NotEmpty List<@NotNull @Valid DemandadoRegistroDto> demandados) {
    public RegistroCompletoDto(CasoDto caso, GrupoNuevoDto grupo,
                               List<@NotNull @Valid DemandadoRegistroDto> demandados) {
        this(caso, null, grupo, demandados);
    }
}
