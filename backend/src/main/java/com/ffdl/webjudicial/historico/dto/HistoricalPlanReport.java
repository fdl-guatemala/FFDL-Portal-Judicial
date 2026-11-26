package com.ffdl.webjudicial.historico.dto;

import java.util.List;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.Correction;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

/** Salida anonimizada. Los únicos números expuestos son propuestas nuevas, no valores históricos. */
public record HistoricalPlanReport(String snapshot,String namespaceRef,String catalogSnapshot,String inventorySnapshot,
        ReconciliationReport reconciliation,List<NumberDecision> numbers,List<FormulaDecision> formulas,
        List<CorrectionDecision> corrections) {
    public static final String RULE_VERSION="H1.2-1";
    public HistoricalPlanReport { numbers=List.copyOf(numbers);formulas=List.copyOf(formulas);corrections=List.copyOf(corrections); }
    public record NumberDecision(String sourceId,Location location,int column,String branchRef,String historicalDigest,String historicalState,
                                 String state,String cause,Integer proposed,boolean inventoryCovered) {}
    public record FormulaDecision(String sourceId,Location location,int column,String state,String cause,
                                  String candidateDigest,Location target) {}
    public record CorrectionDecision(Correction correction,Location location,boolean accepted,String cause) {}
    public String planId(){return hash(RULE_VERSION+snapshot+namespaceRef+catalogSnapshot+inventorySnapshot+numbers+formulas+corrections+reconciliation.sheets());}
    public String correctionTemplateCsv() {
        var out=new StringBuilder("snapshot,catalog_snapshot,sheet_source_id,case_source_id,branch_ref,identity_type,identity_digest\n");
        for(var s:reconciliation.sheets())if(s.link()==ReconciliationReport.Link.PENDING)
            out.append(snapshot).append(',').append(catalogSnapshot).append(',').append(s.sourceId()).append(",,,,\n");
        return out.toString();
    }
    public String csv() {
        String id=planId();
        var out=new StringBuilder("kind,sheet,row,column,source_id,state,cause,proposed,branch_ref,related_source_id,snapshot,catalog_snapshot,inventory_snapshot,rule_version,plan_id,severity\n");
        for(var c:reconciliation.cases())line(out,id,"CASE",c.location(),0,c.sourceId(),"RECOGNIZED","",null,null,null);
        for(var s:reconciliation.sheets())line(out,id,"SHEET",s.location(),0,s.sourceId(),s.link().name(),s.reason(),null,null,s.caseSourceId());
        for(var a:reconciliation.actions())line(out,id,"ACTION",a.location(),0,a.sourceId(),a.disposition().name(),a.reason(),null,null,a.caseSourceId());
        for(var i:reconciliation.incidents())line(out,id,"H1_INCIDENT",i.location(),0,i.sourceId(),i.severity()+"/"+i.impact(),i.cause(),null,null,null);
        for(var n:numbers)line(out,id,"NUMBER",n.location(),n.column(),n.sourceId(),n.state(),n.historicalState()+"_"+n.cause(),n.proposed(),n.branchRef(),n.historicalDigest());
        for(var f:formulas)line(out,id,"FORMULA",f.location(),f.column(),f.sourceId(),f.state(),f.cause(),null,null,f.candidateDigest());
        for(var c:corrections)line(out,id,"CORRECTION",c.location(),0,c.correction().sheetSourceId(),c.accepted()?"ACCEPTED_DRY_RUN":"REJECTED",c.cause(),null,c.correction().branchRef(),c.correction().caseSourceId());
        return out.toString();
    }
    private void line(StringBuilder out,String id,String kind,Location loc,int col,String source,String state,String cause,Integer proposed,String branch,String related) {
        out.append(kind).append(',').append(loc.sheet()).append(',').append(loc.row()).append(',').append(col).append(',').append(source)
           .append(',').append(state).append(',').append(cause).append(',').append(proposed==null?"":proposed).append(',').append(branch==null?"":branch)
           .append(',').append(related==null?"":related).append(',').append(snapshot).append(',').append(catalogSnapshot).append(',').append(inventorySnapshot)
           .append(',').append(RULE_VERSION).append(',').append(id).append(',').append(severity(kind,state)).append('\n');
    }
    private String severity(String kind,String state) {
        if(kind.equals("H1_INCIDENT"))return state.split("/")[0];
        if(state.equals("CONFLICT")||state.equals("REJECTED"))return "ERROR";
        if(state.equals("REVIEW")||state.equals("PROPOSED")||state.equals("PENDING")||state.equals("DISCARDED"))return "WARNING";
        return "INFO";
    }
}
