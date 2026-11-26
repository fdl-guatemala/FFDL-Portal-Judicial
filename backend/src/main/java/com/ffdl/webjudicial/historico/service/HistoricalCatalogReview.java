package com.ffdl.webjudicial.historico.service;

import java.text.Normalizer;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CatalogSnapshot;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.10: propuesta y simulacion simbolica. No crea IDs, aprobaciones o registros. */
public final class HistoricalCatalogReview {
    public static final String VERSION="H2A.10-1";
    public enum Action { REUTILIZAR, CREAR, CONSERVAR_NULL, REVISION_MANUAL }
    public enum Scenario { UNAMBIGUOUS_ONLY, VALIDATED_PRIORITY_REVIEWED, ALL_LITERALS_REVIEWED }
    public record Usage(String caseSourceId,int sheet,int row,String cell,boolean validated) {
        public Usage {requireHash(caseSourceId);if(sheet<1||row<1||!cell.matches("[A-Z]{1,3}"+row))throw new IllegalArgumentException("Procedencia invalida");}
    }
    public record Proposal(String ref,String catalog,String original,CellType type,List<Usage> usages) {
        public Proposal {
            Objects.requireNonNull(original);Objects.requireNonNull(type);
            if(!ref.matches("PROPOSAL-[0-9]{3}")||!Set.of("juzgados","tipos_juicio","tipos_garantia","oficiales").contains(catalog)||usages.isEmpty())throw new IllegalArgumentException("Propuesta invalida");
            usages=usages.stream().distinct().sorted(Comparator.comparing(Usage::caseSourceId).thenComparingInt(Usage::sheet).thenComparingInt(Usage::row).thenComparing(Usage::cell)).toList();
        }
        @Override public String toString(){return "CatalogProposal["+ref+",redacted]";}
    }
    public record Decision(Proposal proposal,String proposedDisplay,String comparisonGroup,List<String> variantRefs,
            Action action,String reason,List<Integer> existingCandidates,boolean approvalRequired) {
        public Decision {variantRefs=List.copyOf(variantRefs);existingCandidates=List.copyOf(existingCandidates);}
        public long validatedCases(){return proposal.usages().stream().filter(Usage::validated).map(Usage::caseSourceId).distinct().count();}
        public long reviewCases(){return proposal.usages().stream().filter(u->!u.validated()).map(Usage::caseSourceId).distinct().count();}
        public long allCases(){return proposal.usages().stream().map(Usage::caseSourceId).distinct().count();}
        public String priority(){return validatedCases()>0?"A_NEEDED_BY_VALIDATED":"B_ONLY_REVIEW";}
        public String exclusiveBucket(){return action==Action.REVISION_MANUAL?"C_AMBIGUOUS_OR_INSUFFICIENT":priority();}
        @Override public String toString(){return "CatalogDecision["+proposal.ref()+","+action+",redacted]";}
    }
    public record CaseFacts(String sourceId,boolean sourceValidated,String actualStatus,List<String> proposalRefs,List<String> sourceIssues,List<String> nonCatalogIssues) {
        public CaseFacts {requireHash(sourceId);proposalRefs=proposalRefs.stream().distinct().sorted().toList();sourceIssues=sourceIssues.stream().distinct().sorted().toList();nonCatalogIssues=nonCatalogIssues.stream().distinct().sorted().toList();}
    }
    public record Simulation(String sourceId,Scenario scenario,String actualStatus,boolean sourceValidated,boolean catalogsWouldResolve,
            boolean potentialReady,List<String> pendingCatalogRefs,List<String> sourceIssues,List<String> nonCatalogIssues) {
        public Simulation {pendingCatalogRefs=List.copyOf(pendingCatalogRefs);sourceIssues=List.copyOf(sourceIssues);nonCatalogIssues=List.copyOf(nonCatalogIssues);}
    }
    private final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    public String display(String original){return Normalizer.normalize(original,Normalizer.Form.NFC).replaceAll("[\\s\\p{Zs}]+"," ").strip();}
    public List<Decision> review(String source,List<Proposal> proposals,CatalogSnapshot db,Set<String> nullableCatalogs) {
        requireHash(source);var byRef=new TreeMap<String,Proposal>();var groups=new TreeMap<String,List<String>>();
        var caseStates=new HashMap<String,Boolean>();var origins=new HashMap<String,String>();
        for(var p:proposals){if(byRef.putIfAbsent(p.ref(),p)!=null)throw new IllegalArgumentException("Referencia duplicada");
            for(var u:p.usages()){
                Boolean previous=caseStates.putIfAbsent(u.caseSourceId(),u.validated());
                if(previous!=null&&previous!=u.validated())throw new IllegalArgumentException("Calidad de origen contradictoria");
                String prior=origins.putIfAbsent(u.caseSourceId()+"\0"+p.catalog(),p.ref());
                if(prior!=null&&!prior.equals(p.ref()))throw new IllegalArgumentException("Dos referencias para el mismo catalogo y caso");
            }
            if(p.type()==CellType.STRING&&!p.original().isBlank())groups.computeIfAbsent(p.catalog()+"\0"+reader.normalize(p.original()),k->new ArrayList<>()).add(p.ref());}
        groups.values().forEach(Collections::sort);var result=new ArrayList<Decision>();var reconciler=new HistoricalCatalogReconciler();
        for(var p:byRef.values()) {
            var base=reconciler.reconcile(source,p.catalog(),p.original(),p.type(),nullableCatalogs.contains(p.catalog()),db,null);
            List<String> related=p.type()==CellType.STRING?groups.getOrDefault(p.catalog()+"\0"+reader.normalize(p.original()),List.of()):List.of();
            Action action;String reason=base.cause();
            if(db==null||!db.currentVerified()){action=Action.REVISION_MANUAL;}
            else if(p.type()!=CellType.STRING&&p.type()!=CellType.BLANK){action=Action.REVISION_MANUAL;reason=p.type()==CellType.FORMULA?"FORMULA_NOT_EVALUATED":"UNEXPECTED_SOURCE_TYPE";}
            else if(base.category()==HistoricalCatalogReconciler.Category.E_OPTIONAL_NULL){action=Action.CONSERVAR_NULL;reason="VERIFIED_OPTIONAL_ABSENCE_NOT_ZERO";}
            else if(base.category()==HistoricalCatalogReconciler.Category.D_ABSENT_OR_AMBIGUOUS){action=Action.REVISION_MANUAL;}
            else if(related.size()>1){action=Action.REVISION_MANUAL;reason="POSSIBLE_VARIANTS_REVIEW_BEFORE_REUSE_OR_CREATE";}
            else if(base.category()==HistoricalCatalogReconciler.Category.B_EXISTING_REUSABLE){action=Action.REUTILIZAR;reason="EXISTING_CANDIDATE_NEEDS_MAPPING_APPROVAL";}
            else {action=Action.CREAR;reason="UNIQUE_LITERAL_NO_EXISTING_COUNTERPART";}
            result.add(new Decision(p,p.type()==CellType.STRING?display(p.original()):"",base.canonicalDigest(),related.size()>1?related:List.of(),action,reason,base.databaseCandidates(),action!=Action.CONSERVAR_NULL));
        }
        return List.copyOf(result);
    }
    public List<Simulation> simulate(List<CaseFacts> cases,List<Decision> decisions,Scenario scenario) {
        var refs=new TreeMap<String,Decision>();decisions.forEach(d->{if(refs.putIfAbsent(d.proposal().ref(),d)!=null)throw new IllegalArgumentException();});
        var result=new ArrayList<Simulation>();var usedCases=new HashSet<String>();
        for(var c:cases.stream().sorted(Comparator.comparing(CaseFacts::sourceId)).toList()) {
            if(!usedCases.add(c.sourceId())||c.proposalRefs().isEmpty())throw new IllegalArgumentException("Caso duplicado o sin inventario de referencias");
            var pending=new ArrayList<String>();
            for(String ref:c.proposalRefs()) {
                Decision d=refs.get(ref);if(d==null)throw new IllegalArgumentException("Referencia no inventariada");
                boolean usage=d.proposal().usages().stream().anyMatch(u->u.caseSourceId().equals(c.sourceId())&&u.validated()==c.sourceValidated());
                if(!usage)throw new IllegalArgumentException("Asociacion de procedencia contradictoria");
                boolean unambiguous=d.action()!=Action.REVISION_MANUAL;
                boolean reviewable=unambiguous||d.reason().equals("POSSIBLE_VARIANTS_REVIEW_BEFORE_REUSE_OR_CREATE");
                boolean assumed=d.action()==Action.CONSERVAR_NULL||switch(scenario){case UNAMBIGUOUS_ONLY->unambiguous;case VALIDATED_PRIORITY_REVIEWED->reviewable&&d.validatedCases()>0;case ALL_LITERALS_REVIEWED->reviewable;};
                if(!assumed)pending.add(ref);
            }
            boolean complete=pending.isEmpty();boolean ready=c.sourceValidated()&&complete&&c.sourceIssues().isEmpty()&&c.nonCatalogIssues().isEmpty()&&!c.actualStatus().equals("BLOCKED_TECHNICAL");
            result.add(new Simulation(c.sourceId(),scenario,c.actualStatus(),c.sourceValidated(),complete,ready,pending,c.sourceIssues(),c.nonCatalogIssues()));
        }
        return List.copyOf(result);
    }
}
