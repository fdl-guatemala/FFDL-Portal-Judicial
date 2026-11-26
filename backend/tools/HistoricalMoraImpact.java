import java.nio.file.*;
import java.io.*;
import java.math.*;
import java.security.MessageDigest;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import com.ffdl.webjudicial.historico.service.HistoricalAmountDiagnostic;

/** Escenarios aritmeticos solamente. No evalua formulas ni modifica Excel, importadores o saldos. */
public class HistoricalMoraImpact {
    static BigDecimal numeric(Cell cell) {
        if(cell==null)return null;
        if(cell.getCellType()==CellType.NUMERIC ||
                (cell.getCellType()==CellType.FORMULA&&cell.getCachedFormulaResultType()==CellType.NUMERIC)) {
            String raw=((XSSFCell)cell).getRawValue();return raw==null?null:new BigDecimal(raw);
        }
        return null;
    }
    static BigDecimal sum(Row row,int...columns) {
        BigDecimal result=BigDecimal.ZERO;
        for(int col:columns){BigDecimal n=numeric(row.getCell(col));if(n==null)return null;result=result.add(n);}
        return result;
    }
    static BigDecimal sumRangeWithStoredCaches(Row row,int first,int last) {
        BigDecimal result=BigDecimal.ZERO;
        for(int col=first;col<=last;col++) {
            Cell cell=row.getCell(col);
            // Semantica de SUM(rango): omitir celdas realmente vacias en este diagnostico.
            // No crea importes cero ni cambia el payload financiero de ninguna entidad.
            if(cell==null||cell.getCellType()==CellType.BLANK)continue;
            BigDecimal n=numeric(cell);if(n==null)return null;result=result.add(n);
        }
        return result;
    }
    static boolean agrees(BigDecimal stored,BigDecimal expected) {
        return stored!=null&&expected!=null&&stored.subtract(expected).abs()
                .compareTo(BigDecimal.valueOf(Math.ulp(stored.doubleValue())).multiply(BigDecimal.TWO))<=0;
    }
    static boolean formula(Cell cell,String expected) {
        return cell!=null&&cell.getCellType()==CellType.FORMULA&&cell.getCellFormula().replace(" ","").equalsIgnoreCase(expected);
    }
    static void csv(StringBuilder out,Object...values) {
        for(int i=0;i<values.length;i++){if(i>0)out.append(',');String value=values[i]==null?"":values[i].toString();out.append('"').append(value.replace("\"","\"\"")).append('"');}out.append('\n');
    }
    public static void main(String[]args) {
        try{run(args);}catch(Exception e){System.err.println("MORA_IMPACT_FAILED type="+e.getClass().getSimpleName());System.exit(1);}
    }
    static void run(String[]args)throws Exception {
        if(args.length!=4)throw new IllegalArgumentException();
        Path file=Path.of(args[0]),baseline=Path.of(args[1]),out=Path.of(args[2]),privateFile=Path.of(args[3]);
        Path repo=Path.of("").toAbsolutePath().normalize();while(repo!=null&&!Files.exists(repo.resolve(".git")))repo=repo.getParent();
        if(repo==null||privateFile.toAbsolutePath().normalize().startsWith(repo)||Files.exists(out)||Files.exists(privateFile)||Files.size(file)>20*1024*1024)throw new IllegalArgumentException();
        byte[] original=Files.readAllBytes(file);String snapshot=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
        var lines=Files.readAllLines(baseline);var h=Arrays.asList(lines.getFirst().split(",",-1));
        var publicCsv=new StringBuilder("snapshot,sheet,row,column,source_id,delta_half_up,absolute_delta,saldo_formula_recognized,saldo_cache_matches,total_formula_recognized,total_cache_matches,visible_total_delta,sum_range_empty_cells,costas_formula_recognized,costas_cache_matches,exact_chain_delta,exact_chain_visible_delta,cache_vs_exact_chain_cent_difference,cache_is_unverified_source\n");
        var privateCsv=new StringBuilder("snapshot,sheet,row,source_id,mora_raw,mora_candidate,delta,saldo_cache,saldo_components_sum,total_cache,total_components_sum,total_candidate_if_mora_only,original_total_at_cents,candidate_total_at_cents,exact_original_chain_total,exact_candidate_chain_total\n");
        BigDecimal totalOriginal=BigDecimal.ZERO,totalCandidate=BigDecimal.ZERO,deltaSum=BigDecimal.ZERO,absSum=BigDecimal.ZERO,max=BigDecimal.ZERO,visibleSum=BigDecimal.ZERO;
        int count=0,saldoFormulaCount=0,saldoMatch=0,totalFormulaCount=0,totalMatch=0,visibleChanges=0,visibleComparable=0,positive=0,negative=0;
        int costasFormulaCount=0,costasMatch=0,exactChainCount=0,exactChainVisibleChanges=0,cacheVsChainCentDifferences=0;
        BigDecimal exactChainDeltaSum=BigDecimal.ZERO,exactChainDeltaAbsSum=BigDecimal.ZERO,exactChainVisibleSum=BigDecimal.ZERO,exactChainDeltaMax=BigDecimal.ZERO;
        var sourceIds=new HashSet<String>();
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(original))) {
            for(String line:lines.subList(1,lines.size())) {
                String[] f=line.split(",",-1);if(!f[h.indexOf("snapshot")].equals(snapshot))throw new IllegalArgumentException();
                if(!f[h.indexOf("kind")].equals("FIELD")||!f[h.indexOf("cause")].equals("AMOUNT_INVALID_PRECISION_OR_RANGE")||!f[h.indexOf("target")].equals("demandados.mora"))continue;
                int sheet=Integer.parseInt(f[h.indexOf("sheet")]),rn=Integer.parseInt(f[h.indexOf("row")]),column=Integer.parseInt(f[h.indexOf("column")]);String source=f[h.indexOf("source_id")];
                if(!sourceIds.add(source)||column!=13)throw new IllegalArgumentException();
                Row row=wb.getSheetAt(sheet-1).getRow(rn-1);Cell moraCell=row.getCell(column-1);
                if(moraCell.getCellType()!=CellType.NUMERIC)throw new IllegalArgumentException();
                var a=HistoricalAmountDiagnostic.analyze(((XSSFCell)moraCell).getRawValue());
                if(a.classification()!=HistoricalAmountDiagnostic.Classification.SIGNIFICANT_DECIMAL_DIFFERENCE)throw new IllegalArgumentException();
                BigDecimal originalMora=a.original(),candidate=a.comparisonAtTwoDecimals(),delta=a.difference();
                BigDecimal saldo=numeric(row.getCell(13)),total=numeric(row.getCell(17));
                BigDecimal saldoParts=sum(row,10,11,12),totalParts=sumRangeWithStoredCaches(row,13,16);
                int emptyRangeCells=0;for(int col=13;col<=16;col++)if(row.getCell(col)==null||row.getCell(col).getCellType()==CellType.BLANK)emptyRangeCells++;
                boolean saldoFormula=formula(row.getCell(13),"SUM(K"+rn+"+L"+rn+"+M"+rn+")");
                boolean totalFormula=formula(row.getCell(17),"SUM(N"+rn+":Q"+rn+")");
                boolean sm=saldoFormula&&agrees(saldo,saldoParts),tm=totalFormula&&agrees(total,totalParts);
                boolean costasFormula=formula(row.getCell(15),"SUM(N"+rn+":O"+rn+")*0.1");
                BigDecimal cobranza=numeric(row.getCell(14)),costas=numeric(row.getCell(15));
                boolean pm=costasFormula&&cobranza!=null&&saldo!=null&&agrees(costas,saldo.add(cobranza).multiply(new BigDecimal("0.1")));
                BigDecimal exactOriginal=null,exactCandidate=null,exactDelta=null,exactVisibleDelta=null;
                Boolean cacheVsChainCentDifference=null;
                Cell edictos=row.getCell(16);boolean blankEdictos=edictos==null||edictos.getCellType()==CellType.BLANK;
                BigDecimal q=blankEdictos?BigDecimal.ZERO:numeric(edictos);
                if(sm&&tm&&pm&&q!=null) {
                    // Aritmetica diagnostica de las tres expresiones literales reconocidas. No FormulaEvaluator.
                    exactOriginal=saldoParts.add(cobranza).multiply(new BigDecimal("1.1")).add(q);
                    exactCandidate=saldoParts.add(delta).add(cobranza).multiply(new BigDecimal("1.1")).add(q);
                    exactDelta=exactCandidate.subtract(exactOriginal);
                    exactVisibleDelta=exactCandidate.setScale(2,RoundingMode.HALF_UP).subtract(exactOriginal.setScale(2,RoundingMode.HALF_UP));
                    cacheVsChainCentDifference=total.setScale(2,RoundingMode.HALF_UP).compareTo(exactOriginal.setScale(2,RoundingMode.HALF_UP))!=0;
                    exactChainCount++;exactChainDeltaSum=exactChainDeltaSum.add(exactDelta);exactChainDeltaAbsSum=exactChainDeltaAbsSum.add(exactDelta.abs());
                    exactChainDeltaMax=exactChainDeltaMax.max(exactDelta.abs());exactChainVisibleSum=exactChainVisibleSum.add(exactVisibleDelta);
                    if(exactVisibleDelta.signum()!=0)exactChainVisibleChanges++;if(cacheVsChainCentDifference)cacheVsChainCentDifferences++;
                }
                BigDecimal totalCandidateIfMoraOnly=sm&&tm?total.add(delta):null;
                BigDecimal originalVisible=total==null?null:total.setScale(2,RoundingMode.HALF_UP);
                BigDecimal candidateVisible=totalCandidateIfMoraOnly==null?null:totalCandidateIfMoraOnly.setScale(2,RoundingMode.HALF_UP);
                BigDecimal visibleDelta=candidateVisible==null?null:candidateVisible.subtract(originalVisible);
                csv(publicCsv,snapshot,sheet,rn,column,source,delta.toPlainString(),delta.abs().toPlainString(),saldoFormula,sm,totalFormula,tm,visibleDelta,emptyRangeCells,costasFormula,pm,exactDelta,exactVisibleDelta,cacheVsChainCentDifference,true);
                csv(privateCsv,snapshot,sheet,rn,source,originalMora,candidate,delta,saldo,saldoParts,total,totalParts,totalCandidateIfMoraOnly,originalVisible,candidateVisible,exactOriginal,exactCandidate);
                count++;if(saldoFormula)saldoFormulaCount++;if(totalFormula)totalFormulaCount++;if(sm)saldoMatch++;if(tm)totalMatch++;
                if(costasFormula)costasFormulaCount++;if(pm)costasMatch++;
                if(visibleDelta!=null){visibleComparable++;visibleSum=visibleSum.add(visibleDelta);if(visibleDelta.signum()!=0)visibleChanges++;}
                if(delta.signum()>0)positive++;if(delta.signum()<0)negative++;
                totalOriginal=totalOriginal.add(originalMora);totalCandidate=totalCandidate.add(candidate);deltaSum=deltaSum.add(delta);absSum=absSum.add(delta.abs());max=max.max(delta.abs());
            }
        }
        if(count!=35||!Arrays.equals(original,Files.readAllBytes(file))||totalCandidate.subtract(totalOriginal).compareTo(deltaSum)!=0)throw new IllegalStateException();
        Files.writeString(privateFile,privateCsv.toString(),StandardOpenOption.CREATE_NEW);
        Files.createDirectories(out);Files.writeString(out.resolve("mora-por-incidencia.csv"),publicCsv.toString(),StandardOpenOption.CREATE_NEW);
        String summary="MODE=DRY_RUN_DIAGNOSTIC\nCONVERSIONS_APPLIED=0\nCASES=35\nMAX_ABSOLUTE_DELTA="+max.toPlainString()+"\nSIGNED_ACCUMULATED_DELTA="+deltaSum.toPlainString()+
                "\nABSOLUTE_ACCUMULATED_DELTA="+absSum.toPlainString()+"\nINCREASES="+positive+"\nDECREASES="+negative+
                "\nSUM_ROUNDED_ROWS_MINUS_ROUNDED_ORIGINAL_SUM="+totalCandidate.subtract(totalOriginal.setScale(2,RoundingMode.HALF_UP)).toPlainString()+
                "\nSALDO_FORMULA_RECOGNIZED="+saldoFormulaCount+"\nSALDO_CACHE_MATCHES="+saldoMatch+"\nTOTAL_FORMULA_RECOGNIZED="+totalFormulaCount+"\nTOTAL_CACHE_MATCHES="+totalMatch+
                "\nVISIBLE_TOTAL_COMPARABLE_CASES="+visibleComparable+"\nVISIBLE_TOTAL_CHANGES="+visibleChanges+"\nVISIBLE_TOTAL_ACCUMULATED_DELTA="+visibleSum.toPlainString()+
                "\nCOSTAS_FORMULA_RECOGNIZED="+costasFormulaCount+"\nCOSTAS_CACHE_MATCHES="+costasMatch+"\nEXACT_CHAIN_COMPARABLE_CASES="+exactChainCount+
                "\nEXACT_CHAIN_SIGNED_DELTA="+exactChainDeltaSum.toPlainString()+"\nEXACT_CHAIN_ABSOLUTE_DELTA="+exactChainDeltaAbsSum.toPlainString()+
                "\nEXACT_CHAIN_MAX_ABSOLUTE_DELTA="+exactChainDeltaMax.toPlainString()+"\nEXACT_CHAIN_VISIBLE_CHANGES="+exactChainVisibleChanges+
                "\nEXACT_CHAIN_VISIBLE_ACCUMULATED_DELTA="+exactChainVisibleSum.toPlainString()+"\nORIGINAL_CACHE_VS_EXACT_CHAIN_CENT_DIFFERENCES="+cacheVsChainCentDifferences+
                "\nFORMULA_CACHES_NOT_RECALCULATED=true\nORIGINAL_UNCHANGED=true\n";
        Files.writeString(out.resolve("mora-resumen.txt"),summary,StandardOpenOption.CREATE_NEW);System.out.print(summary);
    }
}
