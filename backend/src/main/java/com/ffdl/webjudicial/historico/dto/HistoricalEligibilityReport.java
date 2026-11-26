package com.ffdl.webjudicial.historico.dto;

import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;

public record HistoricalEligibilityReport(List<Assessment> cases) {
    public HistoricalEligibilityReport {cases=List.copyOf(cases);}
    public enum Status { READY, VALIDATED_PENDING_PERSISTENCE, REVIEW_SOURCE, BLOCKED_TECHNICAL }
    public record CatalogDecision(String catalog,String referenceDigest,String state,Integer verifiedId,List<Integer> candidates) {
        public CatalogDecision {candidates=List.copyOf(candidates);}
    }
    public record Assessment(String sourceId,Location location,Status status,String sourceState,String catalogsState,
            String identityFinancialState,String actionsState,String persistenceState,List<String> sourceIssues,
            List<String> persistenceIssues,List<String> technicalIssues,List<String> information,List<CatalogDecision> catalogs) {
        public Assessment {sourceIssues=List.copyOf(sourceIssues);persistenceIssues=List.copyOf(persistenceIssues);technicalIssues=List.copyOf(technicalIssues);information=List.copyOf(information);catalogs=List.copyOf(catalogs);}
        public List<String> reasons(){var all=new TreeSet<String>();all.addAll(sourceIssues);all.addAll(persistenceIssues);all.addAll(technicalIssues);return List.copyOf(all);}
    }
    public static HistoricalEligibilityReport empty(){return new HistoricalEligibilityReport(List.of());}
    public String csv() {
        var out=new StringBuilder("sheet,row,source_id,eligibility,source,catalogs,identity_financial,actions,persistence,source_issues,persistence_issues,technical_issues,information\n");
        for(var c:cases)out.append(c.location().sheet()).append(',').append(c.location().row()).append(',').append(c.sourceId()).append(',').append(c.status()).append(',').append(c.sourceState()).append(',').append(c.catalogsState()).append(',').append(c.identityFinancialState()).append(',').append(c.actionsState()).append(',').append(c.persistenceState()).append(',').append(String.join("|",c.sourceIssues())).append(',').append(String.join("|",c.persistenceIssues())).append(',').append(String.join("|",c.technicalIssues())).append(',').append(String.join("|",c.information())).append('\n');
        return out.toString();
    }
    public String catalogCsv(){var out=new StringBuilder("sheet,row,source_id,catalog,reference_digest,state,verified_id,candidate_ids\n");for(var c:cases)for(var d:c.catalogs())out.append(c.location().sheet()).append(',').append(c.location().row()).append(',').append(c.sourceId()).append(',').append(d.catalog()).append(',').append(d.referenceDigest()).append(',').append(d.state()).append(',').append(d.verifiedId()==null?"":d.verifiedId()).append(',').append(d.candidates().stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"))).append('\n');return out.toString();}
}
