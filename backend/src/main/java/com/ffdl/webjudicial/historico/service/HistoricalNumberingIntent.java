package com.ffdl.webjudicial.historico.service;

import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanReport.NumberDecision;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.Inventory;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Valores sensibles solo en memoria. Revalidar TODO bajo el bloqueo del contador al confirmar en una fase futura. */
public record HistoricalNumberingIntent(String branchRef,String expectedInventory,Map<String,Integer> assignments,long next) {
    public HistoricalNumberingIntent {assignments=Collections.unmodifiableMap(new TreeMap<>(assignments));}
    @Override public String toString(){return "HistoricalNumberingIntent[redacted]";}
    public String digest(){return hash(branchRef+"\0"+expectedInventory+"\0"+assignments+"\0"+next);}
    public static HistoricalNumberingIntent prepare(String branch,List<NumberDecision> decisions,
            Map<String,Integer> historical,Inventory inventory) {
        requireHash(branch);
        if(inventory==null||!inventory.occupied().containsKey(branch))throw new IllegalArgumentException("Inventario no cubierto");
        var assignments=new TreeMap<String,Integer>();var reserved=new HashSet<Integer>();
        long max=inventory.occupied().get(branch).stream().mapToLong(r->r.last()).max().orElse(0);
        for(var d:decisions)if(branch.equals(d.branchRef())) {
            Integer n=switch(d.state()){case "PRESERVED"->historical.get(d.sourceId());case "PROPOSED"->d.proposed();default->null;};
            if(n==null||n<=0||!d.inventoryCovered()||!reserved.add(n)||assignments.putIfAbsent(d.sourceId(),n)!=null)
                throw new IllegalArgumentException("Numeracion no confirmable");
            if(inventory.occupied().get(branch).stream().anyMatch(r->r.first()<=n&&n<=r.last()))
                throw new IllegalArgumentException("Correlativo ocupado");
            if(d.state().equals("PRESERVED")&&!d.historicalState().equals("VALID"))
                throw new IllegalArgumentException("Historico no valido");
            max=Math.max(max,n);
        }
        if(assignments.isEmpty())throw new IllegalArgumentException("Sin asignaciones");
        // long permite representar Integer.MAX_VALUE+1: contador agotado, no overflow ni reutilizacion.
        return new HistoricalNumberingIntent(branch,inventory.fingerprint(),assignments,max+1);
    }
}
