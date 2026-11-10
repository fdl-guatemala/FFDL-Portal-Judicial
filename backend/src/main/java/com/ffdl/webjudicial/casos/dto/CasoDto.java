package com.ffdl.webjudicial.casos.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record CasoDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @Positive Integer sucursalId,
        @Positive Integer correlativo,
        @Positive Integer grupoId,
        @Size(max = 50) String noAsistenciaFinanciera,
        @Positive Integer tipoGarantiaId,
        @NotNull LocalDate fechaTrasladoJuridico,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) @Size(max = 150) String juzgado,
        @Size(max = 50) String noExpediente,
        @Positive Integer oficialId,
        @Positive Integer tipoJuicioId,
        @Positive Integer estadoId,
        LocalDate fechaPresentacionDemanda,
        Boolean demandaPresentada,
        Boolean conLugar,
        Boolean oficiosEntregadosJuzgado,
        Boolean oficiosBancosPresentados,
        Boolean oficioSalarioPresentado,
        Boolean cancelado,
        Boolean desistido,
        Boolean archivado,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) LocalDateTime actualizadoEn,
        @PositiveOrZero Long version,
        @Positive Integer juzgadoId,
        @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)
        @Size(max = 50) String noProceso,
        Boolean transaccion,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) BigDecimal totalACobrar,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) LocalDate ultimaGestion,
        @Valid GrupoNuevoDto grupo
) {
    public CasoDto(Integer id, Integer sucursalId, Integer correlativo, Integer grupoId,
            String noAsistenciaFinanciera, Integer tipoGarantiaId, LocalDate fechaTrasladoJuridico,
            String juzgado, String noExpediente, Integer oficialId, Integer tipoJuicioId, Integer estadoId,
            LocalDate fechaPresentacionDemanda, Boolean demandaPresentada, boolean conLugar,
            boolean oficiosEntregadosJuzgado, boolean oficiosBancosPresentados, boolean oficioSalarioPresentado,
            boolean cancelado, boolean desistido, boolean archivado, LocalDateTime actualizadoEn, Long version) {
        this(id, sucursalId, correlativo, grupoId, noAsistenciaFinanciera, tipoGarantiaId, fechaTrasladoJuridico,
                juzgado, noExpediente, oficialId, tipoJuicioId, estadoId, fechaPresentacionDemanda,
                demandaPresentada, conLugar, oficiosEntregadosJuzgado, oficiosBancosPresentados,
                oficioSalarioPresentado, cancelado, desistido, archivado, actualizadoEn, version, null, null, false,
                null, null, null);
    }

    public CasoDto conResumen(BigDecimal totalACobrar, LocalDate ultimaGestion) {
        return new CasoDto(id, sucursalId, correlativo, grupoId, noAsistenciaFinanciera, tipoGarantiaId,
                fechaTrasladoJuridico, juzgado, noExpediente, oficialId, tipoJuicioId, estadoId,
                fechaPresentacionDemanda, demandaPresentada, conLugar, oficiosEntregadosJuzgado,
                oficiosBancosPresentados, oficioSalarioPresentado, cancelado, desistido, archivado,
                actualizadoEn, version, juzgadoId, noProceso, transaccion, totalACobrar, ultimaGestion, grupo);
    }
}
