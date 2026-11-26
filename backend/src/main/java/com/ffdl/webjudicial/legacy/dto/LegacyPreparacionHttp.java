package com.ffdl.webjudicial.legacy.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class LegacyPreparacionHttp {
    private LegacyPreparacionHttp() {}

    public enum Estado { VIGENTE, EXPIRADO, SIN_PLAZO, PURGADO }

    public record Conteos(int totalFilas, int filasVElegibles, int filasVInvalidas, int filasFExcluidas,
                          int filasFInvalidas, int filasIndicadorInvalido) {}

    public record Analisis(int numero, String versionLector, String versionReglas, Conteos conteos) {}

    public record Lote(UUID id, String fuente, OffsetDateTime creadoEn, OffsetDateTime retenerHasta, Estado estado,
                       @JsonInclude(JsonInclude.Include.NON_NULL) Analisis analisis) {}

    public record Pagina(List<Lote> lotes, int page, int size, long total) {}
}
