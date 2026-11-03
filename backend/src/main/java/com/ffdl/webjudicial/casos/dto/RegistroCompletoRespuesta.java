package com.ffdl.webjudicial.casos.dto;

import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.grupos.dto.GrupoDto;
import java.util.List;

public record RegistroCompletoRespuesta(CasoDto caso, GrupoDto grupo, List<DemandadoDto> demandados) {}
