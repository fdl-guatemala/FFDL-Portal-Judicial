package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones;
import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones.Actor;
import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones.Hoja;
import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones.Resultado;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Lectura;
import com.ffdl.webjudicial.reportes.dto.LimitesReportes;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import org.slf4j.LoggerFactory;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
public class ExportacionReportes {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ExportacionReportes.class);

    @FunctionalInterface
    public interface Entrega {
        OutputStream abrir(int bytes) throws IOException;
    }

    private final ReporteService reportes;
    private final AuditoriaExportaciones auditoria;
    private final Semaphore cupos;

    public ExportacionReportes(ReporteService reportes, AuditoriaExportaciones auditoria, LimitesReportes limites) {
        this.reportes = reportes;
        this.auditoria = auditoria;
        // Un único cupo global garantiza también el máximo de una exportación por usuario.
        this.cupos = new Semaphore(limites.exportacionesSimultaneasGlobales());
    }

    public void exportar(JsonNode solicitud, Entrega entrega) throws IOException {
        var lectura = reportes.autorizarExportacion();
        var alcance = lectura.alcance();
        var actor = new Actor(alcance.usuarioId(), lectura.rol(), alcance.global() ? null : alcance.sucursalId());
        var consultas = ConsultaReporte.validarLibro(solicitud);
        var hojas = consultas.stream().map(consulta -> new Hoja(consulta.entidad().clave(), null, consulta.modo(),
                CatalogoConsolidado.entidadesRelacionadas(consulta))).toList();
        if (!cupos.tryAcquire()) {
            var error = new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Cupo de exportación ocupado");
            registrarFallo(actor, hojas, Resultado.RECHAZADO);
            throw error;
        }
        try {
            var libro = generar(consultas, actor, hojas, lectura);
            var hojasGeneradas = new ArrayList<Hoja>(hojas.size());
            for (int i = 0; i < hojas.size(); i++)
                hojasGeneradas.add(hojas.get(i).conFilas(libro.cantidades().get(i)));
            int filas = libro.cantidades().stream().mapToInt(Integer::intValue).sum();
            try {
                auditoria.registrar(actor, hojasGeneradas, filas, libro.archivo().size(), Resultado.GENERADO);
            } catch (RuntimeException error) {
                LOG.error("No se pudo auditar una exportación de reportes");
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo registrar la exportación");
            }
            var salida = entrega.abrir(libro.archivo().size());
            libro.archivo().entregar(salida);
            salida.flush();
        } finally {
            cupos.release();
        }
    }

    private ReporteService.LibroGenerado generar(List<ConsultaReporte.HojaValidada> consultas,
            Actor actor, List<Hoja> hojas,
            Lectura lectura) {
        try {
            return reportes.generar(consultas, lectura);
        } catch (QueryTimeoutException | TransactionTimedOutException error) {
            var rechazo = LimitesExportacion.exceso("La generación de Excel excedió el plazo");
            registrarFallo(actor, hojas, Resultado.RECHAZADO);
            throw rechazo;
        } catch (ResponseStatusException | AccessDeniedException error) {
            registrarFallo(actor, hojas, Resultado.RECHAZADO);
            throw error;
        } catch (RuntimeException | IOException error) {
            registrarFallo(actor, hojas, Resultado.ERROR);
            LOG.error("Falló la generación de un reporte ({})", error.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo generar el reporte");
        }
    }

    private void registrarFallo(Actor actor, List<Hoja> hojas, Resultado resultado) {
        try {
            auditoria.registrar(actor, hojas, null, null, resultado);
        } catch (RuntimeException error) {
            LOG.error("No se pudo auditar un rechazo o error de reportes");
        }
    }
}
