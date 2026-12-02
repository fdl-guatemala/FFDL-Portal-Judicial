package com.ffdl.webjudicial.legacy.service;

import java.util.function.Predicate;
import java.time.Instant;
import com.ffdl.webjudicial.auth.service.VistaPreviaService.ContextoCambiado;
import com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository.FilaCartera;
import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.web.server.ResponseStatusException;

public final class LegacyPreviewStore {
    private static final Duration TTL = Duration.ofMinutes(30);
    private final Clock clock;
    private final int maxLots;
    private final long budget;
    private final Map<UUID, Lot> lots = new HashMap<>();
    private long retained;
    private static final long REFERENCE_WEIGHT = 1024;
    private final Map<UUID, Procedencia> referencias = new HashMap<>();
    record Procedencia(int owner, String sesion, String contexto, Instant expiresAt,
                       int sucursal, long version, UUID lote, long analisis, int fila, String codigo,
                       String versionAsignacion) {
        @Override public String toString() { return "Procedencia[reservada]"; }
    }

    synchronized UUID referenciar(int owner, String sesion, String contexto,
                                 FilaCartera fila, String versionAsignacion) {
        expire();
        if (referencias.size() >= maxLots * 128L || budget - retained < REFERENCE_WEIGHT)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Capacidad temporal agotada");
        var hasta = clock.instant().plus(TTL);
        if (fila.retenerHasta().toInstant().isBefore(hasta)) hasta = fila.retenerHasta().toInstant();
        var id = UUID.randomUUID();
        referencias.put(id, new Procedencia(owner, sesion, contexto, hasta, fila.sucursalId(), fila.version(),
                fila.loteId(), fila.analisisId(), fila.fila(), fila.codigo(),versionAsignacion));
        retained += REFERENCE_WEIGHT;
        return id;
    }

    synchronized Procedencia procedencia(int owner, UUID id, String sesion, String contexto) {
        expire();
        var p = referencias.get(id);
        if (p == null || p.owner() != owner || !p.sesion().equals(sesion) || !p.contexto().equals(contexto))
            throw nuevaConsulta();
        return p;
    }

    static ResponseStatusException nuevaConsulta() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "La procedencia ya no es válida; realice una nueva consulta de cartera");
    }

    private void retirarReferencias(Predicate<Procedencia> retirar) {
        var it = referencias.values().iterator();
        while (it.hasNext()) if (retirar.test(it.next())) { it.remove(); retained -= REFERENCE_WEIGHT; }
    }

    @EventListener
    public synchronized void alCambiarContexto(ContextoCambiado evento) {
        retirarReferencias(p -> p.sesion().equals(evento.sessionId()));
    }

    public LegacyPreviewStore(Clock clock, int maxLots, long budget) {
        this.clock = clock;
        if (maxLots < 1 || budget < 1) throw new IllegalArgumentException("Capacidad legacy inválida");
        this.maxLots = maxLots;
        this.budget = budget;
    }

    record Lot(int owner, Summary summary, List<Operation> operations, long weight,
               LegacyCaptura.Archivo archivo, String sesion) {
        Lot {
            operations = List.copyOf(operations);
        }
    }

    synchronized long availableBudget() {
        expire();
        if (lots.size() >= maxLots || retained >= budget)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Capacidad temporal agotada");
        return budget - retained;
    }

    synchronized Summary publish(int owner, UUID id, LegacyWorkbookAnalysis analysis,
                                 List<Operation> operations, long weight, LegacyCaptura.Archivo archivo, String sesion) {
        if (weight > availableBudget())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Capacidad temporal agotada");
        var report = analysis.report();
        var fileIssues = report.issues().stream().filter(issue -> issue.row() == 0).toList();
        var summary = new Summary(id, clock.instant().plus(TTL), report.fileValid(), report.totalRows(),
                report.eligible(), report.excluded(), report.invalid(), report.warnings(), fileIssues,
                archivo == null ? "EXCEL" : archivo.fuente(), archivo == null ? null : archivo.sucursalId());
        lots.put(id, new Lot(owner, summary, operations, weight, archivo, sesion));
        retained += weight;
        return summary;
    }

    synchronized Lot get(int owner, UUID id) {
        expire();
        var lot = lots.get(id);
        if (lot == null || lot.owner() != owner)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vista previa no disponible");
        return lot;
    }

    synchronized Lot getParaGuardar(int owner, UUID id, String sesion) {
        var lote = get(owner, id);
        if (!sesion.equals(lote.sesion()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vista previa no disponible");
        return lote;
    }

    @EventListener
    public synchronized void alCerrarSesion(HttpSessionDestroyedEvent evento) {
        retirar(lote -> evento.getId().equals(lote.sesion()));
        retirarReferencias(p -> evento.getId().equals(p.sesion()));
    }

    @Scheduled(fixedDelay = 60_000)
    public synchronized void expire() {
        var now = clock.instant();
        retirar(lote -> !now.isBefore(lote.summary().expiresAt()));
        retirarReferencias(p -> !now.isBefore(p.expiresAt()));
    }

    private void retirar(Predicate<Lot> retirar) {
        var iterator = lots.values().iterator();
        while (iterator.hasNext()) {
            var lot = iterator.next();
            if (retirar.test(lot)) {
                retained -= lot.weight();
                iterator.remove();
            }
        }
    }
}
