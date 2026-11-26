package com.ffdl.webjudicial.historico.service;

import java.util.*;
import org.apache.poi.ss.usermodel.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchInputs.Ledger;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.Inventory;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.6. Evalua calidad y requisitos de persistencia; READY nunca habilita escrituras. */
public final class HistoricalEligibilityPlanner {
    private static final Map<String,String> CATALOGS=Map.of("juzgados","juzgado","tipos_juicio","tipodejuicio","tipos_garantia","tipodegarantia","oficiales","oficial");
    public static final Map<String,String> FLAGS=Map.of("demanda_presentada","demandapresentada","con_lugar","conlugar","oficios_entregados_juzgado","oficiosentregadosporjuzgado","oficios_bancos_presentados","oficiosdebancospresentado","oficio_salario_presentado","oficiodesalariopresentado","cancelado","cancelado","desistido","desistido","transaccion","transaccion","archivado","archivado");
    private final HistoricalWorkbookReader reader;
    public HistoricalEligibilityPlanner(HistoricalWorkbookReader reader){this.reader=reader;}
    public Assessment assess(HistoricalPlanReport plan,String id,Location location,Row row,Map<String,Integer> columns,Set<String> duplicates,
            HistoricalDistributionReport.CaseDistribution distribution,HistoricalFeasibilityReport.CaseAssessment feasibility,
            List<Field> fields,HistoricalActionReport actions,Inventory inventory,Ledger ledger,String responsible,HistoricalEligibilityInputs inputs) {
        var source=new TreeSet<String>();var pending=new TreeSet<String>();var technical=new TreeSet<String>();var info=new TreeSet<String>();
        var decisions=new ArrayList<CatalogDecision>();
        var number=plan.numbers().stream().filter(n->n.sourceId().equals(id)).findFirst();
        if(number.isEmpty()||number.get().branchRef()==null||number.get().state().equals("CONFLICT"))technical.add("BRANCH_OR_NUMBERING_CONFLICT");
        if(number.isEmpty()||!number.get().inventoryCovered()||inventory==null)pending.add("BRANCH_OCCUPANCY_NOT_VERIFIED");
        boolean originalIdentity=!reader.identifier(cell(row,columns,"nodeexpediente")).isEmpty()||!reader.identifier(cell(row,columns,"nodeproceso")).isEmpty()
                ||number.isPresent()&&number.get().historicalState().equals("VALID")
                ||plan.formulas().stream().anyMatch(f->f.sourceId().equals(id)&&f.state().equals("RECOVERED_DRY_RUN"));
        if(!originalIdentity)source.add("NO_VERIFIABLE_ORIGINAL_CASE_IDENTITY");
        if(plan.formulas().stream().anyMatch(f->f.sourceId().equals(id)&&!f.state().equals("RECOVERED_DRY_RUN")))source.add("EXPEDIENTE_FORMULA_REQUIRES_REVIEW");
        if(feasibility.credit().state().equals("REVIEW"))source.add(feasibility.credit().cause());
        if(feasibility.historicalUpdated().state().equals("REVIEW"))source.add(feasibility.historicalUpdated().cause());
        else if(feasibility.historicalUpdated().originalFormula()!=null)info.add("OPTIONAL_HISTORICAL_DATE_NULL_FORMULA_PRESERVED");
        for(var f:fields)if(f.sourceId().equals(id)) {
            if(f.target().equals("NONE.mora_total_diagnostic")&&f.state()==FieldState.REVIEW)source.add(f.cause());
            if(f.state()==FieldState.BLOCKED)source.add(f.target()+":"+f.cause());
            if(f.state()==FieldState.REVIEW&&f.cause().equals("FORMULA_NOT_EVALUATED")&&Set.of("casos.fecha_traslado_juridico","casos.fecha_presentacion_demanda","casos.no_proceso").contains(f.target()))source.add(f.target()+":FORMULA_NOT_EVALUATED");
        }
        for(var incident:plan.reconciliation().incidents())if(incident.location().equals(location)&&incident.severity()==HistoricalReport.Severity.ERROR&&!incident.cause().equals("IDENTIFIER_TYPE_AMBIGUOUS")) {
            boolean onlyOptionalDate=feasibility.historicalUpdated().originalFormula()!=null&&reader.blank(cell(row,columns,"ultimagestion"))&&Set.of("REFERENCE_UNSUPPORTED","REFERENCE_TARGET_INVALID","REFERENCE_TARGET_EMPTY").contains(incident.cause());
            if(onlyOptionalDate)info.add("OPTIONAL_DATE_REFERENCE_PRESERVED_"+incident.cause());else source.add("H1_"+incident.cause());
        }
        for(String cause:distribution.causes())if(!cause.equals("DRY_RUN_ONLY_CASE_TOTAL_AND_SOLIDARY_RESPONSIBILITY_PRESERVED"))source.add(cause);
        if(!distribution.parties().state().equals("CONFIRMED"))source.add("MEMBERSHIP_UNVERIFIED");
        boolean finance=distribution.state().equals("PROPOSED")&&!distribution.balances().isEmpty()&&distribution.balances().stream().allMatch(b->b.total()!=null);
        if(!finance&&distribution.state().equals("PROPOSED"))source.add("INDIVIDUAL_TOTAL_INCOMPLETE");
        var localActions=actions.actions().stream().filter(a->id.equals(a.caseSourceId())).toList();
        boolean actionIntegrity=localActions.stream().allMatch(a->a.state()==HistoricalActionReport.State.ASSOCIATED);
        if(!actionIntegrity)source.add("LOCAL_ACTIONS_PENDING_OR_OMITTED");
        if(!localActions.isEmpty())info.add("HISTORICAL_AUTHOR_UNKNOWN_NOT_REPLACED_BY_IMPORTER");
        if(actions.sheets().stream().noneMatch(s->id.equals(s.caseSourceId())))info.add("SUMMARY_CASE_WITHOUT_LINKED_SHEET");
        CatalogSnapshot snapshot=inputs.catalogs();CaseApproval approved=null;
        if(inputs.schema()!=null&&(snapshot==null||!inputs.schema().catalogFingerprint().equals(snapshot.fingerprint())))technical.add("SCHEMA_EVIDENCE_CHANGED_OR_NOT_BOUND_TO_CATALOG");
        if(snapshot==null)pending.add("DATABASE_CATALOG_SNAPSHOT_REQUIRED");
        else if(!snapshot.currentVerified())pending.add("DATABASE_CATALOG_SNAPSHOT_NOT_CURRENT");
        if(snapshot!=null&&number.isPresent()) {
            String branch=reader.text(cell(row,columns,"sucursal"));
            boolean verified=snapshot.rows("sucursales").entrySet().stream().anyMatch(b->
                    hash("postgresql:127.0.0.1:5433/webjudicial/public.sucursales/"+b.getKey()).equals(number.get().branchRef())&&reader.normalize(b.getValue()).equals(reader.normalize(branch)));
            if(!verified)pending.add("BRANCH_NOT_IN_DATABASE_SNAPSHOT");
        }
        if(inputs.approvals()!=null) {
            if(snapshot==null||!inputs.approvals().sourceSnapshot().equals(plan.snapshot())||!inputs.approvals().catalogFingerprint().equals(snapshot.fingerprint()))technical.add("APPROVAL_SOURCE_OR_CATALOG_CHANGED");
            else approved=inputs.approvals().cases().get(id);
        }
        var targets=new TreeMap<>(CATALOGS);
        for(var target:targets.entrySet()) {
            String kind=target.getKey(),key=target.getValue();Cell cell=cell(row,columns,key);String digest="";String state;Integer selected=null;var candidates=new ArrayList<Integer>();
            Integer requested=approved==null?null:approved.catalogIds().get(kind);
            if(duplicates.contains(key)){state="DUPLICATE_HEADER";source.add(kind+":DUPLICATE_HEADER");}
            else if(reader.blank(cell)) {
                state="ABSENT_NULL_ALLOWED";
                if(requested!=null){state="APPROVAL_INVENTS_ABSENT_REFERENCE";technical.add(kind+":"+state);}
            }else if(cell.getCellType()==CellType.FORMULA){state="SOURCE_FORMULA_REQUIRES_VERIFICATION";digest=hash(plan.snapshot()+"\0"+kind+"\0"+cell.getCellFormula());source.add(kind+":"+state);}
            else {
                String value=reader.text(cell);digest=hash(plan.snapshot()+"\0"+kind+"\0"+value);
                if(snapshot!=null)for(var candidate:snapshot.rows(kind).entrySet())if(reader.normalize(value).equals(reader.normalize(candidate.getValue())))candidates.add(candidate.getKey());
                if(requested!=null) {
                    if(snapshot==null||!snapshot.rows(kind).containsKey(requested)){state="APPROVED_ID_NOT_IN_DATABASE_SNAPSHOT";technical.add(kind+":"+state);}
                    else {state="VERIFIED_APPROVED_MAPPING";selected=requested;}
                }else {state=candidates.isEmpty()?"COUNTERPART_REQUIRED":candidates.size()==1?"EXACT_MATCH_PROPOSAL_NOT_APPROVED":"AMBIGUOUS_MATCH_REQUIRES_APPROVAL";pending.add(kind+":"+state);}
            }
            decisions.add(new CatalogDecision(kind,digest,state,selected,candidates.stream().sorted().toList()));
        }
        if(approved==null||approved.stateId()==null) {
            if(inputs.permitsNull("estado_id")&&!duplicates.contains("estado")&&reader.blank(cell(row,columns,"estado")))info.add("JUDICIAL_STATE_UNKNOWN_NULL_PRESERVED");
            else pending.add("JUDICIAL_STATE_DECISION_REQUIRED");
        }
        else if(snapshot==null||!snapshot.rows("estados").containsKey(approved.stateId()))technical.add("STATE_ID_NOT_IN_DATABASE_SNAPSHOT");
        else {
            Cell stateCell=cell(row,columns,"estado");
            if(!reader.blank(stateCell)&&(stateCell.getCellType()==CellType.FORMULA||!reader.normalize(reader.text(stateCell)).equals(reader.normalize(snapshot.rows("estados").get(approved.stateId())))))source.add("STATE_APPROVAL_CONTRADICTS_EXPLICIT_SOURCE");
        }
        for(var flag:new TreeMap<>(FLAGS).entrySet()) {
            Cell cell=cell(row,columns,flag.getValue());Boolean original=explicitBoolean(cell);
            boolean approvedRule=Set.of("demanda_presentada","cancelado","transaccion").contains(flag.getKey());
            if(approvedRule) {
                var mark=new HistoricalApprovedRules().mark(flag.getKey(),cell,columns.containsKey(flag.getValue())&&!duplicates.contains(flag.getValue()));
                original=mark.value();
                if(original!=null)info.add(flag.getKey()+":"+mark.cause());
            }
            if(duplicates.contains(flag.getValue()))source.add(flag.getKey()+":DUPLICATE_HEADER");
            if(approved==null||approved.flags().get(flag.getKey())==null) {
                // Solo un valor booleano inequívoco puede conservarse sin una nueva decision.
                if(original==null) {
                    if(Set.of("cancelado","transaccion").contains(flag.getKey())&&inputs.permitsNull(flag.getKey()))info.add(flag.getKey()+":UNKNOWN_NULL_PRESERVED_COMPATIBLE");
                    else pending.add(flag.getKey()+(Set.of("cancelado","transaccion").contains(flag.getKey())?":NULL_PRESERVED_CURRENT_MODEL_INCOMPATIBLE":":BOOLEAN_OR_ABSENCE_POLICY_REQUIRED"));
                }
            } else if(original!=null&&!original.equals(approved.flags().get(flag.getKey())))source.add(flag.getKey()+":APPROVAL_CONTRADICTS_EXPLICIT_SOURCE");
        }
        if(approved==null||!approved.noGroupEntityApproved()&&approved.existingGroupId()==null)pending.add("GROUP_RELATION_DECISION_REQUIRED");
        else if(approved.noGroupEntityApproved()&&approved.existingGroupId()!=null)technical.add("CONTRADICTORY_GROUP_DECISION");
        else if(approved.existingGroupId()!=null&&(snapshot==null||!snapshot.rows("grupos").containsKey(approved.existingGroupId())))technical.add("GROUP_ID_NOT_IN_DATABASE_SNAPSHOT");
        else if(approved.existingGroupId()!=null&&!snapshot.rows("grupos_sin_caso").containsKey(approved.existingGroupId()))pending.add("GROUP_OWNERSHIP_INVENTORY_REQUIRED");
        if(ledger==null)pending.add("IDEMPOTENCY_INVENTORY_MISSING");
        if(inputs.authenticatedActorRef()==null)pending.add("AUTHENTICATED_IMPORT_ACTOR_REQUIRED");
        else if(!inputs.authenticatedActorRef().equals(responsible))technical.add("IMPORT_ACTOR_MISMATCH");
        if(inputs.reviewedPersistenceContractRef()==null)pending.add("REVIEWED_PERSISTENCE_PROVENANCE_CONTRACT_REQUIRED");
        if(snapshot!=null&&inventory!=null&&!snapshot.capturedAt().equals(inventory.capturedAt()))technical.add("CATALOG_AND_OCCUPANCY_SNAPSHOTS_INCONSISTENT");
        Status status=!technical.isEmpty()?Status.BLOCKED_TECHNICAL:!source.isEmpty()?Status.REVIEW_SOURCE:!pending.isEmpty()?Status.VALIDATED_PENDING_PERSISTENCE:Status.READY;
        info.add("DRY_RUN_ONLY_WRITES_REMAIN_DISABLED");
        return new Assessment(id,location,status,source.isEmpty()?"VALIDATED":"REVIEW",decisions.stream().allMatch(d->d.state().equals("VERIFIED_APPROVED_MAPPING")||d.state().equals("ABSENT_NULL_ALLOWED"))?"RESOLVED":"PENDING",
                finance?"VALIDATED":"REVIEW",actionIntegrity?"VALIDATED":"REVIEW",pending.isEmpty()&&technical.isEmpty()?"VALIDATED":"PENDING",List.copyOf(source),List.copyOf(pending),List.copyOf(technical),List.copyOf(info),decisions);
    }
    private Cell cell(Row r,Map<String,Integer>c,String key){Integer index=c.get(key);return index==null?null:r.getCell(index);}
    private Boolean explicitBoolean(Cell c){if(reader.blank(c)||c.getCellType()==CellType.FORMULA)return null;if(c.getCellType()==CellType.BOOLEAN)return c.getBooleanCellValue();String v=reader.normalize(reader.text(c));return Set.of("si","v","true").contains(v)?Boolean.TRUE:Set.of("no","f","false").contains(v)?Boolean.FALSE:null;}
}
