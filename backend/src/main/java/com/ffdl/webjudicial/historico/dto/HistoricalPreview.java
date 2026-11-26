package com.ffdl.webjudicial.historico.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class HistoricalPreview {
    private HistoricalPreview() {}

    public enum CaseStatus { VALID, WARNINGS, REVIEW_REQUIRED, UNINTERPRETABLE }
    public enum CatalogStatus { CONFIRMED, PENDING, UNKNOWN, UNAPPROVED_PROPOSAL, CONFLICT }
    public enum NoticeCategory { STRUCTURE, CASE, IDENTITY, PARTY, ACTION, CATALOG }
    public enum ComparisonStatus { NOT_CHECKED, LITERAL, MULTIPLE, NO_MATCH, PROPOSAL }
    public enum CatalogContinuity { UNVERIFIED }
    public enum CatalogApplicability { NOT_CHECKED, NO_CANDIDATE, AMBIGUOUS, BLOCKED_UNVERIFIED_CONTINUITY }
    public record Position(int sheet, int row, Integer column) {}
    public record Notice(Position origin, HistoricalReport.Severity severity, String code, NoticeCategory category,
                         Integer caseNumber, Integer actionNumber, String description, boolean reviewRequired) {}
    public record SourceValue(Position origin, String type, String original) {
        @Override public String toString() { return "SourceValue[redacted]"; }
    }
    public record CatalogComparison(ComparisonStatus status, boolean exactMatch, int candidateCount,
                                    List<String> candidates, List<CatalogCandidate> evidence,
                                    CatalogApplicability applicability) {
        @Override public String toString() { return "CatalogComparison[redacted]"; }
    }
    public record CatalogCandidate(String catalog, int id, String name, Boolean finalState, String fingerprint) {
        @Override public String toString() { return "CatalogCandidate[redacted]"; }
    }
    public record CatalogDigest(String catalog, String fingerprint) {}
    public record CatalogSnapshotInfo(String source, Instant queriedAt, UUID originRef, String fingerprintVersion,
                                      CatalogContinuity continuity, List<CatalogDigest> catalogs) {}
    public record Catalog(String catalog, CatalogStatus status, SourceValue source, String reason,
                          CatalogComparison comparison) {}
    public record CatalogReference(int caseNumber, Catalog reference) {}
    public record CatalogGroup(int number, String catalog, String original, int occurrences, int eligible,
                               List<ComparisonStatus> comparisons) {
        @Override public String toString() { return "CatalogGroup[redacted]"; }
    }
    public record CatalogOccurrence(String cellId, int caseNumber, Position origin, String blockedReason) {}
    public record CatalogGroupDetail(CatalogGroup group, List<CatalogOccurrence> cells,
                                     List<CatalogCandidate> candidates, Integer selectableDestinationId,
                                     boolean decisionRegistry) {
        public CatalogGroupDetail(CatalogGroup group, List<CatalogOccurrence> cells,
                                  List<CatalogCandidate> candidates, Integer selectableDestinationId) {
            this(group, cells, candidates, selectableDestinationId, false);
        }
    }
    public record Case(int number, Position origin, CaseStatus status, boolean possibleDuplicate,
                       SourceValue correlativo, SourceValue sucursal, SourceValue expediente,
                       SourceValue proceso, SourceValue asistenciaFinanciera, List<Integer> linkedSheets,
                       List<String> parties, SourceValue partySource, String partyStatus,
                       List<Catalog> catalogs, long linkedActions, Integer branchId) {
        @Override public String toString() { return "HistoricalCase[redacted]"; }
    }
    public record Action(Position origin, Integer caseNumber, LocalDate date, String description,
                         SourceValue dateSource, SourceValue descriptionSource,
                         HistoricalActionReport.State status, String reason, int number) {
        @Override public String toString() { return "HistoricalAction[redacted]"; }
    }
    public record Summary(UUID id, boolean dryRun, Instant generatedAt, Instant expiresAt, String fileName,
                          int sheets, int cases, int parties, int casesWithUnresolvedParties, int actions, long linkedActions,
                          long pendingActions, long omittedActions, int issues, long unresolvedCatalogs,
                          long catalogConflicts, long possibleDuplicates, long casesRequiringReview,
                          CatalogSnapshotInfo catalogSnapshot) {
        @Override public String toString() { return "HistoricalSummary[redacted]"; }
    }
    public record Page<T>(List<T> items, int page, int size, int total) {}
}
