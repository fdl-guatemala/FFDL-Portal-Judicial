package com.ffdl.webjudicial.historico.dto;

import java.time.LocalDate;
import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;

/** H2A.4: claves de origen son referencias tecnicas, nunca IDs personales o numericos PostgreSQL inventados. */
public record HistoricalFeasibilityReport(List<CaseAssessment> cases) {
    public HistoricalFeasibilityReport {cases=List.copyOf(cases);}
    public record OptionalValue(String state,String cause,String valueDigest,String value) {
        @Override public String toString(){return "OptionalHistoricalCredit[redacted]";}
    }
    public record HistoricalDate(String state,String cause,LocalDate value,String originalFormula) {
        public HistoricalDate(String state,String cause,LocalDate value){this(state,cause,value,null);}
        @Override public String toString(){return "HistoricalDate[redacted]";}
    }
    public record CaseAssessment(String sourceId,Location location,String caseOriginKey,Integer generatedCaseId,
            String idGeneration,OptionalValue credit,HistoricalDate historicalUpdated,String membershipState,
            Integer verifiedPersonCount,String personIdGeneration,String groupState,List<String> availableCaseBases,
            List<String> sourceBaseProblems,List<String> neededIndividualBases,boolean individualBalanceCalculable) {
        public CaseAssessment {availableCaseBases=List.copyOf(availableCaseBases);sourceBaseProblems=List.copyOf(sourceBaseProblems);neededIndividualBases=List.copyOf(neededIndividualBases);}
    }
    public static HistoricalFeasibilityReport empty(){return new HistoricalFeasibilityReport(List.of());}
    public long identifiedPeople(){return cases.stream().filter(c->c.verifiedPersonCount()!=null).mapToLong(c->c.verifiedPersonCount()).sum();}
    public long calculableBalances(){return cases.stream().filter(CaseAssessment::individualBalanceCalculable).count();}
    public String csv(String snapshot) {
        var out=new StringBuilder("snapshot,sheet,row,source_id,case_origin_key,case_id,id_generation,credit_state,credit_cause,credit_digest,historical_updated_state,historical_updated_cause,historical_updated_digest,membership_state,verified_person_count,person_id_generation,group_state,available_case_bases,source_base_problems,needed_individual_bases,balance_calculable\n");
        for(var c:cases)out.append(snapshot).append(',').append(c.location().sheet()).append(',').append(c.location().row()).append(',').append(c.sourceId()).append(',')
                .append(c.caseOriginKey()).append(",,").append(c.idGeneration()).append(',').append(c.credit().state()).append(',').append(c.credit().cause()).append(',')
                .append(Objects.toString(c.credit().valueDigest(),"")).append(',').append(c.historicalUpdated().state()).append(',').append(c.historicalUpdated().cause()).append(',')
                .append(c.historicalUpdated().value()==null?"":HistoricalPlanningInputs.hash(snapshot+"\0"+c.sourceId()+"\0"+c.historicalUpdated().value())).append(',')
                .append(c.membershipState()).append(',').append(c.verifiedPersonCount()==null?"":c.verifiedPersonCount()).append(',').append(c.personIdGeneration()).append(',')
                .append(c.groupState()).append(',').append(String.join("|",c.availableCaseBases())).append(',').append(String.join("|",c.sourceBaseProblems())).append(',')
                .append(String.join("|",c.neededIndividualBases())).append(',').append(c.individualBalanceCalculable()).append('\n');
        return out.toString();
    }
}
