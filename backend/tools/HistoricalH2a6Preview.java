package com.ffdl.webjudicial.historico.service;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import tools.jackson.databind.json.JsonMapper;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.Status;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** CLI H2A.6. No conecta a PostgreSQL ni acepta IDs/aprobaciones desde navegador. */
public class HistoricalH2a6Preview {
    public static void main(String[] args){try{run(args);}catch(Exception e){System.err.println("H2A6_PREVIEW_FAILED type="+e.getClass().getSimpleName());System.exit(1);}}
    static void run(String[] args)throws Exception {
        if(args.length!=3&&args.length!=4)throw new IllegalArgumentException();
        Path source=Path.of(args[0]),snapshotFile=Path.of(args[1]),out=Path.of(args[2]),privateDir=args.length==4?Path.of(args[3]).toAbsolutePath().normalize():null;
        Path repo=Path.of("").toAbsolutePath();while(repo!=null&&!Files.exists(repo.resolve(".git")))repo=repo.getParent();
        if(privateDir!=null&&(repo==null||!Files.isDirectory(privateDir)||privateDir.toRealPath().startsWith(repo.toRealPath())))throw new IllegalArgumentException();
        byte[] bytes=Files.readAllBytes(source),snapshotBytes=Files.readAllBytes(snapshotFile);
        if(bytes.length>20*1024*1024)throw new IllegalArgumentException();
        var db=JsonMapper.builder().build().readTree(snapshotBytes);
        if(!db.path("database").asString().equals("webjudicial")||!db.path("readOnly").asString().equals("on"))throw new IllegalArgumentException();
        Instant captured=Instant.ofEpochSecond(db.path("capturedEpoch").asLong());
        boolean current=Duration.between(captured,Instant.now()).abs().compareTo(Duration.ofMinutes(5))<=0;
        var entries=new TreeMap<String,Map<Integer,String>>();
        for(String kind:List.of("sucursales","juzgados","tipos_juicio","tipos_garantia","oficiales","estados")) {
            var rows=new TreeMap<Integer,String>();for(var r:db.path("catalogs").path(kind))if(rows.putIfAbsent(r.path("id").asInt(),r.path("nombre").asString())!=null)throw new IllegalArgumentException();entries.put(kind,rows);
        }
        var aliases=new TreeMap<String,String>();var branchNames=new TreeMap<String,String>();var branchIds=new HashMap<Integer,String>();
        for(var r:entries.get("sucursales").entrySet()){String ref=hash("postgresql:127.0.0.1:5433/webjudicial/public.sucursales/"+r.getKey());aliases.put(r.getValue(),ref);branchNames.put(ref,r.getValue());branchIds.put(r.getKey(),ref);}
        var occupied=new TreeMap<String,List<Range>>();branchNames.keySet().forEach(ref->occupied.put(ref,new ArrayList<>()));
        for(var r:db.path("occupancy"))occupied.get(branchIds.get(r.path("sucursal_id").asInt())).add(new Range(r.path("correlativo").asInt(),r.path("correlativo").asInt()));
        var catalogs=new CatalogSnapshot(hash(new String(snapshotBytes,StandardCharsets.UTF_8)),captured,current,entries);
        var nullable=new TreeSet<String>();
        for(var column:db.path("schema"))if(column.path("table").asString().equals("casos")&&column.path("nullable").asString().equals("YES"))nullable.add(column.path("column").asString());
        var input=new HistoricalEligibilityInputs(catalogs,null,null,null,
                new SchemaCompatibility(catalogs.fingerprint(),nullable));
        var reader=new HistoricalWorkbookReader();var h12=new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader));
        var preview=new HistoricalBatchPlanner(reader,h12).preview(bytes,"abogado-ejemplo-h1","",new BranchCatalog(aliases),
                new Inventory(hash("readonly:127.0.0.1:5433/webjudicial/public.casos"),captured,occupied),null,
                hash("offline-review-not-an-authenticated-import-user"),captured,input);
        var batch=preview.batch();Files.createDirectories(out);
        save(out,"eligibilidad.csv",batch.eligibility().csv());save(out,"catalogos-por-expediente.csv",batch.eligibility().catalogCsv());
        save(out,"previsualizacion.csv",batch.csv());save(out,"actuaciones-por-caso.csv",batch.actionPlan().csv(batch.sourceSnapshot()));
        save(out,"normalizacion-financiera.csv",batch.financial().csv(batch.sourceSnapshot()));save(out,"distribucion-financiera.csv",batch.distribution().csv(batch.sourceSnapshot()));
        var matrix=new StringBuilder("sheet,row,source_id,sucursal,correlativo_anonimo,eligibility,source,catalogs,identity_financial,actions,persistence,parties,individual_saldos,individual_totals,linked_actions,pending_local_actions,omitted_local_actions,historical_date,formula_digest,source_issues,persistence_issues,technical_issues\n");
        var dates=new StringBuilder("sheet,row,column,source_id,state,value_state,original_formula_digest\n");
        var privateDates=new StringBuilder("sheet,row,column,source_id,original_formula_utf8_base64\n");
        var business=new StringBuilder("sheet,row,source_id,decision,source_column,source_shape,default_proposal\n");
        var proposals=new TreeMap<String,Set<Integer>>();var raw=new TreeMap<String,String>();var proposalKind=new TreeMap<String,String>();
        var reasons=new TreeMap<String,Set<Integer>>();var dateColumns=new TreeSet<Integer>();int dateFormulas=0;
        var rules = new HistoricalApprovedRules();
        try(var wb=new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            for(var c:batch.eligibility().cases()) {
                var number=preview.h12().numbers().stream().filter(n->n.sourceId().equals(c.sourceId())).findFirst().orElseThrow();
                var d=batch.distribution().cases().stream().filter(v->v.sourceId().equals(c.sourceId())).findFirst().orElseThrow();
                var f=batch.feasibility().cases().stream().filter(v->v.sourceId().equals(c.sourceId())).findFirst().orElseThrow();
                var sheet=wb.getSheetAt(c.location().sheet()-1);var row=sheet.getRow(c.location().row()-1);
                var h=reader.findHeader(sheet,Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),c.location().sheet()-1);
                var columns=new TreeMap<String,Integer>();var duplicates=new HashSet<String>();
                for(var cell:sheet.getRow(h.row())) {
                    String label=reader.normalize(reader.text(cell));
                    if(columns.putIfAbsent(label,cell.getColumnIndex())!=null)duplicates.add(label);
                }
                String p=c.location().sheet()+","+c.location().row()+","+c.sourceId();
                var local=batch.actionPlan().actions().stream().filter(a->c.sourceId().equals(a.caseSourceId())).toList();
                matrix.append(p).append(',').append(branchNames.getOrDefault(number.branchRef(),"UNKNOWN")).append(",COR-").append(number.historicalDigest().substring(0,12)).append(',').append(c.status()).append(',').append(c.sourceState()).append(',').append(c.catalogsState()).append(',').append(c.identityFinancialState()).append(',').append(c.actionsState()).append(',').append(c.persistenceState()).append(',').append(d.parties().state().equals("CONFIRMED")?d.parties().members().size():"UNKNOWN").append(',').append(d.balances().stream().filter(b->b.saldo()!=null).count()).append(',').append(d.balances().stream().filter(b->b.total()!=null).count()).append(',').append(local.stream().filter(a->a.state()==HistoricalActionReport.State.ASSOCIATED).count()).append(',').append(local.stream().filter(a->a.state()==HistoricalActionReport.State.PENDING).count()).append(',').append(local.stream().filter(a->a.state()==HistoricalActionReport.State.OMITTED).count()).append(',').append(f.historicalUpdated().state()).append(',').append(f.historicalUpdated().originalFormula()==null?"":hash(batch.sourceSnapshot()+"\0"+c.sourceId()+"\0"+f.historicalUpdated().originalFormula())).append(',').append(String.join("|",c.sourceIssues())).append(',').append(String.join("|",c.persistenceIssues())).append(',').append(String.join("|",c.technicalIssues())).append('\n');
                for(String reason:c.sourceIssues())reasons.computeIfAbsent("SOURCE/"+reason,k->new TreeSet<>()).add(c.location().row());
                for(String reason:c.persistenceIssues())reasons.computeIfAbsent("PERSISTENCE/"+reason,k->new TreeSet<>()).add(c.location().row());
                for(String reason:c.technicalIssues())reasons.computeIfAbsent("TECHNICAL/"+reason,k->new TreeSet<>()).add(c.location().row());
                int dateCol=columns.getOrDefault("fechadeactualizacion",-1)+1;
                String formula=f.historicalUpdated().originalFormula();
                dates.append(c.location().sheet()).append(',').append(c.location().row()).append(',').append(dateCol).append(',').append(c.sourceId()).append(',').append(f.historicalUpdated().state()).append(',').append(f.historicalUpdated().value()==null?"NULL":"LITERAL_PRESERVED").append(',').append(formula==null?"":hash(batch.sourceSnapshot()+"\0"+c.sourceId()+"\0"+formula)).append('\n');
                if(formula!=null){dateFormulas++;dateColumns.add(dateCol);privateDates.append(c.location().sheet()).append(',').append(c.location().row()).append(',').append(dateCol).append(',').append(c.sourceId()).append(',').append(Base64.getEncoder().encodeToString(formula.getBytes(StandardCharsets.UTF_8))).append('\n');}
                for(var cat:c.catalogs()) {
                    if(cat.referenceDigest().isEmpty())continue;String key=cat.catalog()+":"+cat.referenceDigest();
                    proposals.computeIfAbsent(key,k->new TreeSet<>()).add(c.location().row());proposalKind.put(key,cat.state());
                    String header=switch(cat.catalog()){case "juzgados"->"juzgado";case "oficiales"->"oficial";case "tipos_juicio"->"tipodejuicio";case "tipos_garantia"->"tipodegarantia";default->"estado";};
                    Integer col=columns.get(header);Cell cell=col==null?null:row.getCell(col);
                    raw.put(key,cell==null?"":cell.getCellType()==CellType.FORMULA?cell.getCellFormula():reader.text(cell));
                }
                for(var flag:new TreeMap<>(HistoricalEligibilityPlanner.FLAGS).entrySet()) {
                    Integer col=columns.get(flag.getValue());Cell cell=col==null?null:row.getCell(col);
                    var mark=rules.mark(cell,col,duplicates.contains(flag.getValue()));
                    if(HistoricalApprovedRules.importValue(flag.getKey(),mark)==null)business.append(p).append(',').append(flag.getKey()).append(',').append(mark.column())
                            .append(',').append(mark.cause()).append(",NONE_UNTIL_BUSINESS_APPROVAL\n");
                }
                business.append(p).append(",JUDICIAL_STATE,0,NO_APPROVED_CORRESPONDENCE,NONE_UNTIL_BUSINESS_APPROVAL\n");
            }
        }
        save(out,"matriz-expedientes.csv",matrix.toString());save(out,"fecha-historica-procedencia.csv",dates.toString());if(privateDir!=null)save(privateDir,"fechas-originales-base64.csv",privateDates.toString());save(out,"decisiones-pendientes.csv",business.toString());
        var prop=new StringBuilder("proposal_ref,catalog,reference_digest,source_rows,state,creation_or_mapping,assigned_id\n");var priv=new StringBuilder("proposal_ref,catalog,source_text_or_formula_utf8_base64\n");int n=0;
        for(var e:proposals.entrySet()){String[] key=e.getKey().split(":",2);String ref="PROPOSAL-"+String.format(Locale.ROOT,"%03d",++n);prop.append(ref).append(',').append(key[0]).append(',').append(key[1]).append(',').append(e.getValue().stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"))).append(',').append(proposalKind.get(e.getKey())).append(",REVIEW_ONLY_NO_CREATION_NO_ID,\n");priv.append(ref).append(',').append(key[0]).append(',').append(Base64.getEncoder().encodeToString(raw.get(e.getKey()).getBytes(StandardCharsets.UTF_8))).append('\n');}
        save(out,"catalogos-propuestas.csv",prop.toString());if(privateDir!=null)save(privateDir,"catalogos-originales-base64.csv",priv.toString());
        var groups=new StringBuilder("category,cause,distinct_cases,source_rows\n");reasons.forEach((k,v)->{String[] parts=k.split("/",2);groups.append(parts[0]).append(',').append(parts[1]).append(',').append(v.size()).append(',').append(v.stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"))).append('\n');});save(out,"causas-agrupadas.csv",groups.toString());
        var summary=new StringBuilder("DRY_RUN=true\nWRITES=0\nRULE="+HistoricalBatchPlanner.RULE_VERSION+"\nDATABASE_SNAPSHOT_CURRENT="+current+"\nDATABASE_CAPTURED_AT="+captured+"\nSOURCE_SHA256="+batch.sourceSnapshot()+"\n");
        for(var status:Status.values())summary.append(status).append('=').append(batch.eligibility().cases().stream().filter(c->c.status()==status).count()).append('\n');
        summary.append("historicalDateFormulasPreservedAsNull=").append(dateFormulas).append("\noriginalDateColumns=").append(dateColumns).append("\nlinkedActions=").append(batch.actionPlan().associated()).append("\npendingActions=").append(batch.actionPlan().pending()).append("\npendingSheets=").append(batch.actionPlan().sheets().stream().filter(s->s.caseSourceId()==null).count()).append("\nidentifiedMembers=").append(batch.distribution().identifiedMembers()).append("\ncompleteIndividualTotals=").append(batch.distribution().cases().stream().flatMap(c->c.balances().stream()).filter(b->b.total()!=null).count()).append('\n');
        if(!Arrays.equals(bytes,Files.readAllBytes(source)))throw new IllegalStateException();summary.append("ORIGINAL_UNCHANGED=true\n");save(out,"resumen.txt",summary.toString());System.out.print(summary);
    }
    static void save(Path dir,String name,String text)throws Exception{Files.writeString(dir.resolve(name),text,StandardOpenOption.CREATE_NEW);}
}
