package com.ffdl.webjudicial.reportes.dto;

import java.util.List;

public final class ReporteDto {
    private ReporteDto() {}

    public record Catalogo(List<Entidad> entidades, int tamanoPredeterminado, int tamanoMaximo,
                           int filtrosMaximos, int ordenamientosMaximos, LimitesReportes limites,
                           List<Modalidad> modalidades, List<PerfilConsolidado> consolidados,
                           List<OperadorNulo> operadoresNulos) {}
    public record Entidad(String clave, String etiqueta, List<Columna> columnas) {}
    public record Columna(String clave, String etiqueta, String tipo, List<String> operadores, boolean ordenable) {}
    public record Modalidad(String clave, String etiqueta, boolean predeterminada, boolean ejecutable,
                            boolean exportable) {}
    public record OperadorNulo(String clave, String etiqueta) {}
    public record PerfilConsolidado(String entidad, List<RutaConsolidada> rutas, List<ColumnaConsolidada> columnas) {}
    public record RutaConsolidada(String clave, String entidad, boolean opcional, boolean mismoExpediente) {}
    public record ColumnaConsolidada(String clave, String etiqueta, String entidadOrigen, String ruta, String tipo,
                                     boolean admiteNulos, List<String> operadores, boolean ordenable,
                                     List<String> alias) {}
    public record Pagina(List<Columna> columnas, List<List<Object>> filas, int pagina, int tamano,
                         long total, long totalPaginas) {}
}
