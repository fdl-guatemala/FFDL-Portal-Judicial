import java.nio.file.*;
import java.math.*;
import java.util.*;

/** Verificacion independiente de CSV privado H2A.5. Solo imprime agregados, nunca datos de origen. */
public class HistoricalDistributionAudit {
    public static void main(String[]args)throws Exception {
        var totals=new TreeMap<String,BigDecimal>();var sums=new TreeMap<String,BigDecimal>();
        var numerators=new TreeMap<String,BigDecimal>();var balances=new TreeMap<String,BigDecimal>();
        var saldoParts=new TreeMap<String,BigDecimal>();var seen=new HashSet<String>();
        BigDecimal max=BigDecimal.ZERO;int duplicates=0;
        var rows=Files.readAllLines(Path.of(args[0]));
        for(String line:rows.subList(1,rows.size())) {
            String[]f=line.split(",",-1);if(f.length!=15)throw new IllegalArgumentException("CSV incompatible");
            String key=f[3]+"/"+f[6];
            if(f[4].equals("COMPONENT"))totals.put(key,new BigDecimal(f[8]));
            if(f[4].equals("SHARE")) {
                if(!seen.add(key+"/"+f[5]))duplicates++;
                BigDecimal value=new BigDecimal(f[10]);sums.merge(key,value,BigDecimal::add);
                BigDecimal numerator=new BigDecimal(f[11]);numerators.merge(key,numerator,BigDecimal::add);
                max=max.max(numerator.abs().divide(new BigDecimal(f[12]),12,RoundingMode.HALF_UP));
                if(Set.of("capital","administrativos","mora").contains(f[6]))saldoParts.merge(f[3]+"/"+f[5],value,BigDecimal::add);
            }
            if(f[4].equals("BALANCE")&&!f[13].isEmpty())balances.put(f[3]+"/"+f[5],new BigDecimal(f[13]));
        }
        long errors=sums.entrySet().stream().filter(e->!totals.containsKey(e.getKey())||e.getValue().compareTo(totals.get(e.getKey()))!=0).count();
        long saldoErrors=balances.entrySet().stream().filter(e->!saldoParts.containsKey(e.getKey())||e.getValue().compareTo(saldoParts.get(e.getKey()))!=0).count();
        long roundingErrors=numerators.values().stream().filter(v->v.signum()!=0).count();
        System.out.println("distributedCaseComponentPools="+sums.size()+"\ncomponentConservationErrors="+errors+"\nroundingConservationErrors="+roundingErrors+"\nduplicateShares="+duplicates+"\nsaldoConservationErrors="+saldoErrors+"\nmaxAbsoluteIndividualRoundingDifference="+max.toPlainString()+"\nnetDistributionDifference="+(errors+roundingErrors==0?"0":"UNVERIFIED"));
        if(errors+saldoErrors+roundingErrors+duplicates!=0)throw new IllegalStateException("Distribucion inconsistente");
    }
}
