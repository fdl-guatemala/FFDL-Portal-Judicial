package com.ffdl.webjudicial.historico.dto;

import java.time.LocalDate;
import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;

/** Datos originales sensibles solo en memoria; csv() exporta referencias, nunca fechas/descripciones. */
public record HistoricalActionReport(List<Action> actions,List<SheetLink> sheets) {
    public HistoricalActionReport {actions=List.copyOf(actions);sheets=List.copyOf(sheets);}
    public enum State { ASSOCIATED, PENDING, OMITTED }
    public record SheetLink(String sourceId,Location location,String caseSourceId,String cause) {}
    public record Action(String sourceId,Location location,String caseSourceId,LocalDate date,
                         String originalDate,String description,String contentDigest,String historicalAuthorRef,
                         String importResponsibleRef,State state,String cause,List<String> reviewCauses) {
        public Action {reviewCauses=List.copyOf(reviewCauses);}
        public String scope(){return "CASE";}
        public Integer demandadoId(){return null;}
        public String origin(){return "HISTORICAL_WORKBOOK_ROW";}
        @Override public String toString(){return "HistoricalAction[redacted]";}
    }
    public static HistoricalActionReport empty(){return new HistoricalActionReport(List.of(),List.of());}
    public long associated(){return actions.stream().filter(a->a.state()==State.ASSOCIATED).count();}
    public long pending(){return actions.stream().filter(a->a.state()==State.PENDING).count();}
    /** Un historial por caso. Dos origenes distintos con texto igual no se fusionan por suposicion. */
    public Map<String,List<Action>> histories() {
        var result=new TreeMap<String,List<Action>>();
        for(var a:actions)if(a.state()==State.ASSOCIATED)result.computeIfAbsent(a.caseSourceId(),k->new ArrayList<>()).add(a);
        result.replaceAll((k,v)->v.stream().sorted(Comparator.comparing(Action::date).thenComparing(Action::sourceId)).toList());
        return Collections.unmodifiableMap(result);
    }
    @Override public String toString(){return "HistoricalActionReport[count="+actions.size()+",associated="+associated()+"]";}
    public String csv(String snapshot) {
        var out=new StringBuilder("snapshot,kind,sheet,row,source_id,case_source_id,scope,demandado_id,state,cause,historical_author_state,import_responsible_ref,origin,content_digest,review_causes\n");
        for(var s:sheets)out.append(snapshot).append(",SHEET,").append(s.location().sheet()).append(',').append(s.location().row()).append(',').append(s.sourceId()).append(',')
                .append(Objects.toString(s.caseSourceId(),"")).append(",CASE,,").append(s.caseSourceId()==null?"PENDING":"ASSOCIATED").append(',').append(s.cause()).append(",,,,,\n");
        for(var a:actions)out.append(snapshot).append(",ACTION,").append(a.location().sheet()).append(',').append(a.location().row()).append(',').append(a.sourceId()).append(',')
                .append(Objects.toString(a.caseSourceId(),"")).append(",CASE,,").append(a.state()).append(',').append(a.cause()).append(',').append(a.historicalAuthorRef()==null?"UNKNOWN":"VERIFIED")
                .append(',').append(a.importResponsibleRef()).append(',').append(a.origin()).append(',').append(a.contentDigest()).append(',').append(String.join("|",a.reviewCauses())).append('\n');
        return out.toString();
    }
}
