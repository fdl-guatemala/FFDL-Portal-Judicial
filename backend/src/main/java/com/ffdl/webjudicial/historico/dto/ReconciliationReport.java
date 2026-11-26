package com.ffdl.webjudicial.historico.dto;

import java.util.List;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Severity;

/** Reporte compartible sin nombres, identificadores judiciales, fechas ni descripciones. */
public record ReconciliationReport(String snapshot, List<CaseRef> cases, List<SheetResult> sheets,
        List<ActionResult> actions, List<Incident> incidents, List<ManualPlan> manualPlans,
        int datedRows, int nativeDatedRows) {
    public ReconciliationReport {
        cases=List.copyOf(cases); sheets=List.copyOf(sheets); actions=List.copyOf(actions);
        incidents=List.copyOf(incidents); manualPlans=List.copyOf(manualPlans);
    }
    public enum Disposition { VALID, PENDING, DISCARDED }
    public enum Impact { BLOCKER, REVIEW, INFORMATION }
    public enum Link { H1_REFERENCE, VERIFIED_IDENTIFIERS, PENDING, MANUAL_VERIFIED }
    public record CaseRef(String sourceId, Location location) {}
    public record SheetResult(String sourceId, Location location, Link link, String caseSourceId,
                              List<String> candidates, String reason) {
        public SheetResult { candidates=List.copyOf(candidates); }
    }
    public record ActionResult(String sourceId, Location location, Disposition disposition,
                               String reason, boolean hasValidDate, String caseSourceId) {}
    public record Incident(String sourceId, Location location, Severity severity, Impact impact, String cause) {}
    /** Propuesta local; jamás altera H1, vínculos efectivos, casos ni acciones. */
    public record ManualMapping(String snapshot, String sheetSourceId, String caseSourceId) {
        public ManualMapping {
            for(String value:new String[]{snapshot,sheetSourceId,caseSourceId})
                if(value==null||!value.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Correspondencia requiere identificadores SHA-256 válidos");
        }
    }
    public record ManualPlan(ManualMapping mapping, boolean structurallyValid, String reason) {}
    public long validActions(){return actions.stream().filter(a->a.disposition()==Disposition.VALID).count();}
    public long pendingActions(){return actions.stream().filter(a->a.disposition()==Disposition.PENDING).count();}
    public long discardedActions(){return actions.stream().filter(a->a.disposition()==Disposition.DISCARDED).count();}
    public String manualTemplateCsv() {
        var out=new StringBuilder("snapshot,sheet_source_id,case_source_id\n");
        for(var sheet:sheets)if(sheet.link()==Link.PENDING)out.append(snapshot).append(',').append(sheet.sourceId()).append(",\n");
        return out.toString();
    }
    /** CSV deliberadamente limitado a coordenadas, hashes y códigos controlados. */
    public String csv() {
        var out=new StringBuilder("kind,sheet,row,source_id,status,cause,case_source_id,snapshot\n");
        for(var c:cases)line(out,"CASE",c.location(),c.sourceId(),"RECOGNIZED","","");
        for(var s:sheets)line(out,"SHEET",s.location(),s.sourceId(),s.link().name(),s.reason(),s.caseSourceId());
        for(var a:actions)line(out,"ACTION",a.location(),a.sourceId(),a.disposition().name(),a.reason(),a.caseSourceId());
        for(var i:incidents)line(out,"INCIDENT",i.location(),i.sourceId(),i.severity()+"/"+i.impact(),i.cause(),"");
        for(var p:manualPlans) {
            var sheet=sheets.stream().filter(s->s.sourceId().equals(p.mapping().sheetSourceId())).findFirst();
            line(out,"MANUAL_PLAN",sheet.map(SheetResult::location).orElse(new Location(0,0)),p.mapping().sheetSourceId(),
                    p.structurallyValid()?"PLAN_ONLY":"REJECTED_PLAN",p.reason(),p.mapping().caseSourceId());
        }
        return out.toString();
    }
    private void line(StringBuilder out,String kind,Location loc,String source,String status,String cause,String caseId) {
        out.append(kind).append(',').append(loc.sheet()).append(',').append(loc.row()).append(',').append(source)
                .append(',').append(status).append(',').append(cause).append(',').append(caseId==null?"":caseId).append(',').append(snapshot).append('\n');
    }
}
