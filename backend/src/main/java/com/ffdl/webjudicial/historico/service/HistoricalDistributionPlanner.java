package com.ffdl.webjudicial.historico.service;

import java.math.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;
import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.5: propuestas aditivas, responsabilidad del caso conservada. No crea entidades. */
public final class HistoricalDistributionPlanner {
    private final HistoricalWorkbookReader reader;
    public HistoricalDistributionPlanner(HistoricalWorkbookReader reader){this.reader=reader;}
    public CaseDistribution plan(XSSFWorkbook wb,String source,Location loc,Row row,Map<String,Integer> columns,
            Set<String> duplicates,Mora mora,Map<String,Component> representations,TotalCheck total,HistoricalActionReport actions) {
        Integer partyColumn=columns.get("demandados");
        var parties=new HistoricalPartyReader(reader).read(wb,partyColumn==null?null:row.getCell(partyColumn),source,loc,actions,duplicates.contains("demandados"));
        var amounts=new ArrayList<Amount>();var causes=new TreeSet<String>();
        var specs=new LinkedHashMap<String,String>();
        specs.put("capital","capital");specs.put("gastosadminitrativos","administrativos");specs.put("mora","mora");
        specs.put("gastosdecobranza","cobranza");specs.put("costasprocesales","costas");specs.put("edictos","edictos");
        for(var spec:specs.entrySet()) {
            String key=spec.getKey(),component=spec.getValue();Integer col=columns.get(key);Cell cell=col==null?null:row.getCell(col);
            if(duplicates.contains(key)){causes.add(component+":DUPLICATE_HEADER");continue;}
            // Regla exclusiva del Excel historico: columna conocida, celda realmente vacia.
            // Sin encabezado o con formula/valor invalido no se infiere nada.
            if(key.equals("edictos")&&col!=null&&reader.blank(cell)) {
                amounts.add(new Amount(component,hash(source+"\0component\0"+col),null,BigDecimal.ZERO.setScale(2),HistoricalDistributionReport.EDICTOS_EMPTY_INFERRED_ZERO));
                continue;
            }
            BigDecimal original=literal(cell),normalized=original;String cause="EXPLICIT_CASE_COMPONENT";
            if(key.equals("mora")) {
                original=mora.original();normalized=mora.state()==MoraState.NORMALIZED?mora.normalized():null;cause=mora.cause();
            } else if(key.equals("capital")||key.equals("gastosadminitrativos")) {
                var c=representations.get(key.equals("capital")?"demandados.capital":"demandados.gastos_administrativos");
                if(c!=null) {original=c.original();normalized=c.accepted()?c.normalized():null;cause=c.cause();}
            }
            if(original!=null&&normalized!=null)try {
                CalculoFinanciero.base(normalized);
                if(original.signum()<0)throw new IllegalArgumentException();
                amounts.add(new Amount(component,hash(source+"\0component\0"+col),original,normalized.setScale(2,RoundingMode.UNNECESSARY),cause));
            } catch(RuntimeException e){causes.add(component+":CASE_AMOUNT_INVALID");}
            else if(!key.equals("costasprocesales")||cell==null||cell.getCellType()!=CellType.FORMULA)
                causes.add(component+(reader.blank(cell)?":ABSENT_NOT_ZERO":":UNVERIFIED_VALUE_OR_FORMULA"));
        }
        // Unicamente las expresiones locales canonicas ya inspeccionadas en H2A.2.
        // Se reconstruye el gasto UNA VEZ con operaciones BigDecimal; no existe evaluador Excel.
        if(amount(amounts,"costas")==null&&columns.containsKey("costasprocesales")&&!duplicates.contains("costasprocesales")) {
            Amount expense=caseExpense(source,row,columns,duplicates,amounts,mora,causes);
            if(expense!=null)amounts.add(expense);else causes.add("costas:CASE_EXPENSE_RULE_OR_CACHE_UNVERIFIED");
        }
        BigDecimal claim=duplicates.contains("montoendemanda")?null:literal(cell(row,columns,"montoendemanda"));
        if(claim!=null)try {
            CalculoFinanciero.base(claim);amounts.add(new Amount("reference_claim",hash(source+"\0claim"),claim,claim.setScale(2,RoundingMode.UNNECESSARY),"ORIGINAL_CLAIM_REFERENCE_NEVER_ADDED_TO_TOTAL"));
        }catch(RuntimeException e){causes.add("reference_claim:INVALID");}
        if(Set.of(TotalState.CHANGED_REVIEW,TotalState.RETAINED_REVIEW,TotalState.UNVERIFIED_REVIEW).contains(total.state()))causes.add("ORIGINAL_TOTAL_REQUIRES_MANUAL_REVIEW");
        Cell totalCell=duplicates.contains("totaacobrar")?null:cell(row,columns,"totaacobrar");
        BigDecimal originalTotal=totalCell!=null&&totalCell.getCellType()==CellType.FORMULA?cache(totalCell):literal(totalCell);
        if(amounts.stream().filter(a->!a.component().equals("reference_claim")).count()==6) {
            BigDecimal normalizedCaseTotal=amounts.stream().filter(a->!a.component().equals("reference_claim")).map(Amount::normalized).reduce(BigDecimal.ZERO,BigDecimal::add);
            if(originalTotal==null)causes.add("ORIGINAL_TOTAL_MISSING_OR_UNVERIFIABLE");
            else if(normalizedCaseTotal.compareTo(originalTotal.setScale(2,RoundingMode.HALF_UP))!=0)causes.add("ORIGINAL_TOTAL_REQUIRES_MANUAL_REVIEW");
            if(totalCell!=null&&totalCell.getCellType()==CellType.FORMULA) {
                String[] keys={"saldosegunelsistema","gastosdecobranza","costasprocesales","edictos"};
                if(Arrays.stream(keys).anyMatch(k->!columns.containsKey(k)||duplicates.contains(k)))causes.add("ORIGINAL_TOTAL_FORMULA_UNVERIFIED");
                else {
                    String n=ref(columns.get(keys[0]),row),o=ref(columns.get(keys[1]),row),p=ref(columns.get(keys[2]),row),q=ref(columns.get(keys[3]),row);
                    boolean adjacent=columns.get(keys[1])==columns.get(keys[0])+1&&columns.get(keys[2])==columns.get(keys[1])+1&&columns.get(keys[3])==columns.get(keys[2])+1;
                    if(!formula(totalCell,"SUM("+n+"+"+o+"+"+p+"+"+q+")",adjacent?"SUM("+n+":"+q+")":""))causes.add("ORIGINAL_TOTAL_FORMULA_UNVERIFIED");
                }
            }
        }
        var shares=new ArrayList<Share>();var balances=new ArrayList<Balance>();
        if(parties.state().equals("CONFIRMED")) {
            var distributor=new HistoricalEqualDistribution();
            for(var component:amounts)shares.addAll(distributor.distribute(component,parties.members()));
            for(var member:parties.members()) {
                var values=new HashMap<String,BigDecimal>();shares.stream().filter(s->s.memberKey().equals(member.originKey())).forEach(s->values.put(s.component(),s.amount()));
                BigDecimal saldo=values.keySet().containsAll(Set.of("capital","administrativos","mora"))?
                        values.get("capital").add(values.get("administrativos")).add(values.get("mora")):null;
                if(saldo!=null)try {CalculoFinanciero.validar(saldo);}
                catch(org.springframework.web.server.ResponseStatusException e){saldo=null;causes.add("INDIVIDUAL_DERIVED_AMOUNT_OUT_OF_RANGE");}
                BigDecimal payable=null;
                if(values.keySet().containsAll(Set.of("capital","administrativos","mora","cobranza","costas","edictos"))) {
                    try {
                        var result=CalculoFinanciero.calcular(values.get("capital"),values.get("administrativos"),values.get("mora"),values.get("cobranza"),values.get("edictos"),values.get("costas"));
                        saldo=result.saldoSistema();payable=result.totalCobrar();
                    }catch(org.springframework.web.server.ResponseStatusException e){saldo=null;causes.add("INDIVIDUAL_DERIVED_AMOUNT_OUT_OF_RANGE");}
                }
                balances.add(new Balance(member.originKey(),saldo,payable));
            }
        } else causes.add(parties.cause());
        if(amounts.stream().filter(a->!a.component().equals("reference_claim")).count()!=6)causes.add("COMPLETE_INDIVIDUAL_TOTAL_PENDING");
        causes.add("DRY_RUN_ONLY_CASE_TOTAL_AND_SOLIDARY_RESPONSIBILITY_PRESERVED");
        boolean complete=parties.state().equals("CONFIRMED")&&balances.stream().allMatch(b->b.total()!=null)&&causes.size()==1;
        var originals=new TreeMap<String,BigDecimal>();
        for(String header:List.of("capital","gastosadminitrativos","mora","gastosdecobranza","costasprocesales","edictos","saldosegunelsistema","montoendemanda","totaacobrar")) {
            Cell sourceCell=duplicates.contains(header)?null:cell(row,columns,header);
            boolean cached=sourceCell!=null&&sourceCell.getCellType()==CellType.FORMULA;
            BigDecimal original=cached?cache(sourceCell):literal(sourceCell);
            if(original!=null)originals.put(header+(cached?"_formula_cache_diagnostic_only":"_literal"),original);
        }
        return new CaseDistribution(source,loc,parties,complete?"PROPOSED":"REVIEW",causes.stream().toList(),amounts,shares,balances,claim,originalTotal,originals);
    }
    private Amount caseExpense(String source,Row row,Map<String,Integer> c,Set<String>d,List<Amount> amounts,Mora mora,Set<String> causes) {
        String[] keys={"capital","gastosadminitrativos","mora","saldosegunelsistema","gastosdecobranza","costasprocesales"};
        for(String key:keys)if(!c.containsKey(key)||d.contains(key))return null;
        var k=amount(amounts,"capital");var a=amount(amounts,"administrativos");var m=amount(amounts,"mora");var o=amount(amounts,"cobranza");
        if(k==null||a==null||m==null||o==null||mora.original()==null)return null;
        String kr=ref(c.get(keys[0]),row),ar=ref(c.get(keys[1]),row),mr=ref(c.get(keys[2]),row),nr=ref(c.get(keys[3]),row),or=ref(c.get(keys[4]),row);
        Cell n=cell(row,c,"saldosegunelsistema"),p=cell(row,c,"costasprocesales");
        String saldoRange=c.get(keys[1])==c.get(keys[0])+1&&c.get(keys[2])==c.get(keys[1])+1?"SUM("+kr+":"+mr+")":"";
        String expenseRange=c.get(keys[4])==c.get(keys[3])+1?"SUM("+nr+":"+or+")*0.1":"";
        if(!formula(n,"SUM("+kr+"+"+ar+"+"+mr+")",saldoRange)||!formula(p,"SUM("+nr+"+"+or+")*0.1",expenseRange))return null;
        BigDecimal originalSaldo=k.original().add(a.original()).add(m.original()),cacheSaldo=cache(n),cacheExpense=cache(p);
        if(cacheSaldo==null||cacheExpense==null)return null;
        if(originalSaldo.setScale(2,RoundingMode.HALF_UP).compareTo(cacheSaldo.setScale(2,RoundingMode.HALF_UP))!=0){causes.add("costas:CASE_SALDO_CACHE_CONTRADICTS_COMPONENTS");return null;}
        if(originalSaldo.add(o.original()).multiply(new BigDecimal("0.1")).setScale(2,RoundingMode.HALF_UP).compareTo(cacheExpense.setScale(2,RoundingMode.HALF_UP))!=0){causes.add("costas:CASE_EXPENSE_CACHE_CONTRADICTS_COMPONENTS");return null;}
        BigDecimal base=k.normalized().add(a.normalized()).add(m.normalized()).add(o.normalized());
        try {return new Amount("costas",hash(source+"\0component\0"+c.get("costasprocesales")),cacheExpense,
                new HistoricalEqualDistribution().caseExpense(base,new BigDecimal("0.1"),BigDecimal.ZERO),"VERIFIED_LOCAL_CASE_EXPENSE_10_PERCENT_ONCE");}
        catch(RuntimeException e){return null;}
    }
    private Amount amount(List<Amount>a,String key){return a.stream().filter(v->v.component().equals(key)).findFirst().orElse(null);}
    private String ref(int c,Row r){return CellReference.convertNumToColString(c)+(r.getRowNum()+1);}
    private boolean formula(Cell c,String...allowed){return c!=null&&c.getCellType()==CellType.FORMULA&&Arrays.asList(allowed).contains(c.getCellFormula().replace("$", "").replace(" ", "").toUpperCase(Locale.ROOT));}
    private Cell cell(Row r,Map<String,Integer>c,String key){Integer n=c.get(key);return n==null?null:r.getCell(n);}
    private BigDecimal cache(Cell c){return c!=null&&c.getCellType()==CellType.FORMULA&&c.getCachedFormulaResultType()==CellType.NUMERIC?decimal(((XSSFCell)c).getRawValue()):null;}
    private BigDecimal literal(Cell c){
        if(c==null)return null;
        if(c.getCellType()==CellType.NUMERIC&&!DateUtil.isCellDateFormatted(c))return decimal(((XSSFCell)c).getRawValue());
        if(c.getCellType()==CellType.STRING&&c.getStringCellValue().strip().matches("[+-]?[0-9]+([.,][0-9]+)?"))return decimal(c.getStringCellValue().strip().replace(',','.'));
        return null;
    }
    private BigDecimal decimal(String s){try{if(s==null||s.length()>128)return null;var n=new BigDecimal(s);return n.precision()<=64&&Math.abs((long)n.scale())<=128?n:null;}catch(NumberFormatException e){return null;}}
}
