package com.ffdl.webjudicial.historico.service;

import java.util.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanReport.NumberDecision;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Plan puro: no utiliza CorrelativoService ni calcula continuidad definitiva MAX + 1. */
public final class CorrelativoProposalPlanner {
    public record Candidate(String sourceId,Location location,int column,String branchRef,Integer historical,String historicalDigest,String invalidCause) {
        @Override public String toString(){return "Candidate[redacted]";}
    }
    public List<NumberDecision> plan(List<Candidate> input,Inventory inventory) {
        if(input.stream().map(Candidate::sourceId).distinct().count()!=input.size())throw new IllegalArgumentException("Origen duplicado en lote");
        var result=new ArrayList<NumberDecision>();var reserved=new HashMap<String,Reserved>();
        var counts=new HashMap<String,Map<Integer,Integer>>();
        for(var c:input)if(c.branchRef()!=null) {
            Reserved space=reserved.computeIfAbsent(c.branchRef(),k->new Reserved());
            if(c.historical()!=null) {
                if(c.historical()<1)throw new IllegalArgumentException("Candidato histórico inválido");
                space.add(c.historical(),c.historical());
                counts.computeIfAbsent(c.branchRef(),k->new HashMap<>()).merge(c.historical(),1,Integer::sum);
            }
        }
        if(inventory!=null)inventory.occupied().forEach((branch,ranges)->ranges.forEach(r->reserved.computeIfAbsent(branch,k->new Reserved()).add(r.first(),r.last())));
        for(var c:input.stream().sorted(Comparator.comparing(Candidate::sourceId)).toList()) {
            String state,cause;Integer proposed=null;
            boolean covered=c.branchRef()!=null&&inventory!=null&&inventory.occupied().containsKey(c.branchRef());
            if(c.branchRef()==null){state="REVIEW";cause="BRANCH_UNRESOLVED";}
            else if(c.historical()!=null) {
                boolean collision=covered&&inventory.occupied().get(c.branchRef()).stream().anyMatch(r->r.first()<=c.historical()&&r.last()>=c.historical());
                if(counts.get(c.branchRef()).get(c.historical())>1||collision){state="CONFLICT";cause=collision?"EXISTING_NUMBER_CONFLICT":"DUPLICATE_HISTORICAL_NUMBER";}
                else {state="PRESERVED";cause=covered?"HISTORICAL_VALID":"HISTORICAL_VALID_BATCH_ONLY";}
            } else {
                Reserved space=reserved.get(c.branchRef());long first=space.firstFree();
                if(first>Integer.MAX_VALUE){state="CONFLICT";cause="NUMBER_RANGE_EXHAUSTED";}
                else {proposed=(int)first;space.add(first,first);state="PROPOSED";cause=c.invalidCause()+(covered?"_WITH_INVENTORY":"_BATCH_ONLY");}
            }
            String historicalState=c.historical()!=null?"VALID":c.invalidCause().startsWith("MISSING")?"MISSING":"INVALID";
            result.add(new NumberDecision(c.sourceId(),c.location(),c.column(),c.branchRef(),c.historicalDigest(),historicalState,state,cause,proposed,covered));
        }
        return List.copyOf(result);
    }
    private static final class Reserved {
        private final TreeMap<Long,Long> ranges=new TreeMap<>();
        void add(long from,long to) {
            var lower=ranges.floorEntry(from);
            if(lower!=null&&lower.getValue()+1>=from){from=lower.getKey();to=Math.max(to,lower.getValue());ranges.remove(lower.getKey());}
            var next=ranges.ceilingEntry(from);
            while(next!=null&&next.getKey()<=to+1){to=Math.max(to,next.getValue());ranges.remove(next.getKey());next=ranges.ceilingEntry(from);}
            ranges.put(from,to);
        }
        long firstFree(){var first=ranges.firstEntry();return first!=null&&first.getKey()==1?first.getValue()+1:1;}
    }
}
