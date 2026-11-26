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
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

public class LegacyPreparacionService {
    private final LegacyPreparacionAcceso acceso;
    private final LegacyPreviewStore vistas;
    private final LegacyCapturaMapper mapper;
    private final LegacyPreparacionRepository repositorio;
    private final LegacyEventoRepository eventos;

    public LegacyPreparacionService(LegacyPreparacionAcceso acceso, LegacyPreviewStore vistas, LegacyCapturaMapper mapper,
                                    LegacyPreparacionRepository repositorio, LegacyEventoRepository eventos) {
        this.acceso = acceso;
        this.vistas = vistas;
        this.mapper = mapper;
        this.repositorio = repositorio;
        this.eventos = eventos;
    }

    public record Guardado(UUID loteId, long analisisId, boolean nuevo) {}

    @Transactional(transactionManager = TRANSACCIONES, isolation = Isolation.READ_COMMITTED)
    public Guardado guardar(UUID vistaId) {
        return guardar(vistaId, null);
    }

    @Transactional(transactionManager = TRANSACCIONES, isolation = Isolation.READ_COMMITTED)
    public Guardado guardarDesdeSesion(UUID vistaId, String sesion) {
        return guardar(vistaId, Objects.requireNonNull(sesion));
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

    private Guardado guardar(UUID vistaId, String sesion) {
        int actor = acceso.exigirAdminReal();
        var captura = mapper.mapear(vista(actor, vistaId, sesion));
        try {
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
            // Una revocación posterior a esta lectura JPA independiente puede coincidir con el commit JDBC.
            exigirAcceso(lote, actor);
            if (sesion != null) vistas.getParaGuardar(actor, vistaId, sesion);
            return new Guardado(lote.id(), analisis.id(), analisis.nuevo());
        } catch (DataAccessException ex) {
            // Las excepciones del driver pueden reproducir valores de una fila.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo guardar el lote legacy");
        }
    }

    private LegacyPreviewStore.Lot vista(int actor, UUID vistaId, String sesion) {
        return sesion == null ? vistas.get(actor, vistaId) : vistas.getParaGuardar(actor, vistaId, sesion);
    }

    private void exigirAcceso(LegacyPreparacionRepository.Lote lote, int actor) {
        if (acceso.exigirAdminReal() != actor) throw AccesoExpedientes.denegado();
        if (!repositorio.vigente(lote))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lote legacy no vigente");
    }
}
