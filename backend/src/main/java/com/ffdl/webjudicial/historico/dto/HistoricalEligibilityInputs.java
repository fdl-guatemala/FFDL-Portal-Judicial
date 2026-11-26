package com.ffdl.webjudicial.historico.dto;

import java.time.Instant;
import java.util.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Evidencia interna offline. No son credenciales ni una autorizacion de escritura HTTP. */
public record HistoricalEligibilityInputs(CatalogSnapshot catalogs,Approvals approvals,String authenticatedActorRef,
        String reviewedPersistenceContractRef, SchemaCompatibility schema) {
    public HistoricalEligibilityInputs(CatalogSnapshot catalogs,Approvals approvals,String authenticatedActorRef,String reviewedPersistenceContractRef) {
        this(catalogs,approvals,authenticatedActorRef,reviewedPersistenceContractRef,null);
    }
    /** Hechos internos verificados en la misma captura; no aprobaciones recibidas del cliente. */
    public record SchemaCompatibility(String catalogFingerprint,Set<String> nullableColumns) {
        public SchemaCompatibility {requireHash(catalogFingerprint);nullableColumns=Collections.unmodifiableSet(new TreeSet<>(nullableColumns));}
    }
    public boolean permitsNull(String column){return schema!=null&&catalogs!=null&&catalogs.currentVerified()
        &&schema.catalogFingerprint().equals(catalogs.fingerprint())&&schema.nullableColumns().contains(column);}
    public HistoricalEligibilityInputs {
        if(authenticatedActorRef!=null)requireHash(authenticatedActorRef);
        if(reviewedPersistenceContractRef!=null)requireHash(reviewedPersistenceContractRef);
    }
    public static HistoricalEligibilityInputs unavailable(){return new HistoricalEligibilityInputs(null,null,null,null);}
    public record CatalogSnapshot(String originRef,Instant capturedAt,boolean currentVerified,Map<String,Map<Integer,String>> entries) {
        public CatalogSnapshot {
            requireHash(originRef);Objects.requireNonNull(capturedAt);
            var copy=new TreeMap<String,Map<Integer,String>>();entries.forEach((kind,rows)->{
                var sorted=new TreeMap<Integer,String>();rows.forEach((id,name)->{if(id==null||id<1||name==null||name.isBlank())throw new IllegalArgumentException("Catalogo invalido");sorted.put(id,name);});
                copy.put(kind,Collections.unmodifiableMap(sorted));
            });entries=Collections.unmodifiableMap(copy);
        }
        public String fingerprint(){return hash(originRef+"\0"+capturedAt+"\0"+currentVerified+"\0"+entries);}
        public Map<Integer,String> rows(String kind){return entries.getOrDefault(kind,Map.of());}
        @Override public String toString(){return "CatalogSnapshot[redacted]";}
    }
    /** Aprobacion individual vinculada a TODOS los bytes de origen y al catalogo observado. */
    public record Approvals(String sourceSnapshot,String catalogFingerprint,String reviewerRef,Map<String,CaseApproval> cases) {
        public Approvals {requireHash(sourceSnapshot);requireHash(catalogFingerprint);requireHash(reviewerRef);cases=Collections.unmodifiableMap(new TreeMap<>(cases));cases.keySet().forEach(HistoricalPlanningInputs::requireHash);}
        public String fingerprint(){return hash(sourceSnapshot+catalogFingerprint+reviewerRef+cases);}
    }
    public record CaseApproval(Map<String,Integer> catalogIds,Integer stateId,Map<String,Boolean> flags,
            boolean noGroupEntityApproved,Integer existingGroupId) {
        public CaseApproval {catalogIds=Collections.unmodifiableMap(new TreeMap<>(catalogIds));flags=Collections.unmodifiableMap(new TreeMap<>(flags));}
    }
    public String fingerprint(){return hash((catalogs==null?"NONE":catalogs.fingerprint())+"\0"+(approvals==null?"NONE":approvals.fingerprint())+"\0"+authenticatedActorRef+"\0"+reviewedPersistenceContractRef+"\0"+schema);}
    public String payloadFingerprint(String source){return hash(Objects.toString(approvals==null?null:approvals.cases().get(source),"NO_APPROVED_PERSISTENCE_VALUES"));}
}
