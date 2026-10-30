package com.ffdl.webjudicial.casos.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record CasoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @Positive Integer sucursalId,
        @NotNull @Positive Integer correlativo,
        @Positive Integer grupoId,
        @Size(max = 50) String noAsistenciaFinanciera,
        @Positive Integer tipoGarantiaId,
        @NotNull LocalDate fechaTrasladoJuridico,
        @Size(max = 150) String juzgado,
        @Size(max = 50) String noExpediente,
        @Positive Integer oficialId,
        @Positive Integer tipoJuicioId,
        @Positive Integer estadoId,
        LocalDate fechaPresentacionDemanda,
        boolean demandaPresentada,
        boolean conLugar,
        boolean oficiosEntregadosJuzgado,
        boolean oficiosBancosPresentados,
        boolean oficioSalarioPresentado,
        boolean cancelado,
        boolean desistido,
        boolean archivado,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) LocalDateTime actualizadoEn,
        @PositiveOrZero Long version
) {}
