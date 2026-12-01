package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AutorizacionEfectiva;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.reportes.dto.LimitesReportes;
import com.ffdl.webjudicial.reportes.dto.ReporteDto;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.CampoElegible;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Entidad;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
@EnableConfigurationProperties(LimitesReportes.class)
public class ReporteService {
    private static final String PLAZO_VISTA = "La vista previa excedió el plazo o fue interrumpida";
    private final AccesoExpedientes acceso;
    private final SesionService sesiones;
    private final VistaPreviaService contextos;
    private final LimitesReportes limites;
    private final NamedParameterJdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate cursor;

    public ReporteService(AccesoExpedientes acceso, LimitesReportes limites, NamedParameterJdbcTemplate jdbc,
                          SesionService sesiones, VistaPreviaService contextos) {
        this.acceso = acceso;
        this.limites = limites;
        this.jdbc = jdbc;
        this.sesiones = sesiones;
        this.contextos = contextos;
        var lectura = new JdbcTemplate(jdbc.getJdbcTemplate().getDataSource());
        lectura.setFetchSize(16);
        this.cursor = new NamedParameterJdbcTemplate(lectura);
    }

    @Transactional(readOnly = true)
    public ReporteDto.Catalogo catalogo() {
        alcance();
        return new ReporteDto.Catalogo(CatalogoReportes.ENTIDADES.stream().map(CatalogoReportes.Entidad::dto).toList(),
                ConsultaReporte.TAMANO_PREDETERMINADO, ConsultaReporte.TAMANO_MAXIMO,
                ConsultaReporte.FILTROS_MAXIMOS, ConsultaReporte.ORDENAMIENTOS_MAXIMOS, limites,
                ConsultaReporte.modalidades(), CatalogoConsolidado.perfiles(), CatalogoConsolidado.operadoresNulos());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ,
            timeoutString = "${app.reportes.segundos-generacion:30}")
    public ReporteDto.Pagina previsualizar(JsonNode solicitud) {
        long vencimiento = LimitesExportacion.vencimiento(limites);
        try {
            var alcance = alcance();
            var hoja = ConsultaReporte.validarVista(solicitud);
            LimitesExportacion.verificarPlazo(vencimiento, PLAZO_VISTA);
            verificarCardinalidad(hoja.entidad());
            return previsualizar(hoja, alcance, vencimiento);
        } catch (QueryTimeoutException | TransactionTimedOutException error) {
            throw LimitesExportacion.exceso(PLAZO_VISTA);
        }
    }

    private ReporteDto.Pagina previsualizar(ConsultaReporte.HojaValidada hoja, AccesoExpedientes.Alcance alcance,
                                          long vencimiento) {
        return switch (hoja) {
            case ConsultaReporte.Independiente independiente -> {
                var consulta = independiente.consulta();
                yield pagina(PlanReporte.independiente(consulta, alcance, false), consulta.columnas(),
                        consulta.columnas().stream().map(CatalogoReportes.Campo::dto).toList(),
                        consulta.pagina(), consulta.tamano(), vencimiento);
            }
            case ConsultaReporte.Consolidada consulta -> {
                var campos = consulta.seleccion().columnas();
                yield pagina(PlanReporte.consolidado(consulta, alcance, false), campos,
                        campos.stream().map(CatalogoConsolidado.Campo::columnaVista).toList(),
                        consulta.pagina(), consulta.tamano(), vencimiento);
            }
        };
    }

    private ReporteDto.Pagina pagina(PlanReporte plan, List<? extends CampoElegible> campos,
                                     List<ReporteDto.Columna> columnas, int pagina, int tamano, long vencimiento) {
        LimitesExportacion.verificarPlazo(vencimiento, PLAZO_VISTA);
        long total = jdbc.queryForObject(plan.conteo(), plan.parametros(), Long.class);
        LimitesExportacion.verificarPlazo(vencimiento, PLAZO_VISTA);
        long totalPaginas = Math.ceilDiv(total, tamano);
        List<List<Object>> filas = List.of();
        if (pagina < totalPaginas)
            filas = jdbc.query(plan.paginada(pagina, tamano), plan.parametros(), (rs, numeroFila) -> fila(campos, rs));
        LimitesExportacion.verificarPlazo(vencimiento, PLAZO_VISTA);
        return new ReporteDto.Pagina(columnas, filas, pagina, tamano, total, totalPaginas);
    }

    private void verificarCardinalidad(Entidad entidad) {
        if (!entidad.clave().equals("grupos")) return;
        var conexion = jdbc.getJdbcTemplate();
        // Toma ACCESS SHARE sobre la misma tabla que usará el plan, sin leer filas.
        // La transacción mantiene el bloqueo hasta terminar el conteo y la lectura.
        conexion.queryForList("select 1 from casos limit 0");
        boolean grupoUnico = Boolean.TRUE.equals(conexion.queryForObject("""
                select exists (
                    select 1
                    from pg_catalog.pg_constraint c
                    join pg_catalog.pg_index i on i.indexrelid = c.conindid and i.indrelid = c.conrelid
                    join pg_catalog.pg_attribute a on a.attrelid = c.conrelid and a.attname = 'grupo_id'
                    where c.conrelid = 'casos'::regclass and c.conname = 'uq_casos_grupo'
                      and c.contype = 'u' and c.convalidated and c.conkey = array[a.attnum]
                      and i.indisunique and i.indisvalid and i.indisready and i.indislive
                      and i.indpred is null and i.indexprs is null
                )
                """, Boolean.class));
        if (!grupoUnico) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "La relación de Grupo a Expediente requiere la restricción única uq_casos_grupo");
    }

    private AccesoExpedientes.Alcance alcance() {
        if (AutorizacionEfectiva.vistaPrevia() != null) throw AccesoExpedientes.denegado();
        return acceso.lectura();
    }

    AccesoExpedientes.Lectura autorizarExportacion() {
        if (AutorizacionEfectiva.vistaPrevia() != null) throw AccesoExpedientes.denegado();
        return acceso.lecturaConRol();
    }

    AccesoExpedientes.Lectura autorizarEntrega(HttpServletRequest request) {
        var lectura = autorizarExportacion();
        if (request != null) {
            var sesion = request.getSession(false);
            if (sesion == null) throw new BadCredentialsException("Sesion invalida");
            var actual = sesiones.validar(sesion);
            contextos.exigirContextoRealVigente(request, actual);
            if (!lectura.alcance().usuarioId().equals(actual.usuario().id())) throw AccesoExpedientes.denegado();
        }
        return lectura;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ,
            timeoutString = "${app.reportes.segundos-generacion:30}")
    public LibroGenerado generar(List<ConsultaReporte.HojaValidada> hojas, AccesoExpedientes.Lectura lectura)
            throws IOException {
        if (!lectura.equals(autorizarExportacion())) throw AccesoExpedientes.denegado();
        var presupuesto = new LimitesExportacion(limites);
        var planes = hojas.stream().map(hoja -> {
            verificarCardinalidad(hoja.entidad());
            return switch (hoja) {
                case ConsultaReporte.Independiente independiente ->
                        PlanReporte.independiente(independiente.consulta(), lectura.alcance(), true);
                case ConsultaReporte.Consolidada consolidada ->
                        PlanReporte.consolidado(consolidada, lectura.alcance(), true);
            };
        }).toList();
        var cantidades = new ArrayList<Integer>(hojas.size());
        for (int i = 0; i < planes.size(); i++) {
            presupuesto.plazo();
            var plan = planes.get(i);
            plan.parametros().addValue("maxCuenta", limites.filasPorHoja() + 1);
            int cantidad = jdbc.queryForObject("select count(*) from (select 1" + plan.desde()
                    + " limit :maxCuenta) filas", plan.parametros(), Integer.class);
            presupuesto.contarHoja(cantidad, hojas.get(i).seleccion().columnas().size());
            cantidades.add(cantidad);
        }
        presupuesto.validarMemoria();
        try (var libro = new LibroExcel(presupuesto)) {
            for (int i = 0; i < hojas.size(); i++) {
                var consulta = hojas.get(i);
                var hoja = libro.hoja(consulta);
                var plan = planes.get(i);
                var columnas = consulta.seleccion().columnas();
                cursor.query(plan.seleccion(), plan.parametros(),
                        (RowCallbackHandler) rs -> hoja.agregar(fila(columnas, rs)));
                hoja.terminar();
            }
            return new LibroGenerado(libro.serializar(limites), List.copyOf(cantidades));
        }
    }

    private static List<Object> fila(List<? extends CampoElegible> campos, ResultSet rs) throws SQLException {
        var fila = new ArrayList<Object>(campos.size());
        for (int i = 0; i < campos.size(); i++)
            fila.add(rs.getObject(i + 1, campos.get(i).tipo().clase));
        return fila;
    }

    record LibroGenerado(LibroExcel.Archivo archivo, List<Integer> cantidades) {}
}
