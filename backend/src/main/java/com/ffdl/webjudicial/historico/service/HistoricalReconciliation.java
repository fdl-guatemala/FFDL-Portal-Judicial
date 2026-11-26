package com.ffdl.webjudicial.historico.service;

import java.io.ByteArrayInputStream;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ffdl.webjudicial.historico.dto.HistoricalReport;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.*;
import com.ffdl.webjudicial.historico.dto.ReconciliationReport;
import com.ffdl.webjudicial.historico.dto.ReconciliationReport.*;

/** Conciliación H1.1: solo lectura, no modifica el reporte H1 ni aplica planes manuales. */
public final class HistoricalReconciliation {
    private final HistoricalWorkbookReader reader;
    public HistoricalReconciliation(HistoricalWorkbookReader reader){this.reader=reader;}
    public static List<ManualMapping> parseManualCsv(String csv) {
        String[] lines=csv.split("\\R");
        if(lines.length==0||!lines[0].equals("snapshot,sheet_source_id,case_source_id")||lines.length>10001)
            throw new IllegalArgumentException("Formato de plan manual inválido");
        var mappings=new ArrayList<ManualMapping>();
        for(int i=1;i<lines.length;i++) {
            if(lines[i].isBlank())continue;
            String[] fields=lines[i].split(",",-1);
            if(fields.length!=3)throw new IllegalArgumentException("Fila de plan manual inválida");
            mappings.add(new ManualMapping(fields[0].strip(),fields[1].strip(),fields[2].strip()));
        }
        return List.copyOf(mappings);
    }
    public ReconciliationReport reconcile(byte[] bytes,String namespace,List<ManualMapping> mappings) {
        HistoricalReport baseline=reader.read(bytes,namespace);
        if (rejected(baseline)) return reconcile(null, namespace, mappings, baseline);
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            return reconcile(wb, namespace, mappings, baseline);
        } catch(Exception e) { return failed(baseline); }
    }

    ReconciliationReport reconcile(XSSFWorkbook wb,String namespace,List<ManualMapping> mappings,HistoricalReport baseline) {
        var cases=baseline.cases().stream().map(c->new CaseRef(c.sourceId(),c.location())).toList();
        var sheets=new ArrayList<SheetResult>(); var actions=new ArrayList<ActionResult>();
        var incidents=new ArrayList<Incident>(); var plans=new ArrayList<ManualPlan>();
        // No reabrir un archivo rechazado por límites o estructura en H1.
        if(rejected(baseline)) {
            for(var i:baseline.issues())incidents.add(new Incident(baseline.snapshot(),i.location(),i.severity(),Impact.BLOCKER,i.code()));
            for(var m:mappings)plans.add(new ManualPlan(m,false,"WORKBOOK_REJECTED"));
            return new ReconciliationReport(baseline.snapshot(),cases,sheets,actions,incidents,plans,0,0);
        }
        int dated=0,nativeDated=0;
        for(var i:baseline.issues()) {
            String origin=i.location().sheet()==0?baseline.snapshot():reader.origin(namespace,wb,i.location().sheet()-1,Math.max(0,i.location().row()-1));
            incidents.add(new Incident(origin,i.location(),i.severity(),impact(i.code(),i.severity()),i.code()));
        }
        var headers=new TreeMap<Integer,HistoricalWorkbookReader.Header>();
        var identities=new HashMap<Integer,Map<String,String>>();
        for(int s=0;s<wb.getNumberOfSheets();s++) {
            if(reader.findHeader(wb.getSheetAt(s),Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),s)!=null)continue;
            var h=reader.findHeader(wb.getSheetAt(s),Set.of("date","description"),new ArrayList<>(),s);
            if(h!=null){headers.put(s,h);identities.put(s,metadata(wb.getSheetAt(s)));}
        }
        var links=new HashMap<Integer,HistoricalReport.Case>();
        for(var c:baseline.cases())if(c.linkedSheet()!=null)links.put(c.linkedSheet()-1,c);
        var candidates=new HashMap<Integer,List<HistoricalReport.Case>>();
        for(int s:headers.keySet()) {
            var identity=identities.get(s);
            candidates.put(s,baseline.cases().stream().filter(c->matches(identity,c)&&!conflicts(identity,c)).toList());
        }
        // Propuestas automáticas solo si son únicas en ambos sentidos y no hay errores H1 de asociación.
        for(int s:headers.keySet())if(!links.containsKey(s)) {
            var options=candidates.get(s);
            if(options.size()!=1)continue;
            var candidate=options.getFirst();
            boolean claimed=links.values().stream().anyMatch(c->c.sourceId().equals(candidate.sourceId()));
            long claims=candidates.values().stream().filter(v->v.stream().anyMatch(c->c.sourceId().equals(candidate.sourceId()))).count();
            boolean blocked=baseline.issues().stream().anyMatch(i->i.severity()==Severity.ERROR&&
                    (i.location().equals(candidate.location())||i.location().sheet()==s+1));
            if(!claimed&&claims==1&&!blocked)links.put(s,candidate);
        }
        for(var entry:headers.entrySet()) {
            int s=entry.getKey();var h=entry.getValue();var linked=links.get(s);
            String source=reader.origin(namespace,wb,s,h.row());
            boolean original=linked!=null&&Objects.equals(linked.linkedSheet(),s+1);
            String reason=linked!=null?(original?"DIRECT_REFERENCE":"UNIQUE_SCOPED_IDENTIFIER"):
                    candidates.get(s).isEmpty()?unmatchedReason(identities.get(s)):"AMBIGUOUS_OR_BLOCKED_MATCH";
            sheets.add(new SheetResult(source,new Location(s+1,h.row()+1),linked==null?Link.PENDING:original?Link.H1_REFERENCE:Link.VERIFIED_IDENTIFIERS,
                    linked==null?null:linked.sourceId(),candidates.get(s).stream().map(HistoricalReport.Case::sourceId).toList(),reason));
            Sheet sheet=wb.getSheetAt(s);
            for(int r=h.row()+1;r<=sheet.getLastRowNum();r++) {
                Row row=sheet.getRow(r);if(row==null)continue;
                Cell date=row.getCell(h.columns().get("date")),description=row.getCell(h.columns().get("description"));
                if(reader.blank(date)&&reader.blank(description))continue;
                boolean validDate=reader.parseDate(date,wb.isDate1904())!=null;
                if(validDate)dated++;
                if(validDate&&date.getCellType()==CellType.NUMERIC)nativeDated++;
                boolean formula=(date!=null&&date.getCellType()==CellType.FORMULA)||(description!=null&&description.getCellType()==CellType.FORMULA);
                Disposition state;String cause;
                if(formula){state=Disposition.PENDING;cause="FORMULA_REQUIRES_REVIEW";}
                else if(reader.text(description).isBlank()){state=Disposition.DISCARDED;cause="MISSING_DESCRIPTION";}
                else if(!validDate){state=Disposition.PENDING;cause="DATE_REQUIRES_REVIEW";}
                else if(linked==null){state=Disposition.PENDING;cause="ASSOCIATION_REQUIRES_REVIEW";}
                else {state=Disposition.VALID;cause="VALID_INTERNAL_ASSOCIATION";}
                actions.add(new ActionResult(reader.origin(namespace,wb,s,r),new Location(s+1,r+1),state,cause,validDate,linked==null?null:linked.sourceId()));
            }
        }
        for(var m:mappings) {
            var target=sheets.stream().filter(s->s.sourceId().equals(m.sheetSourceId())).findFirst();
            var owner=baseline.cases().stream().filter(c->c.sourceId().equals(m.caseSourceId())).findFirst();
            String reason="PLAN_ONLY_REQUIRES_HUMAN_VERIFICATION";
            if(!baseline.snapshot().equals(m.snapshot()))reason="STALE_SNAPSHOT";
            else if(target.isEmpty()||owner.isEmpty())reason="UNKNOWN_ORIGIN";
            else if(mappings.stream().filter(x->Objects.equals(x.sheetSourceId(),m.sheetSourceId())||Objects.equals(x.caseSourceId(),m.caseSourceId())).count()>1)reason="DUPLICATE_MANUAL_ASSIGNMENT";
            else if(target.get().link()!=Link.PENDING||links.values().stream().anyMatch(c->c.sourceId().equals(m.caseSourceId())))reason="ALREADY_ASSIGNED";
            else if(conflicts(identities.get(target.get().location().sheet()-1),owner.get()))reason="IDENTIFIER_CONFLICT";
            plans.add(new ManualPlan(m,reason.equals("PLAN_ONLY_REQUIRES_HUMAN_VERIFICATION"),reason));
        }
        return new ReconciliationReport(baseline.snapshot(),cases,sheets,actions,incidents,plans,dated,nativeDated);
    }

    private boolean rejected(HistoricalReport baseline) {
        return baseline.issues().stream().anyMatch(i->i.location().sheet()==0&&i.severity()==Severity.ERROR);
    }

    private ReconciliationReport failed(HistoricalReport baseline) {
        return new ReconciliationReport(baseline.snapshot(),List.of(),List.of(),List.of(),List.of(
                new Incident(baseline.snapshot(),new Location(0,0),Severity.ERROR,Impact.BLOCKER,"RECONCILIATION_FAILED")),List.of(),0,0);
    }
    private Map<String,String> metadata(Sheet sheet) {
        var ids=new HashMap<String,String>();
        for(int r=0;r<Math.min(4,sheet.getLastRowNum());r++) {
            Row row=sheet.getRow(r),values=sheet.getRow(r+1);if(row==null||values==null)continue;
            for(Cell label:row) {
                String key=reader.normalize(reader.text(label));
                String canonical=switch(key){case "sucursal"->"branch";case "correlativo","correlativofisico"->"correlativo";
                    case "nodeexpediente","noexpediente"->"expediente";case "nodeproceso","noproceso"->"proceso";default->null;};
                if(canonical!=null) {
                    Cell cell=values.getCell(label.getColumnIndex());String value=reader.identifier(cell);
                    if(!reader.blank(cell)&&value.isEmpty())ids.put("unverifiable","true");
                    String old=ids.putIfAbsent(canonical,value);
                    if(old!=null&&!old.equals(value))ids.put("unverifiable","true");
                }
            }
        }
        return ids;
    }
    private boolean matches(Map<String,String> ids,HistoricalReport.Case c) {
        // Mismo tipo y ámbito explícito. Nunca proceso=expediente ni nombres.
        if(ids.containsKey("unverifiable")||!equalNonempty(ids.get("branch"),c.branch()))return false;
        return equalNonempty(ids.get("correlativo"),c.correlativo())||equalNonempty(ids.get("expediente"),c.expediente())||equalNonempty(ids.get("proceso"),c.proceso());
    }
    private boolean conflicts(Map<String,String> ids,HistoricalReport.Case c) {
        if(ids.containsKey("unverifiable"))return true;
        Map<String,String> values=Map.of("branch",c.branch(),"correlativo",c.correlativo(),"expediente",c.expediente(),"proceso",c.proceso());
        return values.entrySet().stream().anyMatch(e->ids.containsKey(e.getKey())&&!ids.get(e.getKey()).isBlank()&&!e.getValue().isBlank()&&!ids.get(e.getKey()).equals(e.getValue()));
    }
    private boolean equalNonempty(String a,String b){return a!=null&&!a.isBlank()&&a.equals(b);}
    private String unmatchedReason(Map<String,String> ids) {
        if(ids.containsKey("unverifiable"))return "UNVERIFIABLE_FICHA_IDENTIFIER";
        if(ids.getOrDefault("branch", "").isBlank())return "FICHA_SCOPE_MISSING";
        if(List.of("correlativo","expediente","proceso").stream().allMatch(k->ids.getOrDefault(k,"").isBlank()))return "FICHA_IDENTIFIER_MISSING";
        return "NO_SAME_TYPE_IDENTIFIER_MATCH";
    }
    private Impact impact(String code,Severity severity) {
        if(severity==Severity.ERROR)return Impact.BLOCKER;
        return switch(code){case "MACROS_NOT_EXECUTED","SUMMARY_ROW_WITHOUT_CASE_EVIDENCE"->Impact.INFORMATION;
            case "DATABASE_IDENTITY_UNRESOLVED","AUTHOR_AND_ACTION_SCOPE_UNRESOLVED"->Impact.BLOCKER;default->Impact.REVIEW;};
    }
}
