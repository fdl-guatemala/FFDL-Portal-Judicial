package com.ffdl.webjudicial.legacy.service;

import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Estado.*;
import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.EstadoSuspension.*;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionPermisos.Facultad.*;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Disposicion;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Evento;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Lote;
import com.ffdl.webjudicial.legacy.service.LegacyDisposicionPermisos.Facultad;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Transactional(isolation = Isolation.READ_COMMITTED)
public class LegacyDisposicionService {
    public enum Resultado { CONFORME, OBSERVADA }
    public enum Motivo { ORDEN_DE_CONSERVACION, REVISION_DE_EXCEPCION }
    public enum Decision { APROBAR, DENEGAR }

    public record Situacion(boolean enVentana, boolean vencidaSinRevision, Disposicion tramite,
                            boolean suspensionActiva) {}

    private record Contexto(Lote lote, int actor, OffsetDateTime ahora, Disposicion tramite) {
        boolean enVentana() { return !ahora.isBefore(lote.creadoEn().plus(Duration.ofDays(75))); }
        boolean vencido() { return "EXPIRADO".equals(lote.estado()) || !ahora.isBefore(lote.retenerHasta()); }
    }

    private final LegacyPreparacionAcceso acceso;
    private final LegacyDisposicionPermisos permisos;
    private final LegacyDisposicionRepository repositorio;

    public LegacyDisposicionService(LegacyPreparacionAcceso acceso, LegacyDisposicionPermisos permisos,
                                    LegacyDisposicionRepository repositorio) {
        this.acceso = acceso;
        this.permisos = permisos;
        this.repositorio = repositorio;
    }

    public Situacion identificar(UUID lote) {
        return operar(lote, REVISOR, contexto -> {
            var tramite = contexto.tramite();
            return new Situacion(contexto.enVentana(),
                    contexto.vencido() && (tramite == null || tramite.estado() != PROGRAMADA),
                    tramite, tramite != null && repositorio.suspensionActiva(tramite.id()));
        });
    }

    public Disposicion abrir(UUID lote) {
        return operar(lote, REVISOR, contexto -> {
            if (!contexto.enVentana()) throw conflicto("La revisión de disposición comienza el día 75");
            var tramite = contexto.tramite();
            if (tramite == null) {
                UUID id = UUID.randomUUID();
                repositorio.abrir(id, lote, UUID.randomUUID(), contexto.ahora());
                repositorio.registrar(UUID.randomUUID(), new Evento(id, null, contexto.actor(), "ABRIR", null, null),
                        contexto.ahora());
                tramite = new Disposicion(id, PENDIENTE_REVISION, null);
            }
            registrarVencimiento(contexto, tramite);
            return repositorio.buscar(lote);
        });
    }

    public void revisar(UUID lote, UUID comando, Resultado resultado) {
        operar(lote, REVISOR, contexto -> {
            var tramite = exigirTramite(contexto);
            var accion = "REVISION_" + Objects.requireNonNull(resultado).name();
            ejecutar(comando, contexto, new Evento(tramite.id(), null, contexto.actor(), accion, null, null), () -> {
                if (tramite.estado() == PROGRAMADA) throw conflicto("La disposición ya fue programada");
                var estado = registrarVencimiento(contexto, tramite).estado();
                OffsetDateTime programada = null;
                if (resultado == Resultado.CONFORME) {
                    estado = PROGRAMADA;
                    var limite = contexto.lote().retenerHasta();
                    programada = contexto.ahora().isBefore(limite) ? limite : contexto.ahora();
                }
                repositorio.revisar(tramite.id(), contexto.actor(), contexto.ahora(), estado, resultado.name(), programada);
            });
            return null;
        });
    }

    public UUID solicitar(UUID lote, UUID comando, Motivo motivo, OffsetDateTime revisarEn) {
        return operar(lote, PROPIETARIO, contexto -> {
            var tramite = exigirTramite(contexto);
            OffsetDateTime fecha = revisarEn == null ? null
                    : revisarEn.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
            String codigo = Objects.requireNonNull(motivo).name();
            ejecutar(comando, contexto, new Evento(tramite.id(), comando, contexto.actor(), "SOLICITAR_SUSPENSION",
                    codigo, fecha), () -> {
                if (fecha != null && fecha.isBefore(contexto.ahora()))
                    throw conflicto("La fecha de revisión de la suspensión ya pasó");
                repositorio.solicitar(comando, tramite.id(), contexto.actor(), codigo, contexto.ahora(), fecha);
            });
            return comando;
        });
    }

    public void decidir(UUID lote, UUID suspension, UUID comando, Decision decision) {
        operar(lote, APROBADOR, contexto -> {
            var tramite = exigirTramite(contexto);
            var estado = switch (Objects.requireNonNull(decision)) {
                case APROBAR -> APROBADA;
                case DENEGAR -> DENEGADA;
            };
            ejecutar(comando, contexto, new Evento(tramite.id(), suspension, contexto.actor(),
                    decision.name() + "_SUSPENSION", null, null), () -> {
                var solicitud = repositorio.suspension(tramite.id(), Objects.requireNonNull(suspension));
                if (solicitud == null || solicitud.estado() != SOLICITADA)
                    throw conflicto("La solicitud no admite una decisión");
                if (solicitud.solicitante() == contexto.actor()) throw AccesoExpedientes.denegado();
                repositorio.decidir(suspension, estado, contexto.actor(), contexto.ahora());
            });
            return null;
        });
    }

    public void levantar(UUID lote, UUID suspension, UUID comando) {
        operar(lote, APROBADOR, contexto -> {
            var tramite = exigirTramite(contexto);
            ejecutar(comando, contexto, new Evento(tramite.id(), suspension, contexto.actor(),
                    "LEVANTAR_SUSPENSION", null, null), () -> {
                var solicitud = repositorio.suspension(tramite.id(), Objects.requireNonNull(suspension));
                if (solicitud == null || solicitud.estado() != APROBADA)
                    throw conflicto("La suspensión no admite levantamiento");
                repositorio.levantar(suspension, contexto.actor(), contexto.ahora());
            });
            return null;
        });
    }

    private Disposicion registrarVencimiento(Contexto contexto, Disposicion tramite) {
        if (contexto.vencido() && tramite.estado() == PENDIENTE_REVISION) {
            repositorio.registrarVencimiento(tramite.id());
            repositorio.registrar(UUID.randomUUID(), new Evento(tramite.id(), null, contexto.actor(),
                    "VENCIDA_SIN_REVISION", null, null), contexto.ahora());
            return new Disposicion(tramite.id(), PENDIENTE_DISPOSICION, null);
        }
        return tramite;
    }

    private void ejecutar(UUID comando, Contexto contexto, Evento evento, Runnable cambio) {
        var previo = repositorio.evento(Objects.requireNonNull(comando));
        if (previo != null) {
            if (!previo.equals(evento)) throw conflicto("La clave del comando ya está en uso");
            return;
        }
        cambio.run();
        repositorio.registrar(comando, evento, contexto.ahora());
    }

    private <T> T operar(UUID lote, Facultad facultad, Function<Contexto, T> operacion) {
        Objects.requireNonNull(lote);
        int actor = acceso.exigirAdminReal();
        exigirPermiso(lote, facultad, actor);
        try {
            var registro = repositorio.bloquearLote(lote);
            revalidar(lote, facultad, actor);
            if (registro == null || (facultad == PROPIETARIO && registro.propietario() != actor))
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no disponible");
            if (registro.retenerHasta() == null || "PURGADO".equals(registro.estado()))
                throw conflicto("El lote no admite disposición");
            var contexto = new Contexto(registro, actor, repositorio.ahora(), repositorio.buscar(lote));
            T resultado = operacion.apply(contexto);
            revalidar(lote, facultad, actor);
            return resultado;
        } catch (DuplicateKeyException ex) {
            throw conflicto("El trámite o la clave del comando ya existe");
        } catch (DataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo completar la disposición");
        }
    }

    private void exigirPermiso(UUID lote, Facultad facultad, int actor) {
        if (!permisos.permite(actor, facultad, lote)) throw AccesoExpedientes.denegado();
    }

    private void revalidar(UUID lote, Facultad facultad, int actor) {
        if (acceso.exigirAdminReal() != actor) throw AccesoExpedientes.denegado();
        exigirPermiso(lote, facultad, actor);
    }

    private static Disposicion exigirTramite(Contexto contexto) {
        if (contexto.tramite() == null) throw conflicto("El lote no tiene un trámite abierto");
        return contexto.tramite();
    }

    private static ResponseStatusException conflicto(String motivo) {
        return new ResponseStatusException(HttpStatus.CONFLICT, motivo);
    }
}
