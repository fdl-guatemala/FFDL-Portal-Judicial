package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;

import com.ffdl.webjudicial.legacy.dto.LegacyCartera;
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
        int actor = acceso.exigirActorReal();
        var captura = mapper.mapear(vista(actor, vistaId, sesion));
        var destino = captura.archivo().cartera() ? acceso.exigirCartera(captura.archivo().sucursalId()) : null;
        if (destino == null) acceso.exigirAdminReal();
        else repositorio.bloquearPublicacion(destino.sucursal());
        var lote = repositorio.reservarLote(actor, captura.archivo());
        if (destino == null) exigirAcceso(lote, actor);
        else exigirVigente(lote);
        // Esperar un guardado concurrente puede consumir la vigencia de la vista.
        vista(actor, vistaId, sesion);
        var analisis = repositorio.guardarAnalisis(lote.id(), actor, captura);
        if (analisis == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La versión requiere un reproceso autorizado");
        if (analisis.nuevo()) {
            repositorio.guardarDetalle(analisis.id(), captura);
            eventos.registrarGuardado(lote.id(), analisis.id(), actor);
        }
        if (destino == null) acceso.exigirAdminParaConfirmar(actor);
        else acceso.exigirCarteraParaConfirmar(destino);
        exigirVigente(lote);
        if (sesion != null) vistas.getParaGuardar(actor, vistaId, sesion);
        return new Guardado(lote.id(), analisis.id(), analisis.nuevo());
    }

    public record Publicar(Integer sucursalId, UUID solicitudId, UUID loteId, Long analisisId, Long versionEsperada) {}

    @Transactional(transactionManager = TRANSACCIONES, readOnly = true)
    public LegacyPreparacionRepository.Publicacion publicacion(int sucursal) {
        var destino = acceso.exigirCartera(sucursal);
        return repositorio.publicacion(destino.sucursal());
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.READ_COMMITTED, timeout = 15)
    public LegacyEventoRepository.Publicado publicar(Publicar comando) {
        if (comando == null || comando.solicitudId() == null || comando.loteId() == null
                || comando.analisisId() == null || comando.analisisId() <= 0
                || comando.versionEsperada() == null || comando.versionEsperada() < 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Solicitud de publicación inválida");
        try {
            return acceso.coordinarSesion(() -> transaccionFinanciera.execute(estado -> {
                var destino = acceso.exigirCartera(comando.sucursalId());
                var anterior = repositorio.bloquearPublicacion(destino.sucursal());
                var resultado = eventos.resultado(destino.sucursal(), comando.solicitudId());
                if (resultado != null) {
                    if (!resultado.loteId().equals(comando.loteId()) || resultado.analisisId() != comando.analisisId()
                            || resultado.version()-1 != comando.versionEsperada())
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Solicitud ya utilizada");
                    acceso.exigirCarteraParaConfirmar(destino);
                    return resultado;
                }
                if (anterior.version() != comando.versionEsperada())
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "La publicación cambió; actualice la versión");
                var candidato = repositorio.candidato(destino.sucursal(), comando.loteId(), comando.analisisId());
                if (candidato == null) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Candidato no publicable en esta sucursal");
                exigirVigente(candidato);
                repositorio.sustituirPublicacion(anterior, comando.loteId(), comando.analisisId());
                resultado = eventos.registrarPublicacion(anterior, comando.solicitudId(), comando.loteId(),
                        comando.analisisId(), destino.actor());
                acceso.exigirCarteraParaConfirmar(destino);
                exigirVigente(candidato);
                return resultado;
            }));
        } catch (DataAccessException | TransactionException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo publicar la cartera");
        }
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW,
            isolation = Isolation.READ_COMMITTED, timeout = 15)
    public LegacyCartera.Sugerencia buscarCartera(
            LegacyCartera.Buscar solicitud) {
        if (solicitud == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Consulta inválida");
        var destino = acceso.exigirCartera(solicitud.sucursalId()); // Autorizar antes de examinar el código.
        if (solicitud.codOpera() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código requerido");
        String codigo = LegacyValidator.operationKey(solicitud.codOpera());
        if (codigo.isBlank() || codigo.length()>150 || codigo.codePoints().anyMatch(Character::isISOControl))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código inválido");
        try {
            return acceso.coordinarSesion(() -> transaccionFinanciera.execute(status -> {
                var fila = repositorio.buscarCartera(destino.sucursal(), codigo);
                acceso.exigirCarteraParaConfirmar(destino);
                if (fila == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Asistencia no disponible");
                var asignacion = CalculoFinanciero.asignarCartera(fila.capVencid(),fila.gaEnmora(),fila.gaVencido(),fila.intMorato());
                var id = vistas.referenciar(destino.actor(), acceso.sesionId(), acceso.revisionContexto(), fila,asignacion.version());
                var p = vistas.procedencia(destino.actor(),id,acceso.sesionId(),acceso.revisionContexto());
                return new LegacyCartera.Sugerencia(id,p.expiresAt(),fila.codigo(),fila.nombre(),
                        fila.capVencid().toPlainString(),fila.gaEnmora().toPlainString(),
                        fila.gaVencido().toPlainString(),fila.intMorato().toPlainString(),LegacyCartera.ImportesSugeridos.de(asignacion));
            }));
        } catch (DataAccessException | TransactionException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Consulta de cartera no disponible");
        }
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public LegacyCartera.Origen protegerProcedencia(String referencia, int sucursalCaso) {
        var destino = acceso.exigirCartera(sucursalCaso);
        UUID token;
        try {
            token=UUID.fromString(referencia);
            if (!token.toString().equalsIgnoreCase(referencia)) throw LegacyPreviewStore.nuevaConsulta();
        } catch (IllegalArgumentException ex) { throw LegacyPreviewStore.nuevaConsulta(); }
        var procedencia = vistas.procedencia(destino.actor(),token,acceso.sesionId(),acceso.revisionContexto());
        if (procedencia.sucursal()!=destino.sucursal()) throw LegacyPreviewStore.nuevaConsulta();
        try {
            var proteccion = repositorio.protegerCartera();
            var fila = proteccion.bloquear(destino.sucursal(),procedencia.lote(),procedencia.codigo());
            exigirMismaProcedencia(procedencia,fila);
            acceso.exigirCarteraParaConfirmar(destino);
            proteccion.antesDeConfirmar(() -> acceso.coordinarSesion(() -> {
                acceso.exigirCarteraParaConfirmar(destino);
                vistas.procedencia(destino.actor(),token,acceso.sesionId(),acceso.revisionContexto());
                exigirMismaProcedencia(procedencia,proteccion.bloquear(destino.sucursal(),procedencia.lote(),procedencia.codigo()));
                return null;
            }));
            return new LegacyCartera.Origen(fila.sucursalId(),fila.version(),fila.loteId(),
                    fila.analisisId(),fila.fila(),fila.codigo(),fila.nombre(),
                    CalculoFinanciero.asignarCartera(fila.capVencid(),fila.gaEnmora(),fila.gaVencido(),fila.intMorato()));
        } catch (DataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo revalidar la procedencia");
        }
    }

    private static void exigirMismaProcedencia(LegacyPreviewStore.Procedencia origen,
                                               LegacyPreparacionRepository.FilaCartera actual) {
        if (!CalculoFinanciero.VERSION_ASIGNACION_CARTERA.equals(origen.versionAsignacion())
                || actual == null || origen.version()!=actual.version() || !origen.lote().equals(actual.loteId())
                || origen.analisis()!=actual.analisisId() || origen.fila()!=actual.fila())
            throw LegacyPreviewStore.nuevaConsulta();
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
