package com.ffdl.webjudicial.historico.service;

import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalActionReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.BranchCatalog;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.3: alcance caso, cardinalidad muchas fichas por caso solo con evidencia independiente. */
public final class HistoricalActionPlanner {
    private final HistoricalWorkbookReader reader;
    private final HistoricalEvidence evidence;
    public HistoricalActionPlanner(HistoricalWorkbookReader reader){this.reader=reader;this.evidence=new HistoricalEvidence(reader);}
    public HistoricalActionReport plan(XSSFWorkbook wb,String namespace,HistoricalPlanReport h12,BranchCatalog catalog,String responsibleRef) {
        requireHash(responsibleRef);
        if(!h12.namespaceRef().equals(hash(namespace))||!h12.catalogSnapshot().equals(catalog.fingerprint()))throw new IllegalArgumentException("Origen/catalogo de actuaciones incompatible");
        var cases=new HashMap<String,HistoricalEvidence.Fields>();
        for(var c:h12.reconciliation().cases()) {
            Sheet s=wb.getSheetAt(c.location().sheet()-1);
            var header=reader.findHeader(s,Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),c.location().sheet()-1);
            if(header!=null)cases.put(c.sourceId(),evidence.summary(s.getRow(c.location().row()-1),s.getRow(header.row())));
        }
        var links=new ArrayList<SheetLink>();var caseBySheet=new HashMap<Integer,String>();
        var actionHeaders=new HashMap<Integer,HistoricalWorkbookReader.Header>();
        for(var s:h12.reconciliation().sheets()) {
            Sheet sheet=wb.getSheetAt(s.location().sheet()-1);
            var header=reader.findHeader(sheet,Set.of("date","description"),new ArrayList<>(),s.location().sheet()-1);
            if(header!=null)actionHeaders.put(s.location().sheet(),header);
            String owner=s.caseSourceId(),cause=s.reason();
            if(owner==null) {
                var ids=evidence.ficha(sheet);
                var candidates=cases.entrySet().stream().filter(c->matches(ids,c.getValue(),catalog))
                        .filter(c->!identityError(h12,c.getKey(),s.location().sheet())).map(Map.Entry::getKey).toList();
                if(candidates.size()==1){owner=candidates.getFirst();cause="VERIFIED_CASE_SCOPE_IDENTIFIERS";}
            }
            if(owner!=null&&!cases.containsKey(owner))throw new IllegalArgumentException("Caso de actuacion desconocido");
            links.add(new SheetLink(s.sourceId(),s.location(),owner,cause));if(owner!=null)caseBySheet.put(s.location().sheet(),owner);
        }
        var actions=new ArrayList<Action>();var origins=new HashSet<String>();
        for(var a:h12.reconciliation().actions()) {
            if(!origins.add(a.sourceId()))throw new IllegalArgumentException("Origen de actuacion duplicado");
            int sheet=a.location().sheet();var header=actionHeaders.get(sheet);
            Row row=wb.getSheetAt(sheet-1).getRow(a.location().row()-1);
            Cell date=header==null||row==null?null:row.getCell(header.columns().get("date"));
            Cell desc=header==null||row==null?null:row.getCell(header.columns().get("description"));
            String rawDate=raw(date),description=desc!=null&&desc.getCellType()==CellType.STRING?desc.getStringCellValue():null;
            var parsed=reader.parseDate(date,wb.isDate1904());String owner=caseBySheet.get(sheet);
            boolean usable=a.disposition()==ReconciliationReport.Disposition.VALID||a.disposition()==ReconciliationReport.Disposition.PENDING&&a.reason().equals("ASSOCIATION_REQUIRES_REVIEW");
            State state=a.disposition()==ReconciliationReport.Disposition.DISCARDED?State.OMITTED:
                    usable&&owner!=null&&parsed!=null&&description!=null&&!description.isBlank()?State.ASSOCIATED:State.PENDING;
            String cause=state==State.ASSOCIATED?"CASE_SCOPE_VERIFIED_AUTHOR_UNKNOWN":a.reason();
            String digest=hash("H2A.3-action\0"+Objects.toString(owner,"")+"\0"+Objects.toString(rawDate,"")+"\0"+Objects.toString(description,""));
            actions.add(new Action(a.sourceId(),a.location(),owner,parsed,rawDate,description,digest,null,responsibleRef,state,cause,List.of("HISTORICAL_AUTHOR_UNKNOWN")));
        }
        var counts=new HashMap<String,Integer>();
        for(var a:actions)if(a.state()==State.ASSOCIATED)counts.merge(a.caseSourceId()+"\0"+hash(a.date()+"\0"+a.description()),1,Integer::sum);
        var checked=actions.stream().map(a->{
            if(a.state()!=State.ASSOCIATED||counts.get(a.caseSourceId()+"\0"+hash(a.date()+"\0"+a.description()))<2)return a;
            return new Action(a.sourceId(),a.location(),a.caseSourceId(),a.date(),a.originalDate(),a.description(),a.contentDigest(),null,a.importResponsibleRef(),a.state(),a.cause(),
                    List.of("HISTORICAL_AUTHOR_UNKNOWN","POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW"));
        }).toList();
        return new HistoricalActionReport(checked,links);
    }
    private boolean matches(HistoricalEvidence.Fields sheet,HistoricalEvidence.Fields owner,BranchCatalog catalog) {
        if(!sheet.invalid().isEmpty()||!owner.invalid().isEmpty())return false;
        String branch=catalog.resolve(sheet.get("BRANCH"));if(branch==null||!branch.equals(catalog.resolve(owner.get("BRANCH"))))return false;
        boolean identity=false;
        for(String key:List.of("EXPEDIENTE","PROCESO","CORRELATIVO")) {
            String a=sheet.get(key),b=owner.get(key);if(!a.isBlank()&&!b.isBlank()&&!a.equals(b))return false;
            if(!key.equals("CORRELATIVO")&&!a.isBlank()&&a.equals(b))identity=true;
        }
        return identity;
    }
    private boolean identityError(HistoricalPlanReport plan,String source,int sheet) {
        if(plan.numbers().stream().anyMatch(n->n.sourceId().equals(source)&&n.state().equals("CONFLICT")))return true;
        Location loc=plan.reconciliation().cases().stream().filter(c->c.sourceId().equals(source)).findFirst().orElseThrow().location();
        return plan.reconciliation().incidents().stream().anyMatch(i->i.severity()==HistoricalReport.Severity.ERROR&&(i.location().equals(loc)||i.location().sheet()==sheet)&&
                (i.cause().contains("IDENTIFIER")||i.cause().contains("REFERENCE")||i.cause().equals("DUPLICATE_CASE")||i.cause().equals("MULTIPLE_CASES_FOR_SHEET")));
    }
    private String raw(Cell c) {
        if(c==null)return null;
        return switch(c.getCellType()){case STRING->c.getStringCellValue();case NUMERIC->((XSSFCell)c).getRawValue();default->null;};
    }
}
