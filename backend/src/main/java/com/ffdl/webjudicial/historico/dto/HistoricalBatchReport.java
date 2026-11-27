package com.ffdl.webjudicial.historico.dto;

import java.time.Instant;
import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A: manifiesto compartible. No contiene el payload judicial ni ejecuta operaciones. */
public record HistoricalBatchReport(String batchId, String sourceSnapshot, String h12PlanId,
        String ledgerSnapshot, String responsibleRef, Instant plannedAt,
        List<Change> changes, List<Field> fields, List<BranchLock> branchLocks,HistoricalFinancialReport financial,HistoricalActionReport actionPlan,
        HistoricalFeasibilityReport feasibility,HistoricalDistributionReport distribution,HistoricalEligibilityReport eligibility) {
    public HistoricalBatchReport {
        changes=List.copyOf(changes); fields=List.copyOf(fields); branchLocks=List.copyOf(branchLocks);Objects.requireNonNull(financial);Objects.requireNonNull(actionPlan);Objects.requireNonNull(feasibility);Objects.requireNonNull(distribution);Objects.requireNonNull(eligibility);
    }
    public HistoricalBatchReport(String batchId,String sourceSnapshot,String h12PlanId,String ledgerSnapshot,String responsibleRef,Instant plannedAt,
            List<Change> changes,List<Field> fields,List<BranchLock> branchLocks,HistoricalFinancialReport financial,HistoricalActionReport actionPlan,HistoricalFeasibilityReport feasibility,HistoricalDistributionReport distribution) {
        this(batchId,sourceSnapshot,h12PlanId,ledgerSnapshot,responsibleRef,plannedAt,changes,fields,branchLocks,financial,actionPlan,feasibility,distribution,HistoricalEligibilityReport.empty());
    }
    public HistoricalBatchReport(String batchId,String sourceSnapshot,String h12PlanId,String ledgerSnapshot,String responsibleRef,Instant plannedAt,
            List<Change> changes,List<Field> fields,List<BranchLock> branchLocks,HistoricalFinancialReport financial,HistoricalActionReport actionPlan,HistoricalFeasibilityReport feasibility) {
        this(batchId,sourceSnapshot,h12PlanId,ledgerSnapshot,responsibleRef,plannedAt,changes,fields,branchLocks,financial,actionPlan,feasibility,HistoricalDistributionReport.empty());
    }
    public HistoricalBatchReport(String batchId,String sourceSnapshot,String h12PlanId,String ledgerSnapshot,String responsibleRef,Instant plannedAt,
            List<Change> changes,List<Field> fields,List<BranchLock> branchLocks,HistoricalFinancialReport financial,HistoricalActionReport actionPlan) {
        this(batchId,sourceSnapshot,h12PlanId,ledgerSnapshot,responsibleRef,plannedAt,changes,fields,branchLocks,financial,actionPlan,HistoricalFeasibilityReport.empty());
    }
    public HistoricalBatchReport(String batchId,String sourceSnapshot,String h12PlanId,String ledgerSnapshot,String responsibleRef,Instant plannedAt,
            List<Change> changes,List<Field> fields,List<BranchLock> branchLocks,HistoricalFinancialReport financial) {
        this(batchId,sourceSnapshot,h12PlanId,ledgerSnapshot,responsibleRef,plannedAt,changes,fields,branchLocks,financial,HistoricalActionReport.empty());
    }
    public HistoricalBatchReport(String batchId,String sourceSnapshot,String h12PlanId,String ledgerSnapshot,String responsibleRef,Instant plannedAt,
            List<Change> changes,List<Field> fields,List<BranchLock> branchLocks) {
        this(batchId,sourceSnapshot,h12PlanId,ledgerSnapshot,responsibleRef,plannedAt,changes,fields,branchLocks,HistoricalFinancialReport.empty());
    }
    public enum Kind { CASO, DEMANDADOS, ACTUACION, FICHA, ARCHIVO }
    public enum State { READY, REVIEW, BLOCKED, OMITTED, ALREADY_IMPORTED }
    public enum FieldState { VALID, ABSENT, REVIEW, BLOCKED }
    public record Change(String originKey, String sourceId, Location location, Kind kind,
            String parentKey, String contentDigest, State state, List<String> causes) {
        public Change { causes=List.copyOf(causes); }
    }
    public record Field(String sourceId, Location location, int column, String target,
            FieldState state, String cause, String valueDigest, String originalDigest) {
        public Field(String sourceId, Location location, int column, String target, FieldState state, String cause, String valueDigest) {
            this(sourceId, location, column, target, state, cause, valueDigest, null);
        }
    }
    /** Propuesta de bloqueo y revalidación futura; no es una reserva persistida. */
    public record BranchLock(String branchRef, String inventorySnapshot, List<String> caseKeys,
                             String numberingDigest, boolean confirmable) {
        public BranchLock { caseKeys=List.copyOf(caseKeys); }
    }
    public Map<State,Long> totals() {
        var result=new EnumMap<State,Long>(State.class);
        for(var s:State.values())result.put(s,changes.stream().filter(c->c.state()==s).count());
        return Collections.unmodifiableMap(result);
    }
    public String csv() {
        var out=new StringBuilder("batch_id,snapshot,kind,sheet,row,column,source_id,origin_key,parent_key,state,cause,target,value_digest,original_digest\n");
        for(var c:changes)out.append(batchId).append(',').append(sourceSnapshot).append(',').append(c.kind()).append(',')
                .append(c.location().sheet()).append(',').append(c.location().row()).append(",0,").append(c.sourceId()).append(',')
                .append(c.originKey()).append(',').append(Objects.toString(c.parentKey(),"")).append(',').append(c.state()).append(',')
                .append(String.join("|",c.causes())).append(",,").append(c.contentDigest()).append(",\n");
        for(var f:fields)out.append(batchId).append(',').append(sourceSnapshot).append(",FIELD,").append(f.location().sheet()).append(',')
                .append(f.location().row()).append(',').append(f.column()).append(',').append(f.sourceId()).append(",,,")
                .append(f.state()).append(',').append(f.cause()).append(',').append(f.target()).append(',')
                .append(Objects.toString(f.valueDigest(),"")).append(',').append(Objects.toString(f.originalDigest(),"")).append('\n');
        return out.toString();
    }
    public String manifestCsv() {
        return "batch_id,snapshot,h12_plan_id,ledger_snapshot,responsible_ref,planned_at,mode\n"+
                batchId+","+sourceSnapshot+","+h12PlanId+","+ledgerSnapshot+","+responsibleRef+","+plannedAt+",DRY_RUN\n";
    }
    public static String originKey(String namespaceRef, Kind kind, String sourceId) {
        requireHash(namespaceRef);requireHash(sourceId);
        return hash("H2A-origin-1\0"+namespaceRef+"\0"+kind+"\0"+sourceId);
    }
}
