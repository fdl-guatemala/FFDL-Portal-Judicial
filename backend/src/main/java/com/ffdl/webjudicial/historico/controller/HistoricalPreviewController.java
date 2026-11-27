package com.ffdl.webjudicial.historico.controller;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalReport;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewAnalyzer;
import com.ffdl.webjudicial.historico.service.HistoricalBranchScope;
import com.ffdl.webjudicial.historico.service.HistoricalCatalogGroups;
import com.ffdl.webjudicial.historico.service.HistoricalDecisionContinuity;
import com.ffdl.webjudicial.historico.service.HistoricalDecisionRegistry;
import com.ffdl.webjudicial.historico.service.HistoricalMigrationEngine;
import com.ffdl.webjudicial.historico.service.HistoricalPendingActions;
import com.ffdl.webjudicial.historico.service.HistoricalPendingResolution;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewCatalogs;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewStore;
import com.ffdl.webjudicial.historico.service.HistoricalWorkbookReader;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.apache.tomcat.util.http.fileupload.FileUpload;
import org.apache.tomcat.util.http.fileupload.impl.SizeException;
import org.apache.tomcat.util.http.fileupload.servlet.ServletRequestContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(HistoricalPreviewController.PATH)
public class HistoricalPreviewController {
    public static final String PATH = "/api/importaciones/excel-abogado/analisis";
    private final HistoricalPreviewAnalyzer analyzer;
    private final HistoricalPreviewStore store;
    private final SesionService sessions;
    private final VistaPreviaService contexts;
    private final ObjectProvider<HistoricalPreviewCatalogs> catalogs;
    private final ObjectProvider<HistoricalBranchScope> scopes;
    private final ObjectProvider<HistoricalDecisionContinuity> continuity;
    private final ObjectProvider<HistoricalDecisionRegistry> decisions;
    private final ObjectProvider<HistoricalMigrationEngine> migration;
    private final ObjectProvider<HistoricalPendingActions> pendingActions;
    private final ObjectProvider<HistoricalPendingResolution> pendingResolution;
    private final Semaphore analysisSlots = new Semaphore(2);

    public HistoricalPreviewController(HistoricalPreviewAnalyzer analyzer, HistoricalPreviewStore store,
                                       SesionService sessions, VistaPreviaService contexts,
                                       ObjectProvider<HistoricalPreviewCatalogs> catalogs,
                                       ObjectProvider<HistoricalBranchScope> scopes,
                                       ObjectProvider<HistoricalDecisionContinuity> continuity,
                                       ObjectProvider<HistoricalDecisionRegistry> decisions,
                                       ObjectProvider<HistoricalMigrationEngine> migration,
                                       ObjectProvider<HistoricalPendingActions> pendingActions,
                                       ObjectProvider<HistoricalPendingResolution> pendingResolution) {
        this.analyzer = analyzer;
        this.store = store;
        this.sessions = sessions;
        this.contexts = contexts;
        this.catalogs = catalogs;
        this.scopes = scopes;
        this.continuity = continuity;
        this.decisions = decisions;
        this.migration = migration;
        this.pendingActions = pendingActions;
        this.pendingResolution = pendingResolution;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Summary> create(HttpServletRequest request) {
        Access access = access(request);
        if (!analysisSlots.tryAcquire()) throw error(HttpStatus.TOO_MANY_REQUESTS, "ANALYSIS_BUSY");
        try {
            Upload file = upload(request);
            var branches = resolveBranches(file.bytes());
            HistoricalPreviewStore.Capture capture;
            var evidence = continuity.getIfAvailable();
            var before = evidence == null ? null : evidence.stamp();
            var snapshot = catalogSnapshot();
            var after = evidence == null ? null : evidence.stamp();
            try {
                var engine = migration.getIfAvailable();
                capture = analyzer.analyze(file.bytes(), file.name(), snapshot, branches,
                        access.scope().global() ? null : access.scope().branches(),
                        access.scope().global() && engine != null && engine.available());
            } catch (ResponseStatusException ex) {
                if (access.scope().global() || ex.getStatusCode() != HttpStatus.UNPROCESSABLE_CONTENT) throw ex;
                throw error(HttpStatus.UNPROCESSABLE_CONTENT, "WORKBOOK_SCOPE_UNAVAILABLE");
            }
            revalidate(access);
            store.put(access.scope(), access.session(), capture,
                    access.scope().global() ? branches.codes() : branches.codesFor(access.scope().branches()),
                    before != null && before.equals(after) ? before : null);
            return ResponseEntity.created(URI.create(PATH + "/" + capture.summary().id()))
                    .cacheControl(CacheControl.noStore()).body(capture.summary());
        } finally {
            analysisSlots.release();
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<Summary> summary(HttpServletRequest request, @PathVariable UUID id) {
        return response(capture(request, id).summary());
    }

    @GetMapping("/{id}/expedientes")
    public ResponseEntity<Page<Case>> cases(HttpServletRequest request, @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "false") boolean reviewOnly) {
        var cases = capture(request, id).cases();
        return response(page(reviewOnly ? cases.stream().filter(item -> item.status() == CaseStatus.REVIEW_REQUIRED
                || item.status() == CaseStatus.UNINTERPRETABLE).toList() : cases, page, size));
    }

    @GetMapping("/{id}/incidencias")
    public ResponseEntity<Page<Notice>> issues(HttpServletRequest request, @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) Integer caseNumber,
            @RequestParam(required = false) HistoricalReport.Severity severity) {
        return response(page(capture(request, id).issues().stream()
                .filter(item -> caseNumber == null || caseNumber.equals(item.caseNumber()))
                .filter(item -> severity == null || severity == item.severity()).toList(), page, size));
    }

    @GetMapping("/{id}/actuaciones")
    public ResponseEntity<Page<Action>> actions(HttpServletRequest request, @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) Integer caseNumber,
            @RequestParam(required = false) HistoricalActionReport.State status) {
        return response(page(capture(request, id).actions().stream()
                .filter(item -> caseNumber == null || caseNumber.equals(item.caseNumber()))
                .filter(item -> status == null || status == item.status()).toList(), page, size));
    }

    @GetMapping("/{id}/referencias-catalogo")
    public ResponseEntity<Page<CatalogReference>> references(HttpServletRequest request, @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) Integer caseNumber, @RequestParam(required = false) ComparisonStatus comparison) {
        var references = capture(request, id).cases().stream()
                .filter(item -> caseNumber == null || caseNumber == item.number())
                .flatMap(item -> item.catalogs().stream().map(ref -> new CatalogReference(item.number(), ref)))
                .filter(item -> comparison == null || comparison == item.reference().comparison().status()).toList();
        return response(page(references, page, size));
    }

    @GetMapping("/{id}/correspondencias-agrupadas")
    public ResponseEntity<Page<CatalogGroup>> groups(HttpServletRequest request, @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        var groups = HistoricalCatalogGroups.from(capture(request, id));
        var result = page(groups.stream().map(CatalogGroupDetail::group).toList(), page, size);
        capture(request, id, true);
        return response(result);
    }

    @GetMapping("/{id}/correspondencias-agrupadas/{number}")
    public ResponseEntity<CatalogGroupDetail> group(HttpServletRequest request, @PathVariable UUID id,
            @PathVariable int number) {
        var groups = HistoricalCatalogGroups.from(capture(request, id));
        var detail = number < 1 || number > groups.size() ? null : groups.get(number - 1);
        if (detail != null && detail.selectableDestinationId() != null)
            detail = HistoricalCatalogGroups.recheck(detail, catalogSnapshot());
        capture(request, id, true);
        if (detail == null) throw error(HttpStatus.NOT_FOUND, "GROUP_NOT_AVAILABLE");
        return response(new CatalogGroupDetail(detail.group(), detail.cells(), detail.candidates(),
                detail.selectableDestinationId(), registryAvailable()));
    }

    @GetMapping("/{id}/correspondencias-agrupadas/{number}/decisiones")
    public ResponseEntity<List<HistoricalDecisionRegistry.History>> history(HttpServletRequest request, @PathVariable UUID id,
            @PathVariable int number, @RequestParam(defaultValue = "0") int page) {
        var registry = registry();
        capture(request, id, true);
        var access = access(request);
        var result = registry.history(store.get(access.scope(), access.session(), id), number, page);
        capture(request, id, true);
        return response(result);
    }

    @PostMapping("/{id}/correspondencias-agrupadas/{number}/decisiones")
    public ResponseEntity<HistoricalDecisionRegistry.Receipt> record(HttpServletRequest request, @PathVariable UUID id,
            @PathVariable int number, @RequestBody HistoricalDecisionRegistry.Command command) {
        var registry = registry();
        capture(request, id, true);
        var access = access(request);
        try {
            var result = registry.record(store.get(access.scope(), access.session(), id), number, access.scope().owner(),
                    command, () -> capture(request, id, true));
            return response(result);
        } catch (org.springframework.dao.ConcurrencyFailureException | org.springframework.dao.DuplicateKeyException ex) {
            throw error(HttpStatus.CONFLICT, "DECISION_CONFLICT");
        } catch (DataAccessException | TransactionException ex) {
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "DECISION_WRITE_FAILED");
        }
    }

    private boolean registryAvailable() {
        var source = continuity.getIfAvailable();
        return source != null && source.laboratory();
    }

    private HistoricalDecisionRegistry registry() {
        if (!registryAvailable()) throw error(HttpStatus.NOT_FOUND, "DECISION_REGISTRY_DISABLED");
        return decisions.getObject();
    }

    @GetMapping("/{id}/migracion-laboratorio")
    public ResponseEntity<HistoricalMigrationEngine.Plan> migrationPlan(HttpServletRequest request, @PathVariable UUID id) {
        var engine = migrationEngine();
        var access = migrationAccess(request, id);
        var result = engine.preview(store.get(access.scope(), access.session(), id));
        capture(request, id, true);
        return response(result);
    }

    @PostMapping("/{id}/migracion-laboratorio")
    public ResponseEntity<HistoricalMigrationEngine.Receipt> executeMigration(HttpServletRequest request, @PathVariable UUID id,
            @RequestBody HistoricalMigrationEngine.Command command) {
        var engine = migrationEngine();
        var access = migrationAccess(request, id);
        var stored = store.get(access.scope(), access.session(), id);
        try {
            return response(engine.execute(stored, access.scope().owner(), command, () -> capture(request, id, true)));
        } catch (HistoricalMigrationEngine.ExecutionFailure ex) {
            try { engine.failed(stored, access.scope().owner(), command); }
            catch (DataAccessException | TransactionException ignored) {
                // The HTTP failure remains authoritative if the database cannot keep the failure receipt.
            }
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "MIGRATION_ROLLED_BACK");
        } catch (DataAccessException | TransactionException ex) {
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "MIGRATION_RESULT_UNCONFIRMED");
        }
    }

    @GetMapping("/migracion-laboratorio/recibos/{requestId}")
    public ResponseEntity<HistoricalMigrationEngine.Receipt> migrationReceipt(HttpServletRequest request,
                                                                               @PathVariable UUID requestId) {
        var engine = migrationEngine();
        var access = access(request);
        if (!access.scope().global()) throw error(HttpStatus.FORBIDDEN, "MIGRATION_ADMIN_REQUIRED");
        revalidate(access);
        var result = engine.findReceipt(access.scope().owner(), requestId);
        revalidate(access);
        return response(result);
    }

    @GetMapping("/migracion-laboratorio/actuaciones-pendientes")
    public ResponseEntity<List<HistoricalPendingActions.Summary>> pendingActions(HttpServletRequest request,
            @RequestParam(defaultValue = "0") int page) {
        migrationEngine();
        var access = access(request);
        revalidate(access);
        var result = pendingActions.getObject().list(access.scope(), page);
        revalidate(access);
        return response(result);
    }

    @GetMapping("/migracion-laboratorio/actuaciones-pendientes/{reference}")
    public ResponseEntity<HistoricalPendingActions.Detail> pendingAction(HttpServletRequest request,
                                                                         @PathVariable UUID reference) {
        migrationEngine();
        var access = access(request);
        revalidate(access);
        var result = pendingActions.getObject().detail(access.scope(), reference);
        revalidate(access);
        return response(result);
    }

    @GetMapping("/migracion-laboratorio/actuaciones-pendientes/revision")
    public ResponseEntity<Map<String, Boolean>> pendingReviewCapability(HttpServletRequest request) {
        var access = access(request);
        revalidate(access);
        var service = pendingResolution.getIfAvailable();
        return response(Map.of("enabled", service != null && service.available()));
    }

    @GetMapping("/migracion-laboratorio/actuaciones-pendientes/{reference}/revision")
    public ResponseEntity<HistoricalPendingResolution.Review> pendingReview(HttpServletRequest request,
            @PathVariable UUID reference, @RequestParam(defaultValue = "0") int page) {
        var service = pendingResolution();
        var access = access(request);
        revalidate(access);
        var review = service.review(access.scope(), reference, page);
        revalidate(access);
        return response(review);
    }

    @PostMapping("/migracion-laboratorio/actuaciones-pendientes/{reference}/revision")
    public ResponseEntity<HistoricalPendingResolution.Event> pendingDecision(HttpServletRequest request,
            @PathVariable UUID reference, @RequestBody HistoricalPendingResolution.Command command) {
        var service = pendingResolution();
        var access = access(request);
        revalidate(access);
        try {
            return response(service.decide(access.scope(), reference, command, () -> revalidate(access)));
        } catch (DataAccessException | TransactionException ex) {
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "PENDING_RESULT_UNCONFIRMED");
        }
    }

    private HistoricalPendingResolution pendingResolution() {
        migrationEngine();
        var service = pendingResolution.getIfAvailable();
        if (service == null || !service.available()) throw error(HttpStatus.NOT_FOUND, "PENDING_RESOLUTION_DISABLED");
        return service;
    }

    private HistoricalMigrationEngine migrationEngine() {
        var engine = migration.getIfAvailable();
        if (engine == null || !engine.available()) throw error(HttpStatus.NOT_FOUND, "MIGRATION_DISABLED");
        return engine;
    }

    private Access migrationAccess(HttpServletRequest request, UUID id) {
        var access = access(request);
        if (!access.scope().global()) throw error(HttpStatus.FORBIDDEN, "MIGRATION_ADMIN_REQUIRED");
        capture(request, id, true);
        return access;
    }

    private HistoricalPreviewCatalogs.Snapshot catalogSnapshot() {
        var source = catalogs.getIfAvailable();
        if (source != null) {
            try { return source.snapshot(); }
            catch (DataAccessException | TransactionException ex) {
                // A failed snapshot cannot support a comparison or establish absence.
            }
        }
        return HistoricalPreviewCatalogs.Snapshot.unavailable();
    }

    private HistoricalPreviewStore.Capture capture(HttpServletRequest request, UUID id) {
        return capture(request, id, false);
    }

    private HistoricalPreviewStore.Capture capture(HttpServletRequest request, UUID id, boolean revalidateGlobal) {
        Access access = access(request);
        var stored = store.get(access.scope(), access.session(), id);
        if ((revalidateGlobal || !access.scope().global()) && !stored.branchCodes().isEmpty()) {
            try {
                if (scopes.getObject().stillCurrent(stored.branchCodes())) {
                    revalidate(access);
                    return stored.capture();
                }
            } catch (DataAccessException | TransactionException ex) {
                // Without a current catalog the restricted capture cannot be served.
            }
            store.discard(access.scope(), access.session(), id);
            throw error(HttpStatus.NOT_FOUND, "ANALYSIS_NOT_AVAILABLE");
        }
        if (revalidateGlobal || !access.scope().global()) revalidate(access);
        return stored.capture();
    }

    private Access access(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(request.getAttribute(SesionFilter.SESION) instanceof SesionResponse identity))
            throw error(HttpStatus.UNAUTHORIZED, "SESSION_INVALID");
        var scope = scope(identity.usuario(), identity.vistaPrevia(), session);
        store.retainScope(session, scope);
        return new Access(scope, session);
    }

    private HistoricalPreviewStore.Scope scope(UsuarioAutenticadoDto user, VistaPreviaDto context, HttpSession session) {
        return HistoricalBranchScope.access(user, context, scopes.getIfAvailable()).orElseThrow(() -> {
            store.discardSession(session.getId());
            return error(HttpStatus.FORBIDDEN, "HISTORICAL_ACCESS_REQUIRED");
        });
    }

    private void revalidate(Access access) {
        SesionResponse current;
        try { current = sessions.validar(access.session()); }
        catch (AuthenticationException ex) {
            store.discardSession(access.session().getId());
            sessions.invalidar(access.session());
            throw ex;
        }
        var scope = scope(current.usuario(), contexts.estado(access.session()), access.session());
        store.retainScope(access.session(), scope);
        if (!access.scope().equals(scope)) throw error(HttpStatus.FORBIDDEN, "ANALYSIS_CONTEXT_CHANGED");
    }

    private HistoricalBranchScope.Resolution resolveBranches(byte[] bytes) {
        var source = scopes.getIfAvailable();
        if (source != null) {
            try { return source.resolve(bytes); }
            catch (DataAccessException | TransactionException ex) {
                return HistoricalBranchScope.Resolution.unavailable();
            }
        }
        return HistoricalBranchScope.Resolution.unavailable();
    }

    private Upload upload(HttpServletRequest request) {
        var parser = new FileUpload();
        parser.setHeaderEncoding(StandardCharsets.UTF_8.name());
        parser.setSizeMax(HistoricalWorkbookReader.MAX_BYTES + 8_192L);
        parser.setFileSizeMax(HistoricalWorkbookReader.MAX_BYTES);
        parser.setPartHeaderSizeMax(2_048);
        try {
            var parts = parser.getItemIterator(new ServletRequestContext(request));
            if (!parts.hasNext()) throw error(HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
            var part = parts.next();
            if (part.isFormField() || !"file".equals(part.getFieldName()))
                throw error(HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
            String name = part.getName();
            if (name == null || name.length() > 255 || name.contains("/") || name.contains("\\")
                    || name.chars().anyMatch(Character::isISOControl))
                throw error(HttpStatus.BAD_REQUEST, "FILE_NAME_INVALID");
            String lower = name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".xlsx") && !lower.endsWith(".xlsm"))
                throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "WORKBOOK_TYPE_UNSUPPORTED");
            byte[] bytes;
            try (var input = part.openStream()) {
                bytes = input.readNBytes(HistoricalWorkbookReader.MAX_BYTES + 1);
            }
            if (bytes.length > HistoricalWorkbookReader.MAX_BYTES)
                throw error(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE");
            if (parts.hasNext()) throw error(HttpStatus.BAD_REQUEST, "SINGLE_FILE_REQUIRED");
            if (bytes.length == 0) throw error(HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
            return new Upload(name, bytes);
        } catch (IOException ex) {
            if (ex instanceof SizeException || ex.getCause() instanceof SizeException)
                throw error(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE");
            throw error(HttpStatus.BAD_REQUEST, "MULTIPART_INVALID");
        } catch (org.apache.tomcat.util.http.fileupload.InvalidFileNameException ex) {
            throw error(HttpStatus.BAD_REQUEST, "FILE_NAME_INVALID");
        }
    }

    private static <T> Page<T> page(List<T> items, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw error(HttpStatus.BAD_REQUEST, "PAGE_INVALID");
        int start = (int) Math.min((long) page * size, items.size());
        return new Page<>(items.subList(start, Math.min(start + size, items.size())), page, size, items.size());
    }

    private static <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }

    private static ResponseStatusException error(HttpStatus status, String code) {
        return new ResponseStatusException(status, code);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> controlled(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).cacheControl(CacheControl.noStore())
                .body(Map.of("code", ex.getReason() == null ? "ANALYSIS_ERROR" : ex.getReason()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> invalidInput() {
        return controlled(error(HttpStatus.BAD_REQUEST, "REQUEST_INVALID"));
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Map<String, String>> invalidSession() {
        return controlled(error(HttpStatus.UNAUTHORIZED, "SESSION_INVALID"));
    }

    private record Access(HistoricalPreviewStore.Scope scope, HttpSession session) {}
    private record Upload(String name, byte[] bytes) {
        @Override public String toString() { return "HistoricalUpload[redacted]"; }
    }
}
