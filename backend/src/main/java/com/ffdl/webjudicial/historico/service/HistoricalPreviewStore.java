package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Action;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Case;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Notice;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Position;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Summary;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public final class HistoricalPreviewStore {
    private static final int MAX_ANALYSES = 6;
    private static final int MAX_PER_SESSION = 2;
    private final Clock clock;
    private final Map<UUID, Entry> entries = new HashMap<>();

    public HistoricalPreviewStore(Clock clock) { this.clock = clock; }

    public record Capture(Summary summary, List<Case> cases, List<Action> actions, List<Notice> issues,
                          String sourceDigest, Map<String, Position> cellOrigins, Map<Integer, HistoricalMigrationSource> migration,
                          Map<Integer, HistoricalActionSource> actionSources) {
        public Capture {
            cases = List.copyOf(cases);
            actions = List.copyOf(actions);
            issues = List.copyOf(issues);
            cellOrigins = Map.copyOf(cellOrigins);
            migration = Map.copyOf(migration);
            actionSources = Map.copyOf(actionSources);
        }
        @Override public String toString() { return "HistoricalCapture[redacted]"; }
    }
    public record Scope(int owner, String role, Set<Integer> branches, String revision) {
        public boolean global() { return "Admin".equals(role); }
    }
    public record Stored(Capture capture, Map<Integer, String> branchCodes, HistoricalDecisionContinuity.Stamp continuity) {}
    private record Entry(Scope scope, String session, Stored stored) {}

    public synchronized void put(Scope scope, HttpSession session, Capture capture, Map<Integer, String> branchCodes,
                                 HistoricalDecisionContinuity.Stamp continuity) {
        expire();
        String id = session.getId();
        // Falla si el contenedor invalidó la sesión mientras se analizaba el archivo.
        try { session.getCreationTime(); }
        catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID");
        }
        if (entries.size() >= MAX_ANALYSES ||
                entries.values().stream().filter(e -> e.session().equals(id)).count() >= MAX_PER_SESSION)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "ANALYSIS_CAPACITY");
        entries.put(capture.summary().id(), new Entry(scope, id, new Stored(capture, Map.copyOf(branchCodes), continuity)));
    }

    public synchronized Stored get(Scope scope, HttpSession session, UUID id) {
        expire();
        Entry entry = entries.get(id);
        if (entry == null || !entry.scope().equals(scope) || !entry.session().equals(session.getId()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "ANALYSIS_NOT_AVAILABLE");
        return entry.stored();
    }

    public synchronized void discard(Scope scope, HttpSession session, UUID id) {
        var entry = entries.get(id);
        if (entry != null && entry.scope().equals(scope) && entry.session().equals(session.getId())) entries.remove(id);
    }

    public synchronized void retainScope(HttpSession session, Scope scope) {
        entries.values().removeIf(entry -> entry.session().equals(session.getId()) && !entry.scope().equals(scope));
    }

    @EventListener
    public synchronized void logout(HttpSessionDestroyedEvent event) {
        discardSession(event.getId());
    }

    @EventListener
    public synchronized void contextChanged(VistaPreviaService.ContextoCambiado event) {
        discardSession(event.sessionId());
    }

    public synchronized void discardSession(String id) {
        entries.values().removeIf(entry -> entry.session().equals(id));
    }

    @Scheduled(fixedDelay = 60_000)
    public synchronized void expire() {
        var now = clock.instant();
        entries.values().removeIf(entry -> !now.isBefore(entry.stored().capture().summary().expiresAt()));
    }
}
