package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

/** Conserva el JSON de registro completo y la presencia de las marcas del caso. */
public record RegistroCompletoEntradaDto(@NotNull @Valid CasoActualizacionDto caso,
        @Positive Integer grupoId, @Valid GrupoNuevoDto grupo,
        @NotEmpty List<@NotNull @Valid DemandadoRegistroDto> demandados) {
    public RegistroCompletoDto valores(){return new RegistroCompletoDto(caso.valores(),grupoId,grupo,demandados);}
}
