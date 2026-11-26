package com.ffdl.webjudicial.historico.service;

import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchInputs.ReversalEvidence;

/** Contrato verificable de reversión, sin DELETE ni repositorios. */
public final class HistoricalBatchSafety {
    private HistoricalBatchSafety() {}
    public static void requireDryRun(boolean dryRun,boolean writesEnabled) {
        if(!dryRun||writesEnabled)throw new IllegalStateException("H2A admite exclusivamente DRY-RUN sin escrituras");
    }
    public static List<String> reversalBlockers(List<ReversalEvidence> evidence) {
        var causes=new TreeSet<String>();
        if(evidence.isEmpty())causes.add("MISSING_BATCH_GRAPH");
        if(evidence.stream().map(ReversalEvidence::originKey).distinct().count()!=evidence.size())causes.add("DUPLICATE_ORIGIN");
        for(var e:evidence) {
            if(!e.sameBatchOwner())causes.add("FOREIGN_BATCH_OWNER");
            if(!e.completeGraph())causes.add("INCOMPLETE_DEPENDENCY_GRAPH");
            if(e.hasExternalDependents())causes.add("EXTERNAL_DEPENDENTS");
            if(e.importedVersion()!=e.currentVersion()||!e.importedDigest().equals(e.currentDigest()))causes.add("MODIFIED_AFTER_IMPORT");
        }
        return List.copyOf(causes);
    }
}
