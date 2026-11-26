package com.ffdl.webjudicial.historico.dto;

import java.time.Instant;
import java.util.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Inventario de idempotencia suministrado por una futura consulta autorizada de solo lectura. */
public final class HistoricalBatchInputs {
    private HistoricalBatchInputs() {}
    public record Receipt(String originKey,String sourceSnapshot,String contentDigest,String targetRef,long version) {
        public Receipt {
            for(String s:List.of(originKey,sourceSnapshot,contentDigest,targetRef))requireHash(s);
            if(version<0)throw new IllegalArgumentException("Version invalida");
        }
    }
    public record Ledger(String originRef,Instant capturedAt,List<Receipt> receipts) {
        public Ledger {
            requireHash(originRef);Objects.requireNonNull(capturedAt);
            receipts=receipts.stream().sorted(Comparator.comparing(Receipt::originKey)).toList();
            if(receipts.stream().map(Receipt::originKey).distinct().count()!=receipts.size())
                throw new IllegalArgumentException("Origen duplicado en inventario");
        }
        public String fingerprint(){return hash(originRef+"\0"+capturedAt+"\0"+receipts);}
    }
    /** Evidencia de todo el grafo del lote; datos del servidor, nunca del navegador. */
    public record ReversalEvidence(String originKey,long importedVersion,long currentVersion,
            String importedDigest,String currentDigest,boolean sameBatchOwner,
            boolean hasExternalDependents,boolean completeGraph) {
        public ReversalEvidence {
            for(String s:List.of(originKey,importedDigest,currentDigest))requireHash(s);
            if(importedVersion<0||currentVersion<0)throw new IllegalArgumentException("Version invalida");
        }
    }
}
