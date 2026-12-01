package com.ffdl.webjudicial.reportes.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("app.reportes")
@Validated
public record LimitesReportes(
        @DefaultValue("25000") @Min(1) @Max(25000) int filasPorHoja,
        @DefaultValue("50000") @Min(1) @Max(50000) int filasPorLibro,
        @DefaultValue("500000") @Min(1) @Max(500000) int celdas,
        @DefaultValue("20971520") @Min(1) @Max(20971520) int bytesSalida,
        @DefaultValue("1") @Min(1) @Max(1) int exportacionesSimultaneasGlobales,
        @DefaultValue("30") @Min(1) @Max(60) int segundosGeneracion,
        @DefaultValue("16777216") @Min(1) @Max(16777216) int bytesTexto) {
    @JsonProperty("exportacionesSimultaneasPorUsuario")
    public int exportacionesSimultaneasPorUsuario() {
        return exportacionesSimultaneasGlobales;
    }
}
