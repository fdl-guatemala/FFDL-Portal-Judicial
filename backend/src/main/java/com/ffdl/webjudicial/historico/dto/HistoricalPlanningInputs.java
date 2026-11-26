package com.ffdl.webjudicial.historico.dto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

/** Referencias offline explícitas; nunca consulta PostgreSQL. No registrar valores de entrada. */
public final class HistoricalPlanningInputs {
    private HistoricalPlanningInputs() {}
    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException("SHA-256 no disponible"); }
    }
    public static void requireHash(String value) {
        if(value==null||!value.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Referencia SHA-256 inválida");
    }
    public static String identityDigest(String namespace, String type, String value) {
        return hash(namespace+"\u0000"+type+"\u0000"+value);
    }
    public record BranchCatalog(Map<String,String> aliases) {
        public BranchCatalog {
            var normalized=new TreeMap<String,String>();
            aliases.forEach((alias,ref)->{
                requireHash(ref); String key=alias.strip().toLowerCase(Locale.ROOT);
                if(key.isEmpty()||normalized.putIfAbsent(key,ref)!=null)throw new IllegalArgumentException("Sucursal duplicada o ambigua");
            });
            aliases=Collections.unmodifiableMap(normalized);
        }
        public String resolve(String alias){return aliases.get(alias.strip().toLowerCase(Locale.ROOT));}
        public String fingerprint(){var data=new StringBuilder();aliases.forEach((a,r)->data.append(a.length()).append(':').append(a).append(r));return hash(data.toString());}
        @Override public String toString(){return "BranchCatalog[redacted]";}
    }
    public record Range(int first,int last) {
        public Range { if(first<1||last<first)throw new IllegalArgumentException("Rango de ocupación inválido"); }
    }
    public record Inventory(String originRef,Instant capturedAt,Map<String,List<Range>> occupied) {
        public Inventory {
            requireHash(originRef); Objects.requireNonNull(capturedAt);
            var copy=new TreeMap<String,List<Range>>();
            occupied.forEach((branch,ranges)->{requireHash(branch);copy.put(branch,ranges.stream().sorted(Comparator.comparingInt(Range::first).thenComparingInt(Range::last)).toList());});
            occupied=Collections.unmodifiableMap(copy);
        }
        public String fingerprint(){return hash(originRef+"\u0000"+capturedAt+"\u0000"+occupied);}
        @Override public String toString(){return "Inventory[redacted]";}
    }
    public record Correction(String snapshot,String catalogSnapshot,String sheetSourceId,String caseSourceId,
                             String branchRef,String identityType,String identityDigest) {
        public Correction {
            for(String ref:new String[]{snapshot,catalogSnapshot,sheetSourceId,caseSourceId,branchRef,identityDigest})requireHash(ref);
            if(!Set.of("EXPEDIENTE","PROCESO","CORRELATIVO").contains(identityType))throw new IllegalArgumentException("Tipo de evidencia inválido");
        }
    }
}
