package com.ffdl.webjudicial.historico.service;

import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CatalogSnapshot;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.CatalogDecision;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.7: conciliacion informativa; no crea catalogos ni aprueba elegibilidad. */
public final class HistoricalCatalogReconciler {
    public static final String RULE_VERSION="H2A.7-1";
    public enum Category { A_CONFIRMED, B_EXISTING_REUSABLE, C_NEW_CANDIDATE, D_ABSENT_OR_AMBIGUOUS, E_OPTIONAL_NULL }
    public record Result(Category category,String cause,String canonicalDigest,List<Integer> databaseCandidates,Integer confirmedId,boolean nullable) {
        public Result {databaseCandidates=List.copyOf(databaseCandidates);}
    }
    private final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    public Result reconcile(String sourceSnapshot,String kind,String value,CellType type,boolean nullable,CatalogSnapshot snapshot,CatalogDecision decision) {
        requireHash(sourceSnapshot);Objects.requireNonNull(kind);
        String literal=value==null?"":value;
        String canonical=hash(sourceSnapshot+"\0CATALOG\0"+kind+"\0"+reader.normalize(literal));
        if(snapshot==null||!snapshot.currentVerified())return result(Category.D_ABSENT_OR_AMBIGUOUS,"CURRENT_DATABASE_VERIFICATION_REQUIRED",canonical,List.of(),null,nullable);
        if(type==CellType.FORMULA)return result(Category.D_ABSENT_OR_AMBIGUOUS,"SOURCE_FORMULA_NOT_EVALUATED",canonical,List.of(),null,nullable);
        if(literal.isBlank())return result(nullable?Category.E_OPTIONAL_NULL:Category.D_ABSENT_OR_AMBIGUOUS,nullable?"NULL_ALLOWED_BY_SCHEMA_APPROVAL_POLICY_STILL_REQUIRED":"REQUIRED_SOURCE_VALUE_ABSENT",canonical,List.of(),null,nullable);
        if(type!=CellType.STRING&&type!=CellType.NUMERIC)return result(Category.D_ABSENT_OR_AMBIGUOUS,"UNEXPECTED_REFERENCE_TYPE",canonical,List.of(),null,nullable);
        if(unknownMarker(literal))return result(Category.D_ABSENT_OR_AMBIGUOUS,"UNKNOWN_MARKER_IS_NOT_ABSENCE",canonical,List.of(),null,nullable);
        var matches=snapshot.rows(kind).entrySet().stream().filter(e->reader.normalize(e.getValue()).equals(reader.normalize(literal))).map(Map.Entry::getKey).sorted().toList();
        if(matches.size()>1)return result(Category.D_ABSENT_OR_AMBIGUOUS,"MULTIPLE_DATABASE_MATCHES",canonical,matches,null,nullable);
        String reference=hash(sourceSnapshot+"\0"+kind+"\0"+literal);
        if(decision!=null&&decision.state().equals("VERIFIED_APPROVED_MAPPING")) {
            if(!decision.catalog().equals(kind)||!decision.referenceDigest().equals(reference)||decision.verifiedId()==null||!snapshot.rows(kind).containsKey(decision.verifiedId()))
                return result(Category.D_ABSENT_OR_AMBIGUOUS,"APPROVAL_NOT_BOUND_TO_THIS_REFERENCE",canonical,matches,null,nullable);
            return result(Category.A_CONFIRMED,"APPROVED_EXISTING_COUNTERPART",canonical,matches,decision.verifiedId(),nullable);
        }
        if(matches.size()==1)return result(Category.B_EXISTING_REUSABLE,"EXACT_REUSABLE_CANDIDATE_NOT_APPROVED",canonical,matches,null,nullable);
        int max=kind.equals("juzgados")?150:kind.equals("oficiales")?100:kind.equals("estados")?60:80;
        if(literal.length()>max)return result(Category.D_ABSENT_OR_AMBIGUOUS,"SOURCE_EXCEEDS_CATALOG_LENGTH_NO_TRUNCATION",canonical,List.of(),null,nullable);
        return result(Category.C_NEW_CANDIDATE,"SOURCE_LITERAL_NEEDS_CATALOG_REVIEW_NO_CREATION",canonical,List.of(),null,nullable);
    }
    boolean unknownMarker(String literal) {
        return literal.strip().matches("[-?]+")
                || Set.of("sindatos","noconsta","na","desconocido").contains(reader.normalize(literal));
    }
    private Result result(Category category,String cause,String digest,List<Integer> ids,Integer confirmed,boolean nullable){return new Result(category,cause,digest,ids,confirmed,nullable);}
}
