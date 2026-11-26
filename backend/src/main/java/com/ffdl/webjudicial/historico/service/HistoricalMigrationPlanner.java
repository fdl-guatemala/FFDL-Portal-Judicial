package com.ffdl.webjudicial.historico.service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.*;
import com.ffdl.webjudicial.historico.dto.ReconciliationReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanReport.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H1.2: aplicación en una vista DRY-RUN nueva, sin alterar H1/H1.1 ni fuentes. */
public final class HistoricalMigrationPlanner {
    private final HistoricalWorkbookReader reader;
    private final HistoricalReconciliation reconciliation;
    private final HistoricalEvidence evidence;
    public HistoricalMigrationPlanner(HistoricalWorkbookReader reader,HistoricalReconciliation reconciliation) {
        this.reader=reader;this.reconciliation=reconciliation;this.evidence=new HistoricalEvidence(reader);
    }
    public HistoricalPlanReport planFile(byte[] bytes,String namespace,Path auxiliary,BranchCatalog catalog,Inventory inventory)throws IOException {
        // Solo lectura, sin seguir enlaces ni modificar el archivo auxiliar.
        try(var input=Files.newInputStream(auxiliary,LinkOption.NOFOLLOW_LINKS)) {
            byte[] content=input.readNBytes(1024*1024+1);
            if(content.length>1024*1024)throw new IllegalArgumentException("Archivo auxiliar fuera de límite");
            return plan(bytes,namespace,new String(content,StandardCharsets.UTF_8),catalog,inventory);
        }
    }
    public static List<Correction> parseCorrections(String csv) {
        if(csv.isBlank())return List.of();
        String[] lines=csv.split("\\R");
        if(lines.length>10001||!lines[0].equals("snapshot,catalog_snapshot,sheet_source_id,case_source_id,branch_ref,identity_type,identity_digest"))
            throw new IllegalArgumentException("Cabecera o tamaño de correspondencias H1.2 inválido");
        var result=new ArrayList<Correction>();
        for(int r=1;r<lines.length;r++) {
            if(lines[r].isBlank())continue;String[] f=lines[r].split(",",-1);
            if(f.length!=7)throw new IllegalArgumentException("Fila auxiliar H1.2 inválida");
            for(int c=0;c<f.length;c++)f[c]=f[c].strip();
            result.add(new Correction(f[0],f[1],f[2],f[3],f[4],f[5],f[6]));
        }
        return List.copyOf(result);
    }
    public HistoricalPlanReport plan(byte[] bytes,String namespace,String auxiliaryCsv,BranchCatalog catalog,Inventory inventory) {
        Objects.requireNonNull(catalog);
        if(inventory!=null&&!new HashSet<>(catalog.aliases().values()).containsAll(inventory.occupied().keySet()))
            throw new IllegalArgumentException("Inventario contiene sucursal no verificada");
        var corrections=parseCorrections(auxiliaryCsv);
        var base=reconciliation.reconcile(bytes,namespace,List.of());
        String inv=inventory==null?"NONE":inventory.fingerprint();
        if(base.incidents().stream().anyMatch(i->i.location().sheet()==0&&i.severity()==Severity.ERROR)) {
            var rejected=corrections.stream().map(c->new CorrectionDecision(c,new Location(0,0),false,"WORKBOOK_REJECTED")).toList();
            return new HistoricalPlanReport(base.snapshot(),hash(namespace),catalog.fingerprint(),inv,base,List.of(),List.of(),rejected);
        }
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var historical=reader.read(bytes,namespace);
            var fields=new HashMap<String,HistoricalEvidence.Fields>();
            var sourceCells=new HashMap<String,Row>();
            for(var c:historical.cases()) {
                int s=c.location().sheet()-1;var h=reader.findHeader(wb.getSheetAt(s),Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),s);
                Row row=wb.getSheetAt(s).getRow(c.location().row()-1);
                fields.put(c.sourceId(),evidence.summary(row,wb.getSheetAt(s).getRow(h.row())));sourceCells.put(c.sourceId(),row);
            }
            var candidates=new ArrayList<CorrelativoProposalPlanner.Candidate>();
            for(var c:historical.cases()) {
                var f=fields.get(c.sourceId());Integer col=f.columns().get("CORRELATIVO");
                Cell cell=col==null?null:sourceCells.get(c.sourceId()).getCell(col);
                Integer n=f.invalid().contains("CORRELATIVO")?null:HistoricalEvidence.positive(f.get("CORRELATIVO"));
                String digest=identityDigest(namespace,"CORRELATIVO",n==null?"INVALID_OR_MISSING@"+base.snapshot()+c.sourceId():n.toString());
                candidates.add(new CorrelativoProposalPlanner.Candidate(c.sourceId(),c.location(),col==null?0:col+1,catalog.resolve(f.get("BRANCH")),n,digest,
                        reader.blank(cell)?"MISSING_CORRELATIVE":"INVALID_CORRELATIVE"));
            }
            // Salida independiente: las propuestas no se incorporan a fields ni a ninguna asociación.
            var numbers=new CorrelativoProposalPlanner().plan(candidates,inventory);
            var formulas=new ArrayList<FormulaDecision>();var recovered=new HashMap<String,String>();
            for(var c:historical.cases()) {
                var f=fields.get(c.sourceId());Integer col=f.columns().get("EXPEDIENTE");
                Cell cell=col==null?null:sourceCells.get(c.sourceId()).getCell(col);
                if(cell!=null&&cell.getCellType()==CellType.FORMULA)formulas.add(recover(wb,namespace,c,f,cell,catalog,fields,recovered));
            }
            var sheets=new ArrayList<>(base.sheets());var decisions=new ArrayList<CorrectionDecision>();
            var acceptedLinks=new HashMap<Integer,String>();
            for(var correction:corrections) {
                var sheet=base.sheets().stream().filter(s->s.sourceId().equals(correction.sheetSourceId())).findFirst();
                var owner=historical.cases().stream().filter(c->c.sourceId().equals(correction.caseSourceId())).findFirst();
                String cause=validate(correction,corrections,base,sheet.orElse(null),owner.orElse(null),wb,fields,recovered,catalog,numbers,namespace);
                boolean accepted=cause.equals("VERIFIED_ORIGINAL_IDENTITY");
                decisions.add(new CorrectionDecision(correction,sheet.map(SheetResult::location).orElse(new Location(0,0)),accepted,cause));
                if(accepted)acceptedLinks.put(sheet.get().location().sheet(),owner.get().sourceId());
            }
            // Aplicar todas las decisiones juntas solo después de validar duplicados contra el plan completo.
            for(int n=0;n<sheets.size();n++) {
                var s=sheets.get(n);String owner=acceptedLinks.get(s.location().sheet());
                if(owner!=null)sheets.set(n,new SheetResult(s.sourceId(),s.location(),Link.MANUAL_VERIFIED,owner,List.of(owner),"MANUAL_VERIFIED_ORIGINAL_IDENTITY"));
            }
            var actions=base.actions().stream().map(a->{
                String owner=acceptedLinks.get(a.location().sheet());
                if(owner==null)return a;
                boolean promote=a.disposition()==Disposition.PENDING&&a.reason().equals("ASSOCIATION_REQUIRES_REVIEW");
                return new ActionResult(a.sourceId(),a.location(),promote?Disposition.VALID:a.disposition(),promote?"MANUAL_VERIFIED_INTERNAL_ASSOCIATION":a.reason(),a.hasValidDate(),owner);
            }).toList();
            var view=new ReconciliationReport(base.snapshot(),base.cases(),sheets,actions,base.incidents(),List.of(),base.datedRows(),base.nativeDatedRows());
            return new HistoricalPlanReport(base.snapshot(),hash(namespace),catalog.fingerprint(),inv,view,numbers,formulas,decisions);
        }catch(IOException e){throw new IllegalArgumentException("No se pudo abrir el archivo histórico");}
    }
    private String validate(Correction m,List<Correction> all,ReconciliationReport base,SheetResult sheet,HistoricalReport.Case owner,
            XSSFWorkbook wb,Map<String,HistoricalEvidence.Fields> fields,Map<String,String> recovered,BranchCatalog catalog,
            List<NumberDecision> numbers,String namespace) {
        if(!base.snapshot().equals(m.snapshot()))return "STALE_SNAPSHOT";
        if(!catalog.fingerprint().equals(m.catalogSnapshot()))return "STALE_BRANCH_CATALOG";
        if(sheet==null||owner==null)return "UNKNOWN_ORIGIN";
        if(all.stream().filter(x->x.sheetSourceId().equals(m.sheetSourceId())||x.caseSourceId().equals(m.caseSourceId())).count()>1)return "DUPLICATE_CORRECTION";
        if(sheet.link()!=Link.PENDING||base.sheets().stream().anyMatch(s->m.caseSourceId().equals(s.caseSourceId())))return "ALREADY_ASSIGNED";
        var f=fields.get(owner.sourceId());
        if(f.invalid().contains("BRANCH")||f.invalid().contains("PROCESO"))return "UNVERIFIABLE_SUMMARY_IDENTITY";
        if(f.get("EXPEDIENTE").length()>50||f.get("PROCESO").length()>50)return "IDENTIFIER_EXCEEDS_CONTRACT";
        if(!m.branchRef().equals(catalog.resolve(f.get("BRANCH"))))return "BRANCH_UNVERIFIED_OR_CONFLICTING";
        if(numbers.stream().anyMatch(n->n.sourceId().equals(owner.sourceId())&&n.state().equals("CONFLICT")))return "CORRELATIVE_CONFLICT";
        if(f.invalid().contains("EXPEDIENTE")&&!recovered.containsKey(owner.sourceId()))return "EXPEDIENTE_REQUIRES_MANUAL_REVIEW";
        if(base.incidents().stream().anyMatch(i->i.severity()==Severity.ERROR&&i.location().equals(owner.location())&&!i.cause().equals("IDENTIFIER_TYPE_AMBIGUOUS")))return "CONTRADICTORY_SUMMARY";
        var target=evidence.ficha(wb.getSheetAt(sheet.location().sheet()-1));
        if(!target.invalid().isEmpty())return "UNVERIFIABLE_FICHA_IDENTITY";
        if(target.get("EXPEDIENTE").length()>50||target.get("PROCESO").length()>50)return "IDENTIFIER_EXCEEDS_CONTRACT";
        if(!target.get("BRANCH").isBlank()&&!m.branchRef().equals(catalog.resolve(target.get("BRANCH"))))return "FICHA_BRANCH_CONFLICT";
        for(String key:List.of("EXPEDIENTE","PROCESO","CORRELATIVO")) {
            String a=key.equals("EXPEDIENTE")?recovered.getOrDefault(owner.sourceId(),f.get(key)):f.get(key),b=target.get(key);
            if(!a.isBlank()&&!b.isBlank()&&!a.equals(b))return "IDENTIFIER_CONFLICT";
        }
        String value=m.identityType().equals("EXPEDIENTE")?recovered.getOrDefault(owner.sourceId(),f.get("EXPEDIENTE")):f.get(m.identityType());
        if(m.identityType().equals("CORRELATIVO")&&(f.invalid().contains("CORRELATIVO")||HistoricalEvidence.positive(value)==null))return "GENERATED_OR_INVALID_IDENTITY_FORBIDDEN";
        if(value.isBlank()||!value.equals(target.get(m.identityType())))return "NO_SHARED_ORIGINAL_IDENTIFIER";
        if(!identityDigest(namespace,m.identityType(),value).equals(m.identityDigest()))return "IDENTITY_DIGEST_MISMATCH";
        return "VERIFIED_ORIGINAL_IDENTITY";
    }
    private FormulaDecision recover(XSSFWorkbook wb,String namespace,HistoricalReport.Case source,HistoricalEvidence.Fields f,Cell cell,
            BranchCatalog catalog,Map<String,HistoricalEvidence.Fields> all,Map<String,String> recovered) {
        String cause="FORMULA_NOT_DIRECT_INTERNAL_REFERENCE",candidate="";Location location=null;
        var match=HistoricalEvidence.REFERENCE.matcher(cell.getCellFormula());
        if(match.matches()) {
            String name=match.group(1)==null?match.group(2):match.group(1).replace("''", "'");int s=wb.getSheetIndex(name);
            int r=Integer.parseInt(match.group(4))-1,col=org.apache.poi.ss.util.CellReference.convertColStringToIndex(match.group(3));
            cause="FORMULA_TARGET_INVALID";
            if(s>=0&&r<=10000&&col<16384) {
                location=new Location(s+1,r+1);Cell target=evidence.cell(wb,s,r,col);
                cause="FORMULA_TARGET_NOT_LITERAL_EXPEDIENTE";
                Row labelRow=r>0?wb.getSheetAt(s).getRow(r-1):null;
                boolean expediente=labelRow!=null&&"EXPEDIENTE".equals(evidence.field(reader.text(labelRow.getCell(col))));
                if(target!=null&&target.getCellType()!=CellType.FORMULA&&expediente) {
                    String value=reader.identifier(target);cause="FORMULA_TARGET_EMPTY_OR_AMBIGUOUS";
                    if(!value.isBlank()&&value.length()<=50) {
                        candidate=identityDigest(namespace,"EXPEDIENTE",value);var t=evidence.ficha(wb.getSheetAt(s));
                        String branch=catalog.resolve(f.get("BRANCH"));cause="FORMULA_IDENTITY_NOT_INDEPENDENTLY_VERIFIED";
                        boolean identity=false;
                        for(String key:List.of("PROCESO","CORRELATIVO")) {
                            String original=f.get(key);
                            if(original.isBlank()||f.invalid().contains(key)||!original.equals(t.get(key)))continue;
                            if(key.equals("CORRELATIVO")&&HistoricalEvidence.positive(original)==null)continue;
                            long count=all.values().stream().filter(a->Objects.equals(branch,catalog.resolve(a.get("BRANCH")))&&original.equals(a.get(key))).count();
                            if(count==1)identity=true;
                        }
                        boolean conflict=List.of("PROCESO","CORRELATIVO").stream().anyMatch(k->!f.get(k).isBlank()&&!t.get(k).isBlank()&&!f.get(k).equals(t.get(k)));
                        if(branch!=null&&branch.equals(catalog.resolve(t.get("BRANCH")))&&identity&&!conflict&&t.invalid().isEmpty()) {
                            var raw=(XSSFCell)cell;
                            if(raw.getCTCell().isSetV()&&!cachedIdentifier(raw).equals(value))cause="FORMULA_CACHE_CONFLICT";
                            else {cause="FORMULA_IDENTITY_VERIFIED";recovered.put(source.sourceId(),value);}
                        }
                    }
                }
            }
        }
        return new FormulaDecision(source.sourceId(),source.location(),cell.getColumnIndex()+1,recovered.containsKey(source.sourceId())?"RECOVERED_DRY_RUN":"REVIEW",cause,candidate,location);
    }
    private String cachedIdentifier(XSSFCell cell) {
        try {
            var xml=cell.getCTCell();String raw=xml.getV();if(raw==null)return "";
            String type=xml.isSetT()?xml.getT().toString():"n";
            if(type.equals("str"))return raw.strip();
            if(type.equals("s")) {
                if(!raw.matches("[0-9]{1,9}"))return "";
                int index=Integer.parseInt(raw);var strings=cell.getSheet().getWorkbook().getSharedStringSource();
                return index<strings.getUniqueCount()?strings.getItemAt(index).getString().strip():"";
            }
            if(!type.equals("n"))return "";
            var n=new java.math.BigDecimal(raw).toBigIntegerExact();
            return n.signum()>=0&&n.toString().length()<=15?n.toString():"";
        }catch(ArithmeticException|NumberFormatException e){return "";}
    }
}
