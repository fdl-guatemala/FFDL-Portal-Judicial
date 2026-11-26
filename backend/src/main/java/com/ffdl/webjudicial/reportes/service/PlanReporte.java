package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.CampoElegible;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Entidad;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Tipo;
import com.ffdl.webjudicial.reportes.service.ConsultaReporte.Seleccion;
import java.util.ArrayList;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

record PlanReporte(String desde, String seleccion, MapSqlParameterSource parametros) {

    static PlanReporte independiente(ConsultaReporte consulta, Alcance alcance, boolean exportacion) {
        var entidad = consulta.entidad();
        return preparar(entidad, entidad.desde(), consulta.seleccion(), alcance,
                entidad.restriccion().apply(alcance), exportacion);
    }

    static PlanReporte consolidado(ConsultaReporte.Consolidada consulta, Alcance alcance, boolean exportacion) {
        var origen = CatalogoConsolidado.origen(consulta, alcance);
        return preparar(consulta.entidad(), origen.desde(), consulta.seleccion(), alcance,
                origen.restriccion(), exportacion);
    }

    String conteo() {
        return "select count(*)" + desde;
    }

    String paginada(int pagina, int tamano) {
        parametros.addValue("limite", tamano).addValue("desplazamiento", (long) pagina * tamano);
        return seleccion + " limit :limite offset :desplazamiento";
    }

    private static <C extends CampoElegible> PlanReporte preparar(
            Entidad entidad, String origen, Seleccion<C> consulta, Alcance alcance,
            String restriccion, boolean exportacion) {
        var parametros = new MapSqlParameterSource();
        var condiciones = new ArrayList<String>();
        if (!alcance.global()) {
            condiciones.add("c.sucursal_id = :sucursalEfectiva");
            parametros.addValue("sucursalEfectiva", alcance.sucursalId());
        }
        if (!restriccion.isEmpty()) condiciones.add(restriccion);
        for (int i = 0; i < consulta.filtros().size(); i++) {
            var filtro = consulta.filtros().get(i);
            String parametro = "f" + i;
            String expresion = filtro.campo().expresion();
            if (!CatalogoConsolidado.esOperadorNulo(filtro.operador())) parametros.addValue(parametro, filtro.valor());
            condiciones.add(switch (filtro.operador()) {
                case "eq" -> expresion + " = :" + parametro;
                case "gte" -> expresion + " >= :" + parametro;
                case "lte" -> expresion + " <= :" + parametro;
                case "contiene" -> "strpos(lower(" + expresion + "), lower(:" + parametro + ")) > 0";
                case "esNulo" -> "(" + expresion + ") is null";
                case "noEsNulo" -> "(" + expresion + ") is not null";
                default -> throw new IllegalStateException("Operador de reporte sin implementación");
            });
        }
        String desde = " from " + origen
                + (condiciones.isEmpty() ? "" : " where " + String.join(" and ", condiciones));
        // El carácter adicional permite detectar textos que Excel no admite sin cargarlos completos.
        String proyeccion = consulta.columnas().stream().map(campo ->
                        exportacion && campo.tipo() == Tipo.TEXTO
                                ? "left(" + campo.expresion() + ", 32768)" : campo.expresion())
                .collect(Collectors.joining(", "));
        var orden = new ArrayList<String>();
        for (var criterio : consulta.orden()) {
            orden.add(criterio.campo().expresion() + (criterio.descendente() ? " desc" : " asc") + " nulls last");
        }
        orden.add(entidad.id() + " asc");
        return new PlanReporte(desde, "select " + proyeccion + desde + " order by " + String.join(", ", orden),
                parametros);
    }
}
