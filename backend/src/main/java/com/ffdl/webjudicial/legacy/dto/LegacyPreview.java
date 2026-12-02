package com.ffdl.webjudicial.legacy.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Contrato HTTP exclusivo de la vista previa autorizada. */
public final class LegacyPreview {
    private LegacyPreview() {}

    public enum Validation { ELIGIBLE, EXCLUDED, INVALID }
    public enum Review { PENDING_REVIEW, BLOCKED, NOT_APPLICABLE }
    public enum Modality { UNKNOWN, INDIVIDUAL, GROUP }
    public enum Presence { PRESENT, EXPLICIT_ZERO, EMPTY_CELL, COLUMN_ABSENT, ABSENT_MARKER, INVALID }
    public enum Block { INVALID_ROW, AMBIGUOUS_OPERATION, INCOMPLETE_INFORMATION, MODALITY_UNKNOWN, BRANCH_UNCONFIRMED }
    public enum ReconciliationStatus { WITHIN_TOLERANCE, OUTSIDE_TOLERANCE, NOT_EVALUABLE }

    public record Field(Presence presence, String original, String value) {
        @Override public String toString() { return "Field[" + presence + "]"; }
    }
    public record Reconciliation(ReconciliationStatus status, String difference) {
        @Override public String toString() { return "Reconciliation[" + status + "]"; }
    }

    public record Operation(UUID previewId, int rowNumber, Map<String, Field> fields, String normalizedCodOpera,
                            Validation validation, Review review, Modality modality, List<LegacyReport.Issue> issues,
                            List<Block> blockingReasons, Reconciliation reconciliation) {
        public Operation {
            fields = Map.copyOf(fields);
            issues = List.copyOf(issues);
            blockingReasons = List.copyOf(blockingReasons);
        }

        @Override public String toString() {
            return "Operation[row=" + rowNumber + ", validation=" + validation + "]";
        }
    }

    public record Summary(UUID id, Instant expiresAt, boolean fileValid, int totalRows, int eligible,
                          int excluded, int invalid, long warnings, List<LegacyReport.Issue> fileIssues,
                          String fuente, Integer sucursalId) {
        public Summary(UUID id, Instant expiresAt, boolean fileValid, int totalRows, int eligible,
                       int excluded, int invalid, long warnings, List<LegacyReport.Issue> fileIssues) {
            this(id, expiresAt, fileValid, totalRows, eligible, excluded, invalid, warnings, fileIssues, "EXCEL", null);
        }
        public Summary {
            fileIssues = List.copyOf(fileIssues);
        }
    }

    public record Page(List<Operation> operations, int page, int size, long total) {
        public Page {
            operations = List.copyOf(operations);
        }
    }
}
