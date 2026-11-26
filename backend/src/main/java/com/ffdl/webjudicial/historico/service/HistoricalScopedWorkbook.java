package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Removes data outside the authorized scope before H1 computes links or diagnostics. */
final class HistoricalScopedWorkbook {
    private static final Position HIDDEN = new Position(0, 0, null);
    private static final Set<String> SUMMARY = Set.of("correlativo", "expediente", "branch", "latest");

    static Integer branch(HistoricalBranchScope.Resolution resolution, Sheet sheet, Cell cell) {
        return sheet.getSheetName().equals(resolution.summary()) && cell != null && cell.getCellType() == CellType.STRING
                ? resolution.resolve(cell.getStringCellValue()) : null;
    }

    static void restrict(XSSFWorkbook book, HistoricalWorkbookReader reader, HistoricalBranchScope.Resolution resolution,
                         Set<Integer> allowed) {
        if (book.getNumberOfSheets() > 200) throw new HistoricalPreviewLimits.ResourceLimit();
        Sheet summary = resolution.summary() == null ? null : book.getSheet(resolution.summary());
        if (summary == null) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "WORKBOOK_SCOPE_UNAVAILABLE");
        var header = reader.findHeader(summary, SUMMARY, new ArrayList<>(), book.getSheetIndex(summary));
        if (header == null) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "WORKBOOK_SCOPE_UNAVAILABLE");
        var evidence = new HistoricalEvidence(reader);
        var sheets = new HashMap<String, Integer>();
        for (Sheet sheet : book) {
            if (sheet.getLastRowNum() > 10000) throw new HistoricalPreviewLimits.ResourceLimit();
            if (sheet == summary) continue;
            var fields = evidence.ficha(sheet);
            Integer branch = fields.invalid().contains("BRANCH") ? null : resolution.resolve(fields.get("BRANCH"));
            if (branch != null && allowed.contains(branch)) sheets.put(sheet.getSheetName(), branch);
            else removeRows(sheet, -1);
        }
        for (Row row : rows(summary)) {
            if (row.getRowNum() < header.row()) summary.removeRow(row);
            if (row.getRowNum() <= header.row()) continue;
            Integer branch = branch(resolution, summary, row.getCell(header.columns().get("branch")));
            if (branch == null || !allowed.contains(branch)) {
                summary.removeRow(row);
                continue;
            }
            for (String field : List.of("latest", "updated")) {
                Integer index = header.columns().get(field);
                Cell cell = index == null ? null : row.getCell(index);
                if (cell == null || cell.getCellType() != CellType.FORMULA) continue;
                var reference = HistoricalEvidence.REFERENCE.matcher(cell.getCellFormula());
                if (!reference.matches() || !branch.equals(sheets.get(reference.group(1) == null
                        ? reference.group(2) : reference.group(1).replace("''", "'")))) cell.setBlank();
            }
        }
    }

    private static List<Row> rows(Sheet sheet) {
        var rows = new ArrayList<Row>();
        sheet.forEach(rows::add);
        return rows;
    }

    private static void removeRows(Sheet sheet, int after) {
        for (Row row : rows(sheet)) if (row.getRowNum() > after) sheet.removeRow(row);
    }

    static HistoricalPreviewStore.Capture hideOrigins(HistoricalPreviewStore.Capture local) {
        var cases = local.cases().stream().map(item -> new Case(item.number(), HIDDEN, item.status(),
                item.possibleDuplicate(), hide(item.correlativo()), hide(item.sucursal()), hide(item.expediente()),
                hide(item.proceso()), hide(item.asistenciaFinanciera()), List.of(), item.parties(), hide(item.partySource()),
                item.partyStatus(), item.catalogs().stream().map(cat -> new Catalog(cat.catalog(), cat.status(),
                hide(cat.source()), cat.reason(), cat.comparison())).toList(), item.linkedActions(), item.branchId())).toList();
        var actionNumbers = new HashMap<Integer, Integer>();
        var rows = new ArrayList<Action>();
        for (var action : local.actions()) {
            if (action.caseNumber() == null) continue;
            int number = rows.size() + 1;
            actionNumbers.put(action.number(), number);
            rows.add(new Action(HIDDEN, action.caseNumber(), action.date(), action.description(), hide(action.dateSource()),
                    hide(action.descriptionSource()), action.status(), action.reason(), number));
        }
        var issues = local.issues().stream().filter(issue -> issue.caseNumber() != null &&
                (issue.actionNumber() == null || actionNumbers.containsKey(issue.actionNumber())))
                .map(issue -> new Notice(HIDDEN, issue.severity(), issue.code(), issue.category(), issue.caseNumber(),
                        actionNumbers.get(issue.actionNumber()), issue.description(), issue.reviewRequired())).toList();
        var s = local.summary();
        long linked = rows.stream().filter(a -> a.status() == HistoricalActionReport.State.ASSOCIATED).count();
        long pending = rows.stream().filter(a -> a.status() == HistoricalActionReport.State.PENDING).count();
        int sheets = cases.isEmpty() ? 0 : 1 + (int) local.cases().stream().flatMap(c -> c.linkedSheets().stream()).distinct().count();
        var summary = new Summary(s.id(), s.dryRun(), s.generatedAt(), s.expiresAt(), "Análisis histórico", sheets,
                cases.size(), s.parties(), s.casesWithUnresolvedParties(), rows.size(), linked, pending,
                rows.size() - linked - pending, issues.size(), s.unresolvedCatalogs(), s.catalogConflicts(),
                s.possibleDuplicates(), s.casesRequiringReview(), s.catalogSnapshot());
        return new HistoricalPreviewStore.Capture(summary, cases, rows, issues, local.sourceDigest(), local.cellOrigins(), Map.of(), Map.of());
    }

    private static SourceValue hide(SourceValue value) {
        return value == null ? null : new SourceValue(HIDDEN, value.type(), "FORMULA".equals(value.type()) ? null : value.original());
    }
}
