package com.ffdl.webjudicial.legacy.service;

import static com.ffdl.webjudicial.legacy.config.LegacyPreparacionConexionConfig.TRANSACCIONES;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.legacy.dto.LegacyPreparacionHttp;
import com.ffdl.webjudicial.legacy.repository.LegacyEventoRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository;
import java.util.UUID;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

public class LegacyPreparacionService {
    private final LegacyPreparacionAcceso acceso;
    private final LegacyPreviewStore vistas;
    private final LegacyCapturaMapper mapper;
    private final LegacyPreparacionRepository repositorio;
    private final LegacyEventoRepository eventos;
    private final TransactionTemplate transaccionFinanciera;

    public LegacyPreparacionService(LegacyPreparacionAcceso acceso, LegacyPreviewStore vistas, LegacyCapturaMapper mapper,
                                    LegacyPreparacionRepository repositorio, LegacyEventoRepository eventos,
                                    PlatformTransactionManager gestorFinanciero) {
        this.acceso = acceso;
        this.vistas = vistas;
        this.mapper = mapper;
        this.repositorio = repositorio;
        this.eventos = eventos;
        this.transaccionFinanciera = new TransactionTemplate(gestorFinanciero);
        this.transaccionFinanciera.setIsolationLevelName("ISOLATION_READ_COMMITTED");
        this.transaccionFinanciera.setPropagationBehaviorName("PROPAGATION_REQUIRES_NEW");
    }

    public record Guardado(UUID loteId, long analisisId, boolean nuevo) {}

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.READ_COMMITTED, timeout = 15)
    public Guardado guardar(UUID vistaId) {
        return guardarEnTransaccion(vistaId, null);
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.READ_COMMITTED, timeout = 15)
    public Guardado guardarDesdeSesion(UUID vistaId, String sesion) {
        return guardarEnTransaccion(vistaId, Objects.requireNonNull(sesion));
    }

    @Transactional(transactionManager = TRANSACCIONES, readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LegacyPreparacionHttp.Pagina listar(int page, int size) {
        int actor = acceso.exigirAdminReal();
        if (page < 0 || size < 1 || size > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paginación inválida");
        var lotes = repositorio.listarPropios(actor, size, (long) page * size);
        return new LegacyPreparacionHttp.Pagina(lotes, page, size, repositorio.contarPropios(actor));
    }

    @Transactional(transactionManager = TRANSACCIONES, readOnly = true)
    public LegacyPreparacionHttp.Lote consultar(UUID id) {
        var lote = repositorio.buscarPropio(acceso.exigirAdminReal(), id);
        if (lote == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no disponible");
        return lote;
    }

    private Guardado guardarEnTransaccion(UUID vistaId, String sesion) {
        try {
            return acceso.coordinarSesion(() ->
                    transaccionFinanciera.execute(estado -> guardarFinanciero(vistaId, sesion)));
        } catch (DataAccessException | TransactionException ex) {
            // Las excepciones del driver pueden reproducir valores de una fila.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo guardar el lote legacy");
        }
    }

    private Guardado guardarFinanciero(UUID vistaId, String sesion) {
        int actor = acceso.exigirAdminReal();
        var captura = mapper.mapear(vista(actor, vistaId, sesion));
        var lote = repositorio.reservarLote(actor, captura.archivo());
        exigirAcceso(lote, actor);
        // Esperar un guardado concurrente puede consumir la vigencia de la vista.
        vista(actor, vistaId, sesion);
        var analisis = repositorio.guardarAnalisis(lote.id(), actor, captura);
        if (analisis == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La versión requiere un reproceso autorizado");
        if (analisis.nuevo()) {
            repositorio.guardarDetalle(analisis.id(), captura);
            eventos.registrarGuardado(lote.id(), analisis.id(), actor);
        }
        acceso.exigirAdminParaConfirmar(actor);
        exigirVigente(lote);
        if (sesion != null) vistas.getParaGuardar(actor, vistaId, sesion);
        return new Guardado(lote.id(), analisis.id(), analisis.nuevo());
    }

    private LegacyPreviewStore.Lot vista(int actor, UUID vistaId, String sesion) {
        return sesion == null ? vistas.get(actor, vistaId) : vistas.getParaGuardar(actor, vistaId, sesion);
    }

    private void exigirAcceso(LegacyPreparacionRepository.Lote lote, int actor) {
        if (acceso.exigirAdminReal() != actor) throw AccesoExpedientes.denegado();
        exigirVigente(lote);
    }

    private void exigirVigente(LegacyPreparacionRepository.Lote lote) {
        if (!repositorio.vigente(lote))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lote legacy no vigente");
    }
}
