package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanReport;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public final class HistoricalPreviewAnalyzer {
    private static final Set<String> SUMMARY = Set.of("correlativo", "expediente", "branch", "latest");
    private static final Set<String> SHEET = Set.of("date", "description");
    private static final Map<String, String> CATALOGS = Map.of(
            "juzgados", "juzgado", "oficiales", "oficial", "tipos_juicio", "tipodejuicio",
            "tipos_garantia", "tipodegarantia", "estados", "estado");
    private final Clock clock;
    private final HistoricalWorkbookReader reader = new HistoricalWorkbookReader();
    private final HistoricalCatalogReconciler catalogs = new HistoricalCatalogReconciler();

    public HistoricalPreviewAnalyzer(Clock clock) { this.clock = clock; }

    public HistoricalPreviewStore.Capture analyze(byte[] bytes, String name) {
        return analyze(bytes, name, HistoricalPreviewCatalogs.Snapshot.unavailable());
    }

    public HistoricalPreviewStore.Capture analyze(byte[] bytes, String name, HistoricalPreviewCatalogs.Snapshot catalogs) {
        return analyze(bytes, name, catalogs, HistoricalBranchScope.Resolution.unavailable(), null);
    }

    public HistoricalPreviewStore.Capture analyze(byte[] bytes, String name, HistoricalPreviewCatalogs.Snapshot catalogs,
            HistoricalBranchScope.Resolution branches, Set<Integer> scope) {
        return analyze(bytes, name, catalogs, branches, scope, false);
    }

    public HistoricalPreviewStore.Capture analyze(byte[] bytes, String name, HistoricalPreviewCatalogs.Snapshot catalogs,
            HistoricalBranchScope.Resolution branches, Set<Integer> scope, boolean migration) {
        try {
            HistoricalPreviewLimits.check(bytes);
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                boolean macros = name.toLowerCase(Locale.ROOT).endsWith(".xlsm");
                if (workbook.isMacroEnabled() != macros)
                    throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "WORKBOOK_TYPE_MISMATCH");
                if (scope != null) HistoricalScopedWorkbook.restrict(workbook, reader, branches, scope);
                var capture = preview(workbook, name, reader.hash(bytes), catalogs, branches, migration && scope == null);
                return scope == null ? capture : HistoricalScopedWorkbook.hideOrigins(capture);
            }
        } catch (HistoricalPreviewLimits.ResourceLimit ex) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "WORKBOOK_RESOURCE_LIMIT");
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            // Los mensajes de ZIP, XML y POI pueden incluir partes del archivo.
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "WORKBOOK_UNREADABLE");
        }
    }

    private HistoricalPreviewStore.Capture preview(XSSFWorkbook workbook, String name, String snapshot,
                                                   HistoricalPreviewCatalogs.Snapshot catalogSnapshot,
                                                   HistoricalBranchScope.Resolution branches, boolean migration) {
        UUID id = UUID.randomUUID();
        String namespace = id.toString();
        var base = reader.read(workbook, namespace, snapshot);
        base.issues().stream().filter(i -> i.location().sheet() == 0 && i.severity() == HistoricalReport.Severity.ERROR)
                .findFirst().ifPresent(i -> {
                    if (i.code().startsWith("TOO_MANY_")) throw new HistoricalPreviewLimits.ResourceLimit();
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, i.code());
                });
        var reconciliation = new HistoricalReconciliation(reader).reconcile(workbook, namespace, List.of(), base);
        if (base.cases().size() > 2_000 || reconciliation.actions().size() > 10_000 ||
                reconciliation.incidents().size() > 20_000) throw new HistoricalPreviewLimits.ResourceLimit();
        // Sin instantánea de catálogos, inventario ni aprobaciones verificadas.
        var branch = new HistoricalPlanningInputs.BranchCatalog(Map.of());
        var plan = new HistoricalPlanReport(base.snapshot(), HistoricalPlanningInputs.hash(namespace), branch.fingerprint(),
                "NONE", reconciliation, List.of(), List.of(), List.of());
        var actions = new HistoricalActionPlanner(reader).plan(workbook, namespace, plan, branch,
                HistoricalPlanningInputs.hash("preview"));
        var issues = new ArrayList<Notice>();
        var numbers = new HashMap<String, Integer>();
        var casesByLocation = new HashMap<HistoricalReport.Location, Integer>();
        var cases = new ArrayList<Case>();
        var migrationFields = new HashMap<Integer, HistoricalMigrationSource>();
        var budget = new Budget();
        for (var item : base.cases()) {
            int number = cases.size() + 1;
            numbers.put(item.sourceId(), number);
            casesByLocation.put(item.location(), number);
            cases.add(projectCase(workbook, item, number, actions, base, issues, budget, catalogSnapshot, branches,
                    migration ? migrationFields : null));
        }
        var actionHeaders = new HashMap<Integer, HistoricalWorkbookReader.Header>();
        var actionIdentity = new HashMap<Integer, List<HistoricalActionSource.IdentityCell>>();
        var rows = new ArrayList<Action>();
        var actionSources = new HashMap<Integer, HistoricalActionSource>();
        var actionsByLocation = new HashMap<HistoricalReport.Location, Action>();
        for (var action : actions.actions()) {
            var loc = action.location();
            var sheet = workbook.getSheetAt(loc.sheet() - 1);
            var header = actionHeaders.computeIfAbsent(loc.sheet(),
                    n -> reader.findHeader(sheet, SHEET, new ArrayList<>(), n - 1));
            Row row = sheet.getRow(loc.row() - 1);
            var rowAction = new Action(position(loc), numbers.get(action.caseSourceId()), action.date(), action.description(),
                    source(row, header.columns().get("date"), loc, budget),
                    source(row, header.columns().get("description"), loc, budget), action.state(), action.cause(), rows.size() + 1);
            rows.add(rowAction);
            if (migration && header != null) {
                Integer owner = rowAction.caseNumber();
                if (!actionIdentity.containsKey(loc.sheet()))
                    actionIdentity.put(loc.sheet(), HistoricalActionSource.identityEvidence(sheet, reader));
                var original = HistoricalActionSource.from(workbook, row, header.columns().get("date"),
                        header.columns().get("description"), rowAction, owner == null ? null : cases.get(owner - 1).origin(),
                        actionIdentity.get(loc.sheet()));
                if (original != null) actionSources.put(rowAction.number(), original);
            }
            actionsByLocation.put(loc, rowAction);
            for (String cause : action.reviewCauses())
                issues.add(notice(position(loc), HistoricalReport.Severity.WARNING, cause, NoticeCategory.ACTION,
                        rowAction.caseNumber(), rowAction.number()));
        }
        // Reader diagnostics and planner actions identify the same exact source row in this workbook.
        // Sheet-level diagnostics and rows with insufficient evidence remain unlinked.
        for (var issue : base.issues()) {
            var loc = issue.location();
            var category = category(issue.code());
            var action = category == NoticeCategory.ACTION ? actionsByLocation.get(loc) : null;
            issues.add(notice(position(loc), issue.severity(), issue.code(), category,
                    action == null ? casesByLocation.get(loc) : action.caseNumber(), action == null ? null : action.number()));
        }
        if (issues.size() > 30_000) throw new HistoricalPreviewLimits.ResourceLimit();
        issues.sort(Comparator.comparingInt((Notice i) -> i.origin().sheet())
                .thenComparingInt(i -> i.origin().row())
                .thenComparingInt(i -> Objects.requireNonNullElse(i.origin().column(), 0)).thenComparing(Notice::code));
        var now = clock.instant();
        var summary = new Summary(id, true, now, now.plus(Duration.ofMinutes(15)), name, workbook.getNumberOfSheets(),
                cases.size(), cases.stream().mapToInt(c -> c.parties().size()).sum(),
                (int) cases.stream().filter(c -> c.partyStatus().equals("REVIEW")).count(),
                rows.size(), actions.associated(), actions.pending(), rows.size() - actions.associated() - actions.pending(),
                issues.size(), cases.stream().flatMap(c -> c.catalogs().stream()).filter(c -> c.status() != CatalogStatus.CONFIRMED).count(),
                cases.stream().flatMap(c -> c.catalogs().stream()).filter(c -> c.status() == CatalogStatus.CONFLICT).count(),
                cases.stream().filter(Case::possibleDuplicate).count(),
                cases.stream().filter(c -> c.status() == CaseStatus.REVIEW_REQUIRED || c.status() == CaseStatus.UNINTERPRETABLE).count(),
                catalogSnapshot.info());
        var cellOrigins = new HashMap<String, Position>();
        for (var item : cases) {
            for (var catalog : item.catalogs()) {
                if (catalog.source() != null && "STRING".equals(catalog.source().type()))
                    cellOrigins.put(item.number() + ":" + catalog.catalog(), catalog.source().origin());
            }
        }
        return new HistoricalPreviewStore.Capture(summary, cases, rows, issues, snapshot, cellOrigins, migrationFields, actionSources);
    }

    private Case projectCase(XSSFWorkbook wb, HistoricalReport.Case item, int number, HistoricalActionReport actions,
                             HistoricalReport base, List<Notice> issues, Budget budget,
                             HistoricalPreviewCatalogs.Snapshot snapshot, HistoricalBranchScope.Resolution branches,
                             Map<Integer, HistoricalMigrationSource> migration) {
        var loc = item.location();
        var sheet = wb.getSheetAt(loc.sheet() - 1);
        var header = reader.findHeader(sheet, SUMMARY, new ArrayList<>(), loc.sheet() - 1);
        Row row = sheet.getRow(loc.row() - 1);
        var columns = new HashMap<String, Integer>();
        var duplicates = new HashSet<String>();
        for (Cell cell : sheet.getRow(header.row())) {
            String key = reader.normalize(reader.text(cell));
            if (!key.isEmpty() && columns.putIfAbsent(key, cell.getColumnIndex()) != null) duplicates.add(key);
        }
        if (migration != null)
            migration.put(number, HistoricalMigrationSource.read(wb, reader, item.sourceId(), loc, row, columns, duplicates, actions));
        Integer partyColumn = columns.get("demandados");
        var parties = new HistoricalPartyReader(reader).read(wb, partyColumn == null ? null : row.getCell(partyColumn),
                item.sourceId(), loc, actions, duplicates.contains("demandados"));
        var partySource = source(row, partyColumn, loc, budget);
        if (parties.state().equals("REVIEW"))
            issues.add(notice(partySource == null ? position(loc) : partySource.origin(),
                    HistoricalReport.Severity.WARNING, parties.cause(), NoticeCategory.PARTY, number, null));
        var refs = new TreeMap<>(CATALOGS).entrySet().stream()
                .map(e -> catalog(e.getKey(), e.getValue(), columns, duplicates, row, loc, budget, snapshot)).toList();
        for (var catalog : refs) {
            if (catalog.source() == null && catalog.status() == CatalogStatus.UNKNOWN) continue;
            issues.add(notice(catalog.source() == null ? position(loc) : catalog.source().origin(),
                    catalog.status() == CatalogStatus.CONFLICT ? HistoricalReport.Severity.ERROR : HistoricalReport.Severity.WARNING,
                    catalog.reason(), NoticeCategory.CATALOG, number, null));
        }
        var own = base.issues().stream().filter(i -> i.location().equals(loc)).toList();
        var linked = actions.sheets().stream().filter(s -> item.sourceId().equals(s.caseSourceId()))
                .map(s -> s.location().sheet()).toList();
        boolean duplicate = own.stream().anyMatch(i -> i.code().equals("DUPLICATE_CASE"));
        boolean uninterpretable = item.branch().isBlank() && item.correlativo().isBlank()
                && item.expediente().isBlank() && item.proceso().isBlank();
        var status = uninterpretable ? CaseStatus.UNINTERPRETABLE :
                own.stream().anyMatch(i -> i.severity() == HistoricalReport.Severity.ERROR)
                        || item.branch().isBlank() || item.correlativo().isBlank() || linked.isEmpty()
                        || parties.state().equals("REVIEW") || refs.stream().anyMatch(c ->
                            c.status() == CatalogStatus.CONFLICT ||
                            (c.source() != null && !"BLANK".equals(c.source().type()) && c.status() != CatalogStatus.CONFIRMED))
                        ? CaseStatus.REVIEW_REQUIRED : own.isEmpty() ? CaseStatus.VALID : CaseStatus.WARNINGS;
        var correlation = source(row, header.columns().get("correlativo"), loc, budget);
        if (correlation != null && "NUMERIC".equals(correlation.type())) {
            var format = row.getCell(correlation.origin().column() - 1).getCellStyle();
            if (DateUtil.isADateFormat(format.getDataFormat(), format.getDataFormatString()))
                correlation = new SourceValue(correlation.origin(), "DATE", correlation.original());
        }
        return new Case(number, position(loc), status, duplicate, correlation,
                source(row, header.columns().get("branch"), loc, budget),
                source(row, header.columns().get("expediente"), loc, budget),
                source(row, header.columns().get("proceso"), loc, budget),
                source(row, columns.get("noasistenciafinanciera"), loc, budget),
                linked, parties.members().stream().map(m -> budget.text(m.name())).toList(), partySource,
                parties.state(), refs, actions.actions().stream().filter(a ->
                        item.sourceId().equals(a.caseSourceId()) && a.state() == HistoricalActionReport.State.ASSOCIATED).count(),
                HistoricalScopedWorkbook.branch(branches, sheet, row.getCell(header.columns().get("branch"))));
    }

    private Catalog catalog(String kind, String key, Map<String, Integer> columns, Set<String> duplicates,
                            Row row, HistoricalReport.Location loc, Budget budget, HistoricalPreviewCatalogs.Snapshot snapshot) {
        var value = source(row, columns.get(key), loc, budget);
        var status = CatalogStatus.PENDING;
        String reason = "CURRENT_DATABASE_VERIFICATION_REQUIRED";
        if (duplicates.contains(key)) {
            status = CatalogStatus.CONFLICT;
            reason = "DUPLICATE_HEADER";
        } else if (value == null || value.original() == null || value.original().isBlank() || catalogs.unknownMarker(value.original())) {
            status = CatalogStatus.UNKNOWN;
            reason = "UNKNOWN_CATALOG_REFERENCE";
        } else if (value.type().equals("FORMULA")) reason = "SOURCE_FORMULA_REQUIRES_VERIFICATION";
        return new Catalog(kind, status, value, reason, snapshot.compare(kind, status, value));
    }

    private static NoticeCategory category(String code) {
        return switch (code) {
            case "DUPLICATE_CASE", "SUMMARY_ROW_WITHOUT_CASE_EVIDENCE", "CASE_WITHOUT_VERIFIED_SHEET" -> NoticeCategory.CASE;
            case "REFERENCE_UNSUPPORTED", "REFERENCE_TARGET_INVALID", "REFERENCE_TARGET_EMPTY", "MULTIPLE_CASES_FOR_SHEET",
                    "CONFLICTING_REFERENCES", "DATABASE_IDENTITY_UNRESOLVED", "ORPHAN_OR_UNRESOLVED_SHEET",
                    "IDENTIFIER_UNVERIFIABLE", "IDENTIFIER_CONFLICT", "IDENTIFIER_TYPE_AMBIGUOUS" -> NoticeCategory.IDENTITY;
            case "ACTION_FORMULA_NOT_EVALUATED", "DATE_MISSING", "DATE_AMBIGUOUS", "DATE_INVALID",
                    "DESCRIPTION_MISSING_OR_INVALID", "ACTION_ASSOCIATION_UNRESOLVED", "AUTHOR_AND_ACTION_SCOPE_UNRESOLVED" -> NoticeCategory.ACTION;
            default -> NoticeCategory.STRUCTURE;
        };
    }

    private static Notice notice(Position origin, HistoricalReport.Severity severity, String code,
                                 NoticeCategory category, Integer caseNumber, Integer actionNumber) {
        String description = switch (code) {
            case "DUPLICATE_CASE", "POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW" -> "Posible duplicado.";
            case "IDENTIFIER_CONFLICT", "CONFLICTING_REFERENCES" -> "Información contradictoria en el origen.";
            case "ACTION_ASSOCIATION_UNRESOLVED", "CASE_WITHOUT_VERIFIED_SHEET", "ORPHAN_OR_UNRESOLVED_SHEET" ->
                    "No se puede determinar la asociación.";
            case "HISTORICAL_AUTHOR_UNKNOWN", "AUTHOR_AND_ACTION_SCOPE_UNRESOLVED" -> "Autor histórico sin verificar.";
            case "UNKNOWN_CATALOG_REFERENCE" -> "Referencia de catálogo no reconocida.";
            case "MACROS_NOT_EXECUTED" -> "Las macros se conservaron sin ejecutar.";
            case "UNRECOGNIZED_SHEET" -> "La estructura de la hoja no se reconoció.";
            default -> switch (category) {
                case CASE -> "Revise la información del expediente en la fila de origen.";
                case IDENTITY -> "Revise la evidencia de identidad y vinculación en el origen.";
                case PARTY -> "La identificación de demandados requiere revisión manual.";
                case ACTION -> "Revise la fecha, el contenido o la asociación de la actuación en el origen.";
                case CATALOG -> "Requiere revisión de catálogo.";
                case STRUCTURE -> "Revise la estructura del libro en el punto indicado.";
            };
        };
        boolean review = !Set.of("MACROS_NOT_EXECUTED", "UNRECOGNIZED_SHEET").contains(code);
        return new Notice(origin, severity, code, category, caseNumber, actionNumber, description, review);
    }

    private SourceValue source(Row row, Integer column, HistoricalReport.Location loc, Budget budget) {
        if (column == null || row == null) return null;
        Cell cell = row.getCell(column);
        CellType type = cell == null ? CellType.BLANK : cell.getCellType();
        String value = switch (type) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> ((XSSFCell) cell).getRawValue();
            case FORMULA -> cell.getCellFormula();
            case BOOLEAN -> Boolean.toString(cell.getBooleanCellValue());
            default -> null;
        };
        return new SourceValue(new Position(loc.sheet(), loc.row(), column + 1), type.name(), budget.text(value));
    }

    private static Position position(HistoricalReport.Location loc) { return new Position(loc.sheet(), loc.row(), null); }

    private static final class Budget {
        private int chars;
        String text(String value) {
            if (value != null && ((chars += value.length()) > 1_000_000 || value.length() > 32_767))
                throw new HistoricalPreviewLimits.ResourceLimit();
            return value;
        }
    }
}
