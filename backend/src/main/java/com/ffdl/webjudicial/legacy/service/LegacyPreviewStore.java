package com.ffdl.webjudicial.legacy.service;

import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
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
                report.eligible(), report.excluded(), report.invalid(), report.warnings(), fileIssues);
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
    }

    @Scheduled(fixedDelay = 60_000)
    public synchronized void expire() {
        var now = clock.instant();
        retirar(lote -> !now.isBefore(lote.summary().expiresAt()));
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
