package com.ffdl.webjudicial.legacy.service;

import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;

import com.ffdl.webjudicial.legacy.dto.LegacyReport;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

public final class LegacyPreviewService {
    public static final int MAX_UPLOAD = 10 * 1024 * 1024;
    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");
    private final Semaphore analysisSlot = new Semaphore(1);
    private final LegacyExcelReader reader;
    private final LegacyPreviewStore store;
    private final String huellaConfiguracion;

    public LegacyPreviewService(LegacyExcelReader reader, LegacyPreviewStore store) {
        this(reader, store, null);
    }

    public LegacyPreviewService(LegacyExcelReader reader, LegacyPreviewStore store, String huellaConfiguracion) {
        this.reader = reader;
        this.store = store;
        this.huellaConfiguracion = huellaConfiguracion;
    }

    public Summary create(int owner, MultipartFile file) {
        return create(owner, file, null);
    }

    public Summary create(int owner, MultipartFile file, String sesion) {
        return create(owner, file, sesion, null);
    }

    public Summary create(int owner, MultipartFile file, String sesion, Integer sucursal) {
        boolean cartera = sucursal != null;
        if (file.getSize() > MAX_UPLOAD)
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Archivo demasiado grande");
        if (!analysisSlot.tryAcquire())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Análisis ocupado");
        try {
            long availableBudget = store.availableBudget();
            try (var input = file.getInputStream()) {
                byte[] bytes = input.readNBytes(MAX_UPLOAD + 1);
                if (bytes.length > MAX_UPLOAD)
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Archivo demasiado grande");
                var archivo = huellaConfiguracion == null && !cartera ? null : new LegacyCaptura.Archivo(
                        LegacyCaptura.sha256(bytes), bytes.length, cartera ? "M4.2-1" : "1.1",
                        cartera ? "M4.2-1" : "3B.2-1", huellaConfiguracion == null ? LegacyCaptura.sha256(new byte[]{1}) : huellaConfiguracion, cartera ? "CARTERA" : "EXCEL", sucursal);
                return prepare(owner, cartera ? reader.analyzeCartera(bytes) : reader.analyze(bytes), availableBudget, archivo, sesion);
            }
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Archivo no disponible");
        } finally {
            analysisSlot.release();
        }
    }

    private Summary prepare(int owner, LegacyWorkbookAnalysis analysis, long availableBudget,
                            LegacyCaptura.Archivo archivo, String sesion) {
        UUID id = UUID.randomUUID();
        var issuesByRow = new HashMap<Integer, List<LegacyReport.Issue>>();
        for (var issue : analysis.report().issues()) {
            issuesByRow.computeIfAbsent(issue.row(), ignored -> new ArrayList<>()).add(issue);
        }
        long weight = 512L + 128L * analysis.report().issues().size() + (archivo == null ? 0 : 512);
        var operations = new ArrayList<Operation>();
        for (var row : analysis.rows()) {
            var operation = operation(id, row, issuesByRow.getOrDefault(row.record().row(), List.of()), archivo != null && archivo.cartera());
            operations.add(operation);
            // Presupuesto estimado que incluye estructuras y ambas representaciones de cada texto.
            weight += 512 + textWeight(operation.reconciliation().difference());
            for (var field : operation.fields().values()) {
                weight += 192L + textWeight(field.original()) + textWeight(field.value());
            }
            if (weight > availableBudget)
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Capacidad temporal agotada");
        }
        return store.publish(owner, id, analysis, operations, weight, archivo, sesion);
    }

    private static long textWeight(String value) {
        return value == null ? 0 : 48L + 2L * value.length();
    }

    private Operation operation(UUID id, LegacyWorkbookAnalysis.Row row, List<LegacyReport.Issue> issues, boolean cartera) {
        var invalidColumns = new HashSet<String>();
        var blocks = EnumSet.noneOf(Block.class);
        boolean invalid = false;
        for (var issue : issues) {
            if (issue.severity() != LegacyReport.Severity.ERROR) continue;
            invalid = true;
            if (issue.code().equals("DUPLICATE_OR_AMBIGUOUS_CODE")) blocks.add(Block.AMBIGUOUS_OPERATION);
            else if (!issue.column().isEmpty() && (issue.code().equals("CELL_TYPE_OR_FORMAT_INVALID")
                    || !row.record().value(issue.column()).isEmpty())) invalidColumns.add(issue.column());
        }
        var validation = invalid ? Validation.INVALID :
                (cartera || "V".equals(row.record().value("en_ejecuc"))) ? Validation.ELIGIBLE : Validation.EXCLUDED;
        var fields = new HashMap<String, Field>();
        var amounts = new HashMap<String, BigDecimal>();
        for (String column : cartera ? LegacyValidator.CARTERA_COLUMNS : LegacyValidator.COLUMNS) {
            var field = field(row, column, invalidColumns.contains(column), amounts, cartera);
            fields.put(column, field);
        }
        Review review = Review.NOT_APPLICABLE;
        if (invalid) {
            review = Review.BLOCKED;
            blocks.add(Block.INVALID_ROW);
        } else if (validation == Validation.ELIGIBLE) {
            review = Review.BLOCKED;
            if (!cartera) {
                blocks.add(Block.MODALITY_UNKNOWN);
                blocks.add(Block.BRANCH_UNCONFIRMED);
            }
            if (row.record().value("des_client").isEmpty() || amounts.size() < (cartera ? LegacyValidator.CARTERA_AMOUNTS : LegacyValidator.AMOUNTS).size())
                blocks.add(Block.INCOMPLETE_INFORMATION);
        }
        if (cartera) review = blocks.isEmpty() ? Review.PENDING_REVIEW : Review.BLOCKED;
        String code = fields.get("cod_opera").value();
        return new Operation(id, row.record().row(), fields, code == null ? null : LegacyValidator.operationKey(code), validation,
                review, Modality.UNKNOWN, issues, List.copyOf(blocks), reconcile(amounts));
    }

    private Field field(LegacyWorkbookAnalysis.Row row, String column, boolean invalid, Map<String, BigDecimal> amounts, boolean cartera) {
        String original = row.originals().get(column);
        String value = row.record().value(column);
        if (column.equals("codcre_mig") && !row.migrationColumnPresent())
            return new Field(Presence.COLUMN_ABSENT, null, null);
        if (invalid)
            return new Field(Presence.INVALID, original, null);
        if (value.isEmpty())
            return new Field(Presence.EMPTY_CELL, original, null);
        if (LegacyValidator.DATES.contains(column)) {
            if (LegacyValidator.absentDate(value)) return new Field(Presence.ABSENT_MARKER, original, null);
            value = LegacyValidator.date(value).toString();
        } else if ((cartera ? LegacyValidator.CARTERA_AMOUNTS : LegacyValidator.AMOUNTS).contains(column)) {
            BigDecimal amount = LegacyValidator.amount(value);
            amounts.put(column, amount);
            var presence = amount.signum() == 0 ? Presence.EXPLICIT_ZERO : Presence.PRESENT;
            return new Field(presence, original, amount.toPlainString());
        }
        return new Field(Presence.PRESENT, original, value);
    }

    private Reconciliation reconcile(Map<String, BigDecimal> amounts) {
        BigDecimal total = amounts.get("total_mora");
        BigDecimal capital = amounts.get("cap_mora");
        BigDecimal interest = amounts.get("int_mora");
        BigDecimal mora = amounts.get("mor_actual");
        if (total == null || capital == null || interest == null || mora == null)
            return new Reconciliation(ReconciliationStatus.NOT_EVALUABLE, null);
        BigDecimal difference = total.subtract(capital.add(interest).add(mora));
        var status = difference.abs().compareTo(TOLERANCE) <= 0
                ? ReconciliationStatus.WITHIN_TOLERANCE : ReconciliationStatus.OUTSIDE_TOLERANCE;
        return new Reconciliation(status, difference.toPlainString());
    }

    public Summary summary(int owner, UUID id) {
        return store.get(owner, id).summary();
    }

    public Page operations(int owner, UUID id, int page, int size, Validation validation, Review review, Block block) {
        var lot = store.get(owner, id);
        if (page < 0 || size < 1 || size > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paginación inválida");
        var selected = new ArrayList<Operation>(size);
        long offset = (long) page * size;
        long total = 0;
        for (var operation : lot.operations()) {
            if ((validation != null && operation.validation() != validation)
                    || (review != null && operation.review() != review)
                    || (block != null && !operation.blockingReasons().contains(block))) continue;
            if (total >= offset && selected.size() < size) selected.add(operation);
            total++;
        }
        return new Page(selected, page, size, total);
    }
}
