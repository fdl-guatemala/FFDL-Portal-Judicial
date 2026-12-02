package com.ffdl.webjudicial.historico.service;

import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import com.ffdl.webjudicial.historico.service.HistoricalBranchScope.MigrationScope;
import com.ffdl.webjudicial.historico.service.HistoricalDecisionContinuity.Stamp;
import com.ffdl.webjudicial.historico.service.HistoricalDecisionRegistry.ApprovedTarget;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewStore.Stored;
import java.sql.SQLException;
import java.util.*;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("historical-decisions-lab")
@ConditionalOnProperty(name = {"historico.decisions.enabled", "historico.migration.lab-enabled"}, havingValue = "true")
public class HistoricalMigrationEngine {
    static final String RULE = "H2B-lab-7F-" + HistoricalApprovedRules.VERSION;
    private static final List<String> REQUIRED_FLAGS = List.of("demanda_presentada", "con_lugar", "oficios_entregados_juzgado",
            "oficios_bancos_presentados", "oficio_salario_presentado", "desistido");
    private final JdbcTemplate sql;
    private final HistoricalDecisionRegistry registry;
    private final HistoricalDecisionContinuity continuity;
    private final AuditoriaService audit;
    private final AccesoExpedientes access;
    private final HistoricalPendingActions pending;
    private final HistoricalMigrationParties parties;
    private final ObjectProvider<HistoricalBranchScope> scopes;

    public HistoricalMigrationEngine(DataSource source, HistoricalDecisionRegistry registry,
                                     HistoricalDecisionContinuity continuity, AuditoriaService audit, AccesoExpedientes access,
                                     HistoricalPendingActions pending, ObjectProvider<HistoricalBranchScope> scopes) {
        this.sql = new JdbcTemplate(source);
        this.registry = registry;
        this.continuity = continuity;
        this.audit = audit;
        this.access = access;
        this.pending = pending;
        this.parties = new HistoricalMigrationParties(sql);
        this.scopes = scopes;
    }

    public record Unit(int number, Position source, String status, List<String> blockers, int parties,
                       List<Integer> actions, Map<String, Integer> destinations) {}
    public record Exclusion(int action, Integer caseNumber, String reason) {}
    public record Plan(String id, String sha256, String rule, List<Unit> units, List<Exclusion> exclusions,
                       int actionsToImport, int actionsToPreserve, int actionsAlreadyPending, int partiesToImport,
                       int groupsToLink, List<String> blockers) {
        @Override public String toString() { return "HistoricalMigrationPlan[redacted]"; }
    }
    public record Command(UUID requestId, String planId, String sha256, boolean confirmed) {}
    public record Receipt(int executionId, String status, List<Integer> cases, int actionsImported, int actionsPending) {}
    public static final class ExecutionFailure extends RuntimeException {
        public ExecutionFailure(DataAccessException cause) { super("H2B execution failed before commit", cause); }
    }
    private record ActionInput(Action action, String key, int author, String evidence) {}
    private record Input(Case item, HistoricalMigrationSource source, int correlativo, String expediente, String proceso,
                         String key, Map<String, ApprovedTarget> catalogs, List<ActionInput> actions,
                         List<HistoricalMigrationParties.Party> parties, HistoricalMigrationParties.Proof proof) {}
    private record Prepared(Plan plan, List<Input> ready, List<HistoricalPendingActions.Candidate> pending,
                            HistoricalPendingActions.Key key) {}
    private record Previous(int id, String plan, String archivo, String status, UUID generation) {}

    public boolean available() {
        return continuity.laboratory() && pending.installed() && Boolean.TRUE.equals(sql.queryForObject(
                "select to_regclass('historico7b.ejecucion') is not null", Boolean.class));
    }

    @Transactional(readOnly = true, timeout = 5)
    public Plan preview(Stored stored) {
        access.escrituraAdministrativa();
        return prepare(stored, scope(stored), continuity.stamp(), false, parties.installed()).plan();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 6)
    public Receipt execute(Stored stored, int actor, Command request, Runnable revalidate) {
        if (request == null || !request.confirmed() || request.requestId() == null ||
                request.planId() == null || !request.planId().matches("[a-f0-9]{64}") ||
                !stored.capture().sourceDigest().equals(request.sha256()))
            throw error(HttpStatus.BAD_REQUEST, "MIGRATION_CONFIRMATION_REQUIRED");
        try {
            return executeWithLocks(stored, actor, request, revalidate);
        } catch (ConcurrencyFailureException ex) {
            throw conflict("MIGRATION_CONFLICT");
        } catch (DataAccessException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sqlError && "55P03".equals(sqlError.getSQLState()))
                throw conflict("MIGRATION_CONFLICT");
            // The transaction interceptor commits only after this method returns.
            throw new ExecutionFailure(ex);
        }
    }

    private Receipt executeWithLocks(Stored stored, int actor, Command request, Runnable revalidate) {
        sql.execute("set local transaction_timeout='5s'");
        sql.execute("set local lock_timeout='250ms'");
        var kinds = stored.capture().cases().stream().flatMap(row -> row.catalogs().stream())
                .filter(ref -> hasValue(ref.source())).map(Catalog::catalog).distinct().sorted().toList();
        kinds.forEach(continuity::lock);
        if (kinds.isEmpty()) continuity.lock("estados"); // also locks the authorization tables
        var generation = sql.queryForObject("select historico7b.cercar(?)", UUID.class, actor);
        revalidate.run();
        if (!Objects.equals(access.escrituraAdministrativa().usuarioId(), actor)) throw AccesoExpedientes.denegado();
        var stamp = continuity.stamp();
        if (generation == null || stamp == null || !generation.equals(stamp.generation()))
            throw error(HttpStatus.FORBIDDEN, "MIGRATION_PERMIT_REQUIRED");
        var previous = lookup(actor, request.requestId());
        if (previous.isPresent()) {
            var item = previous.get();
            if (!item.plan().equals(request.planId()) || !item.archivo().equals(request.sha256())) throw conflict("REQUEST_ALREADY_USED");
            if (!item.generation().equals(generation)) throw conflict("MIGRATION_RECEIPT_CONTINUITY_UNVERIFIED");
            return receipt(item.id(), item.status());
        }
        var scope = scope(stored);
        if (scope == null) throw conflict("MIGRATION_SCOPE_REQUIRED");
        boolean partyEvidence = parties.installed();
        if (partyEvidence) sql.execute("select historico7b.cercar_integrantes()");
        var prepared = prepare(stored, scope, stamp, true, partyEvidence);
        if (!prepared.plan().blockers().isEmpty())
            throw conflict(prepared.plan().blockers().getFirst());
        if (!prepared.plan().id().equals(request.planId())) throw conflict("MIGRATION_PLAN_CHANGED");
        if (prepared.ready().isEmpty()) throw conflict("MIGRATION_NO_ELIGIBLE_CASES");
        int execution = sql.queryForObject("""
                insert into historico7b.ejecucion(archivo,plan,regla,solicitud,actor_id,generacion,estado,excluidos)
                values (?,?,?,?,?,?,'COMPLETED',to_jsonb(string_to_array(?, ','))) returning id
                """, Integer.class, request.sha256(), request.planId(), RULE, request.requestId(), actor, generation,
                exclusions(prepared.plan()));
        for (var unit : prepared.ready()) write(unit, execution);
        for (var action : prepared.pending()) pending.save(execution, request.sha256(), action, prepared.key());
        audit.crear(new AuditoriaDto(null, actor, "IMPORTAR_H2B", "historico7b.ejecucion", execution,
                null, Map.of("archivo", request.sha256(), "plan", request.planId(), "casos", prepared.ready().size(),
                "demandados", prepared.plan().partiesToImport(), "grupos", prepared.plan().groupsToLink(),
                "actuacionesImportadas", prepared.plan().actionsToImport(), "actuacionesPendientes", prepared.plan().actionsToPreserve(),
                "marcasJudiciales", prepared.ready().stream().map(unit -> Map.of("origen", unit.key(),
                        "hoja", unit.item().origin().sheet(), "fila", unit.item().origin().row(), "marcas", auditMarks(unit.source()),
                        "valoresAplicados", unit.source().flags())).toList(),
                "catalogos", prepared.ready().stream().map(unit -> Map.of("origen", unit.key(),
                        "referencias", auditCatalogs(unit))).toList()), null));
        revalidate.run();
        if (!prepared.pending().isEmpty()) {
            var currentKey = pending.key();
            if (currentKey == null || !currentKey.id().equals(prepared.key().id())) throw HistoricalPendingActions.unavailable();
        }
        if (!stamp.equals(continuity.stamp())) throw conflict("MIGRATION_CONTINUITY_CHANGED");
        return receipt(execution, "COMPLETED");
    }

    private static Map<String, Map<String, Object>> auditMarks(HistoricalMigrationSource source) {
        var marks = new TreeMap<String, Map<String, Object>>();
        source.marks().forEach((field, mark) -> {
            // Use JSON-compatible values so Hibernate's JSON snapshot matches on flush.
            var evidence = new LinkedHashMap<String, Object>();
            evidence.put("value", mark.value());
            evidence.put("cause", mark.cause());
            evidence.put("column", mark.column());
            evidence.put("originalType", mark.originalType());
            evidence.put("original", mark.original());
            marks.put(field, evidence);
        });
        return marks;
    }

    private static List<Map<String, Object>> auditCatalogs(Input unit) {
        return unit.item().catalogs().stream().filter(ref -> unit.catalogs().containsKey(ref.catalog())).map(ref -> {
            var target = unit.catalogs().get(ref.catalog());
            var source = ref.source();
            return Map.<String, Object>of("catalogo", ref.catalog(), "decisión", target.reference().toString(),
                    "destinoId", target.id(), "literal", source.original(), "hoja", source.origin().sheet(),
                    "fila", source.origin().row(), "columna", source.origin().column());
        }).toList();
    }

    private MigrationScope scope(Stored stored) {
        var resolver = scopes.getIfAvailable();
        return resolver == null ? null : resolver.migration(stored.capture().sourceDigest());
    }

    private Prepared prepare(Stored stored, MigrationScope scope, Stamp stamp, boolean locked, boolean partyEvidence) {
        var capture = stored.capture();
        var catalogSnapshots = new HashMap<String, HistoricalPreviewCatalogs.Snapshot>();
        var units = new ArrayList<Unit>();
        var ready = new ArrayList<Input>();
        var exclusions = new ArrayList<Exclusion>();
        var deferred = new ArrayList<HistoricalPendingActions.Candidate>();
        String file = capture.sourceDigest();
        var authorizedCases = scope == null ? Set.<String>of() : new HashSet<>(scope.cases());
        var authorizedActions = new HashSet<String>();
        if (scope != null) {
            authorizedActions.addAll(scope.queuedActions());
            authorizedActions.addAll(scope.importedActions());
        }
        var selectedCases = capture.cases().stream()
                .filter(c -> scope == null || authorizedCases.contains(origin(file, "case", c.origin()))).toList();
        var selectedNumbers = selectedCases.stream().map(Case::number).collect(Collectors.toSet());
        var selectedActions = capture.actions().stream().filter(a -> scope == null ||
                ((a.caseNumber() == null || selectedNumbers.contains(a.caseNumber())) &&
                        authorizedActions.contains(origin(file, "action", a.origin())))).toList();
        var keyForPending = pending.key();
        var previousPending = pending.existing(file, keyForPending, scope == null ? null : authorizedActions);
        var previousActions = Set.copyOf(sql.queryForList("""
                select a.origen from historico7b.actuacion_importada a join historico7b.caso_importado c on c.origen=a.caso_origen
                join historico7b.ejecucion e on e.id=c.ejecucion_id where e.archivo=?
                """, String.class, file));
        var actions = selectedActions.stream().filter(a -> a.caseNumber() != null)
                .collect(Collectors.groupingBy(Action::caseNumber));
        for (var action : selectedActions) {
            if (action.caseNumber() == null)
                defer(capture, action, "ASSOCIATION_UNVERIFIED", null, null, null, previousPending, deferred, exclusions);
        }
        var correlations = capture.cases().stream().filter(c -> c.branchId() != null && correlativo(c.correlativo()) != null)
                .collect(Collectors.groupingBy(c -> c.branchId() + ":" + correlativo(c.correlativo()), Collectors.counting()));
        var expedienteCounts = identityCounts(capture.cases(), Case::expediente);
        var procesoCounts = identityCounts(capture.cases(), Case::proceso);
        var proofs = new HashMap<String, HistoricalMigrationParties.Proof>();
        var groupClaims = new HashMap<String, Long>();
        if (partyEvidence && stamp != null) {
            for (var item : selectedCases) {
                String origin = origin(file, "case", item.origin());
                var proof = parties.proof(origin);
                if (proof == null) continue;
                proofs.put(origin, proof);
                var fields = capture.migration().get(item.number());
                if (proof.groupCode() != null && fields != null &&
                        HistoricalMigrationParties.matches(proof, stamp.generation(), item.branchId(), origin, fields.distribution()))
                    groupClaims.merge(proof.groupCode(), 1L, Long::sum);
            }
        }
        Set<Integer> duplicatedActions = capture.issues().stream()
                .filter(issue -> "POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW".equals(issue.code()) && issue.actionNumber() != null)
                .map(Notice::actionNumber).collect(Collectors.toSet());
        Set<Integer> conflictingCases = conflictingCases(capture);
        var existingCases = existingCases(file, selectedCases);
        for (var item : selectedCases) {
            var issues = new ArrayList<String>();
            String key = origin(capture.sourceDigest(), "case", item.origin());
            String status = "BLOCKED";
            Integer number = correlativo(item.correlativo());
            String expediente = identifier(item.expediente());
            String proceso = identifier(item.proceso());
            var fields = capture.migration().get(item.number());
            var destinations = new TreeMap<String, ApprovedTarget>();
            var linked = new ArrayList<ActionInput>();
            var proof = proofs.get(key);
            List<HistoricalMigrationParties.Party> identified = List.of();
            var existing = existingCases.get(key);
            if (existing.imported()) {
                status = "ALREADY_IMPORTED";
            } else {
                if (stamp == null) issues.add("CATALOG_CONTINUITY_UNVERIFIED");
                if (item.branchId() == null) issues.add("BRANCH_UNVERIFIED");
                checkSource(item, fields, conflictingCases, issues);
                if (item.possibleDuplicate() || correlations.getOrDefault(item.branchId() + ":" + number, 0L) > 1 ||
                        expedienteCounts.getOrDefault(item.branchId() + ":" + expediente, 0L) > 1 ||
                        procesoCounts.getOrDefault(item.branchId() + ":" + proceso, 0L) > 1) issues.add("SOURCE_DUPLICATE");
                if (item.branchId() != null && number != null) {
                    if (existing.correlationConflict()) issues.add("CORRELATIVE_CONFLICT");
                    if (existing.next() == null || number >= existing.next()) issues.add("CORRELATIVE_RESERVATION_REQUIRED");
                    if (existing.fileConflict()) issues.add("CASE_IDENTIFIER_CONFLICT");
                    if (existing.processConflict()) issues.add("PROCESS_IDENTIFIER_CONFLICT");
                }
                var distribution = fields == null ? null : fields.distribution();
                if (scope != null && scope.partyProofRequired() && proof == null)
                    issues.add("PARTY_AND_GROUP_DECISION_REQUIRED");
                if (proof != null && !HistoricalMigrationParties.matches(proof, stamp.generation(), item.branchId(), key, distribution)) {
                    issues.add("PARTY_EVIDENCE_CONTEXT_UNVERIFIED");
                } else {
                    identified = parties.assess(key, distribution, proof, issues);
                    if (parties.originsExist(identified)) issues.add("PARTY_ORIGIN_ALREADY_USED");
                    if (proof != null) parties.checkGroup(proof, groupClaims.getOrDefault(proof.groupCode(), 0L), issues);
                }
                for (var ref : item.catalogs()) {
                    if (!catalogRequiresApproval(ref)) continue;
                    var target = item.branchId() == null || ref.status() != CatalogStatus.PENDING ? null :
                            registry.migrationTarget(stored, item, ref, stamp, locked, catalogSnapshots);
                    if (target == null) issues.add("CATALOG_APPROVAL_REQUIRED:" + ref.catalog());
                    else destinations.put(ref.catalog(), target);
                }
                if (issues.isEmpty()) status = "READY";
            }
            boolean parentAvailable = status.equals("READY") || status.equals("ALREADY_IMPORTED");
            for (var action : actions.getOrDefault(item.number(), List.of())) {
                String actionOrigin = origin(file, "action", action.origin());
                if (previousActions.contains(actionOrigin)) continue;
                if (previousPending.containsKey(actionOrigin)) {
                    exclusions.add(new Exclusion(action.number(), item.number(), "ALREADY_PENDING"));
                    continue;
                }
                var input = action(file, action);
                String reason = pendingReason(action, input, duplicatedActions.contains(action.number()), status);
                if (reason == null) linked.add(input);
                else {
                    Integer branch = parentAvailable ? item.branchId() : null;
                    String code = branch == null ? null : stored.branchCodes().get(branch);
                    defer(capture, action, reason, code == null ? null : key, code == null ? null : branch, code,
                            previousPending, deferred, exclusions);
                }
            }
            if (status.equals("READY")) ready.add(new Input(item, fields, number, expediente, proceso, key, destinations, linked, identified, proof));
            units.add(new Unit(item.number(), item.origin(), status, List.copyOf(issues), item.parties().size(),
                    linked.stream().map(a -> a.action().number()).toList(), destinations.entrySet().stream()
                            .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().id(), (a,b) -> a, TreeMap::new))));
        }
        // Bind the plan to the analysis, the generation, and the exact approved records and author evidence.
        String evidence = ready.stream().map(unit -> unit.key() + unit.catalogs() + unit.proof() +
                unit.parties().stream().map(party -> party.origin() + party.evidence() + party.amounts()).toList() +
                unit.actions().stream().map(action -> action.key() + action.author() + action.evidence()).toList()).collect(Collectors.joining("|"));
        var blockers = new ArrayList<String>();
        if (previousPending.containsValue(false) || (!deferred.isEmpty() && (keyForPending == null ||
                !HistoricalPendingActions.recoverable(deferred))))
            blockers.add("MIGRATION_PENDING_EVIDENCE_UNAVAILABLE");
        if (scope == null && capture.issues().stream().anyMatch(issue -> "UNRECOGNIZED_SHEET".equals(issue.code())))
            blockers.add("MIGRATION_UNRECOGNIZED_SHEET_REQUIRES_REVIEW");
        var importedOrigins = ready.stream().flatMap(unit -> unit.actions().stream()).map(ActionInput::key).sorted().toList();
        var queuedOrigins = deferred.stream().map(HistoricalPendingActions.Candidate::origin).sorted().toList();
        int partyCount = ready.stream().mapToInt(unit -> unit.parties().size()).sum();
        int groupCount = (int) ready.stream().filter(unit -> unit.proof() != null && unit.proof().groupCode() != null).count();
        if (scope == null) {
            blockers.add("MIGRATION_SCOPE_REQUIRED");
        } else if (!scope.cases().equals(ready.stream().map(Input::key).sorted().toList()) ||
                partyCount != scope.parties() || groupCount != scope.groups() ||
                !scope.importedActions().equals(importedOrigins) || !scope.queuedActions().equals(queuedOrigins)) {
            blockers.add("MIGRATION_SCOPE_MISMATCH");
        }
        String id = hash(RULE + capture.summary().id() + capture.sourceDigest() + (stamp == null ? "" : stamp.generation()) +
                scope + "|" + units + exclusions + evidence + blockers + (keyForPending == null ? "" : keyForPending.id()));
        return new Prepared(new Plan(id, capture.sourceDigest(), RULE, units, exclusions,
                importedOrigins.size(), queuedOrigins.size(), previousPending.size(), partyCount, groupCount, blockers),
                ready, deferred, keyForPending);
    }

    static Set<Integer> conflictingCases(HistoricalPreviewStore.Capture capture) {
        return capture.issues().stream()
                .filter(issue -> issue.caseNumber() != null &&
                        Set.of("CONFLICTING_REFERENCES", "MULTIPLE_CASES_FOR_SHEET").contains(issue.code()))
                .map(Notice::caseNumber).collect(Collectors.toSet());
    }

    static void checkSource(Case item, HistoricalMigrationSource fields, Set<Integer> conflicts, List<String> issues) {
        if (correlativo(item.correlativo()) == null) issues.add("CORRELATIVE_UNVERIFIED");
        if (item.correlativo() != null && "DATE".equals(item.correlativo().type()))
            issues.add("CORRELATIVE_DATE_FORMAT");
        if (conflicts.contains(item.number())) issues.add("CASE_RELATIONSHIP_CONFLICT");
        if ((hasValue(item.expediente()) && identifier(item.expediente()) == null) ||
                (hasValue(item.proceso()) && identifier(item.proceso()) == null) ||
                (hasValue(item.asistenciaFinanciera()) && identifier(item.asistenciaFinanciera()) == null))
            issues.add("SOURCE_IDENTIFIER_UNVERIFIED");
        var flags = unverifiedFlags(fields);
        if (fields == null || !flags.isEmpty() || fields.invalidDates()) {
            issues.add("JUDICIAL_FIELDS_UNVERIFIED");
            if (fields != null) {
                flags.forEach(flag -> issues.add("JUDICIAL_FLAG_UNVERIFIED:" + flag));
                if (fields.invalidDates()) issues.add("JUDICIAL_DATE_UNVERIFIED");
            }
        }
    }

    static Set<String> unverifiedFlags(HistoricalMigrationSource fields) {
        var flags = new TreeSet<String>();
        if (fields == null) flags.addAll(REQUIRED_FLAGS);
        else fields.marks().forEach((field, mark) -> {
            if (!fields.flags().containsKey(field) && (mark.column() > 0 || REQUIRED_FLAGS.contains(field))) flags.add(field);
        });
        return flags;
    }

    static boolean catalogRequiresApproval(Catalog ref) {
        return hasValue(ref.source()) || ref.status() == CatalogStatus.CONFLICT;
    }

    private static String pendingReason(Action action, ActionInput input, boolean duplicate, String status) {
        if (duplicate) return "POSSIBLE_DUPLICATE";
        if (action.status() != HistoricalActionReport.State.ASSOCIATED || action.date() == null ||
                action.description() == null || action.description().isBlank()) return "SOURCE_CONTENT_UNVERIFIED";
        if (input == null) return "AUTHOR_UNKNOWN";
        return switch (status) {
            case "READY" -> null;
            case "ALREADY_IMPORTED" -> "FOLLOWUP_REVIEW_REQUIRED";
            default -> "PARENT_CASE_BLOCKED";
        };
    }

    private static void defer(HistoricalPreviewStore.Capture capture, Action action, String reason, String caseOrigin,
                              Integer branch, String code, Map<String, Boolean> previous,
                              List<HistoricalPendingActions.Candidate> pending, List<Exclusion> exclusions) {
        String key = origin(capture.sourceDigest(), "action", action.origin());
        boolean stored = previous.containsKey(key);
        exclusions.add(new Exclusion(action.number(), action.caseNumber(), stored ? "ALREADY_PENDING" : reason));
        if (!stored) pending.add(new HistoricalPendingActions.Candidate(key, action.origin(), reason, caseOrigin, branch,
                code, capture.actionSources().get(action.number())));
    }

    private static Map<String, Long> identityCounts(List<Case> cases, java.util.function.Function<Case, SourceValue> field) {
        return cases.stream().filter(c -> c.branchId() != null && identifier(field.apply(c)) != null)
                .collect(Collectors.groupingBy(c -> c.branchId() + ":" + identifier(field.apply(c)), Collectors.counting()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 4)
    public void failed(Stored stored, int actor, Command request) {
        if (request == null || !request.confirmed() || request.requestId() == null || request.planId() == null ||
                !request.planId().matches("[a-f0-9]{64}") || !stored.capture().sourceDigest().equals(request.sha256())) return;
        var stamp = continuity.stamp();
        if (stamp == null || !Objects.equals(access.escrituraAdministrativa().usuarioId(), actor)) return;
        sql.update("""
                insert into historico7b.ejecucion(archivo,plan,regla,solicitud,actor_id,generacion,estado,excluidos)
                select ?,?,?,?,?,?,'FAILED','[]'::jsonb
                 where exists (select 1 from historico7b.permiso p join historico7b.generacion g on g.valor=p.generacion
                     where p.actor_id=? and p.vigente and g.abierta and g.valor=?)
                on conflict (actor_id, solicitud) do nothing
                """, request.sha256(), request.planId(), RULE, request.requestId(), actor, stamp.generation(), actor, stamp.generation());
    }

    private ActionInput action(String sha, Action item) {
        if (item.status() != HistoricalActionReport.State.ASSOCIATED || item.date() == null || item.description() == null ||
                item.description().isBlank() || item.origin().sheet() < 1) return null;
        String key = origin(sha, "action", item.origin());
        return sql.query("""
                select a.autor_id,a.evidencia from historico7b.autoria a join public.usuarios u on u.id=a.autor_id where a.origen=?
                """, (row, i) -> new ActionInput(item, key, row.getInt(1), row.getString(2)), key).stream().findFirst().orElse(null);
    }

    private record ExistingCase(boolean imported, Long next, boolean correlationConflict,
                                boolean fileConflict, boolean processConflict) {}

    private Map<String, ExistingCase> existingCases(String file, List<Case> cases) {
        var result = new HashMap<String, ExistingCase>();
        // Acota los parámetros por sentencia, también al recalcular el plan bajo bloqueo.
        for (int offset = 0; offset < cases.size(); offset += 128) {
            var batch = cases.subList(offset, Math.min(offset + 128, cases.size()));
            var parameters = new ArrayList<Object>();
            for (var item : batch) {
                parameters.add(origin(file, "case", item.origin()));
                parameters.add(item.branchId());
                parameters.add(correlativo(item.correlativo()));
                parameters.add(identifier(item.expediente()));
                parameters.add(identifier(item.proceso()));
            }
            String values = String.join(",", java.util.Collections.nCopies(batch.size(), "(?::text,?::int,?::int,?::text,?::text)"));
            sql.query("""
                    with candidatos(origen,sucursal,correlativo,expediente,proceso) as (%s)
                    select x.origen,
                           exists(select 1 from historico7b.caso_importado i where i.origen=x.origen),
                           s.siguiente,
                           exists(select 1 from public.casos c where c.sucursal_id=x.sucursal and c.correlativo=x.correlativo),
                           x.correlativo is not null and exists(select 1 from public.casos c where c.sucursal_id=x.sucursal and c.no_expediente=x.expediente),
                           x.correlativo is not null and exists(select 1 from public.casos c where c.sucursal_id=x.sucursal and c.no_proceso=x.proceso)
                    from candidatos x left join public.correlativos_sucursal s on s.sucursal_id=x.sucursal
                    """.formatted("values " + values), row -> {
                result.put(row.getString(1), new ExistingCase(row.getBoolean(2), row.getObject(3, Long.class),
                        row.getBoolean(4), row.getBoolean(5), row.getBoolean(6)));
            }, parameters.toArray());
        }
        return result;
    }

    private void write(Input unit, int execution) {
        var flags = unit.source().flags();
        var proof = unit.proof();
        Integer group = proof == null ? null : proof.groupId();
        if (proof != null && "GRUPO_NUEVO".equals(proof.decision())) {
            group = sql.queryForObject("insert into public.grupos(codigo) values (?) returning id", Integer.class, proof.groupCode());
        }
        int caso = sql.queryForObject("""
                insert into public.casos(sucursal_id,correlativo,grupo_id,no_expediente,no_proceso,no_asistencia_financiera,juzgado_id,oficial_id,
                    tipo_juicio_id,tipo_garantia_id,estado_id,fecha_traslado_juridico,fecha_presentacion_demanda,demanda_presentada,
                    con_lugar,oficios_entregados_juzgado,oficios_bancos_presentados,oficio_salario_presentado,cancelado,desistido,transaccion,archivado)
                values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) returning id
                """, Integer.class, unit.item().branchId(), unit.correlativo(), group, unit.expediente(), unit.proceso(),
                identifier(unit.item().asistenciaFinanciera()), destination(unit, "juzgados"),
                destination(unit, "oficiales"), destination(unit, "tipos_juicio"), destination(unit, "tipos_garantia"),
                destination(unit, "estados"), unit.source().transfer(), unit.source().presentation(), flags.get("demanda_presentada"),
                flags.get("con_lugar"), flags.get("oficios_entregados_juzgado"), flags.get("oficios_bancos_presentados"),
                flags.get("oficio_salario_presentado"), flags.get("cancelado"), flags.get("desistido"), flags.get("transaccion"), flags.get("archivado"));
        sql.update("insert into historico7b.caso_importado(origen,ejecucion_id,caso_id,hoja,fila) values (?,?,?,?,?)",
                unit.key(), execution, caso, unit.item().origin().sheet(), unit.item().origin().row());
        if (proof != null) {
            var distribution = unit.source().distribution();
            sql.update("""
                    insert into historico7b.unidad_importada(caso_origen,evidencia,decision,grupo_id,prueba_grupo,monto_demanda_original,total_original)
                    values (?,?,?,?,?,?,?)
                    """, unit.key(), proof.evidence(), proof.decision(), group, proof.groupEvidence(),
                    distribution.originalClaim(), distribution.originalTotal());
        }
        for (var item : unit.parties()) {
            var values = item.amounts();
            int party = sql.queryForObject("""
                insert into public.demandados(caso_id,nombre,monto_demanda,capital,gastos_administrativos,mora,gastos_cobranza,
                    costas_procesales,edictos,saldo_sistema,origen_datos,referencia_origen)
                values (?,?,?,?,?,?,?,?,?,?,'HISTORICO',?) returning id
                """, Integer.class, caso, item.name(), values.get("reference_claim"), values.get("capital"), values.get("administrativos"),
                    values.get("mora"), values.get("cobranza"), values.get("costas"), values.get("edictos"), item.balance(), item.origin());
            if (item.evidence() == null)
                sql.update("insert into historico7b.demandado_importado(origen,caso_origen,demandado_id) values (?,?,?)", item.origin(), unit.key(), party);
            else
                sql.update("insert into historico7b.demandado_importado(origen,caso_origen,demandado_id,evidencia) values (?,?,?,?)",
                        item.origin(), unit.key(), party, item.evidence());
        }
        for (var item : unit.actions()) {
            int id = sql.queryForObject("insert into public.actuaciones(caso_id,fecha,descripcion,usuario_id) values (?,?,?,?) returning id",
                    Integer.class, caso, item.action().date(), item.action().description(), item.author());
            sql.update("insert into historico7b.actuacion_importada(origen,caso_origen,actuacion_id,evidencia_autoria,hoja,fila) values (?,?,?,?,?,?)",
                    item.key(), unit.key(), id, item.evidence(), item.action().origin().sheet(), item.action().origin().row());
        }
    }

    private Receipt receipt(int id, String status) {
        return new Receipt(id, status, sql.queryForList("select caso_id from historico7b.caso_importado where ejecucion_id=? order by caso_id",
                Integer.class, id), sql.queryForObject("""
                select count(*) from historico7b.actuacion_importada a
                join historico7b.caso_importado c on c.origen=a.caso_origen where c.ejecucion_id=?
                """, Integer.class, id), pending.count(id));
    }

    @Transactional(readOnly = true, timeout = 4)
    public Receipt findReceipt(int actor, UUID requestId) {
        if (!Objects.equals(access.escrituraAdministrativa().usuarioId(), actor)) throw AccesoExpedientes.denegado();
        var previous = lookup(actor, requestId)
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "MIGRATION_RECEIPT_NOT_AVAILABLE"));
        var stamp = continuity.stamp();
        if (stamp == null || !previous.generation().equals(stamp.generation()))
            throw conflict("MIGRATION_RECEIPT_CONTINUITY_UNVERIFIED");
        return receipt(previous.id(), previous.status());
    }

    private Optional<Previous> lookup(int actor, UUID requestId) {
        return sql.query("""
                select id,plan,archivo,estado,generacion from historico7b.ejecucion where actor_id=? and solicitud=?
                """, (row, n) -> new Previous(row.getInt(1), row.getString(2), row.getString(3), row.getString(4),
                row.getObject(5, UUID.class)),
                actor, requestId).stream().findFirst();
    }

    private static String exclusions(Plan plan) {
        return java.util.stream.Stream.concat(
                plan.units().stream().filter(u -> !u.status().equals("READY")).map(u -> "case:" + u.number() + ":" + u.status() + ":" + String.join("+", u.blockers())),
                plan.exclusions().stream().map(a -> "action:" + a.action() + ":" + a.reason())).collect(Collectors.joining(","));
    }

    private static Integer destination(Input unit, String catalog) {
        var target = unit.catalogs().get(catalog);
        return target == null ? null : target.id();
    }

    static String origin(String sha, String kind, Position position) {
        return hash(sha + ":" + kind + ":" + position.sheet() + ":" + position.row());
    }

    private static Integer correlativo(SourceValue value) {
        String text = identifier(value);
        if (text == null || !text.matches("[0-9]{1,10}")) return null;
        try {
            int number = Integer.parseInt(text);
            return number > 0 ? number : null;
        } catch (NumberFormatException ex) { return null; }
    }

    private static String identifier(SourceValue value) {
        if (!hasValue(value) || !Set.of("STRING", "NUMERIC").contains(value.type()) ||
                value.original().length() > 50 || !value.original().equals(value.original().strip()) ||
                value.original().chars().anyMatch(Character::isISOControl)) return null;
        return value.original();
    }

    private static boolean hasValue(SourceValue value) { return value != null && value.original() != null && !value.original().isBlank(); }
    private static ResponseStatusException conflict(String code) { return error(HttpStatus.CONFLICT, code); }
    private static ResponseStatusException error(HttpStatus status, String code) { return new ResponseStatusException(status, code); }
}
