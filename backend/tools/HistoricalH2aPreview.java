import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import com.ffdl.webjudicial.historico.service.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Solo lectura de fuentes. Informes seudonimos y procedencia opcional en destino privado externo. */
public class HistoricalH2aPreview {
    public static void main(String[] args) {
        try {run(args);}catch(Exception e){
            System.err.println("H2A_PREVIEW_FAILED type="+e.getClass().getSimpleName());System.exit(1);
        }
    }
    static void run(String[] args)throws Exception {
        if(args.length!=3&&args.length!=4)throw new IllegalArgumentException();
        Path workbook=Path.of(args[0]),catalogFolder=Path.of(args[1]),out=Path.of(args[2]);
        Path privateOut=args.length==4?Path.of(args[3]).toAbsolutePath().normalize():null;
        if(privateOut!=null) {
            Path repo=Path.of("").toAbsolutePath().normalize();while(repo!=null&&!Files.exists(repo.resolve(".git")))repo=repo.getParent();
            if(repo==null||Files.exists(privateOut)||!Files.isDirectory(privateOut.getParent())||privateOut.getParent().toRealPath().startsWith(repo))
                throw new IllegalArgumentException();
        }
        if(Files.size(workbook)>20*1024*1024)throw new IllegalArgumentException();
        byte[] original=Files.readAllBytes(workbook);
        var expected=Map.of(694,"GUA,Guatemala",695,"MAZ,Mazatenango",696,"QUE,Quetzaltenango");
        var aliases=new TreeMap<String,String>();var ids=new HashMap<Integer,String>();
        var rows=Files.readAllLines(catalogFolder.resolve("catalogo-real.csv"),StandardCharsets.UTF_8);
        if(rows.size()!=4||!rows.getFirst().replace("\ufeff","").equals("branch_id,codigo,nombre"))throw new IllegalArgumentException();
        for(String row:rows.subList(1,rows.size())) {
            String[] f=row.split(",",-1);int id=Integer.parseInt(f[0]);
            if(!Objects.equals(expected.get(id),f[1]+","+f[2]))throw new IllegalArgumentException();
            String ref=hash("postgresql:127.0.0.1:5433/webjudicial/public.sucursales/"+id);
            if(ids.putIfAbsent(id,ref)!=null||aliases.putIfAbsent(f[2],ref)!=null)throw new IllegalArgumentException();
        }
        var occupied=new TreeMap<String,List<Range>>();ids.values().forEach(ref->occupied.put(ref,new ArrayList<>()));
        var lines=Files.readAllLines(catalogFolder.resolve("ocupacion-real.csv"),StandardCharsets.UTF_8);
        if(!lines.getFirst().replace("\ufeff","").equals("sucursal_id,correlativo"))throw new IllegalArgumentException();
        for(String line:lines.subList(1,lines.size())) {
            String[] f=line.split(",",-1);int n=Integer.parseInt(f[1]);occupied.get(ids.get(Integer.parseInt(f[0]))).add(new Range(n,n));
        }
        Instant captured=Instant.ofEpochSecond(Long.parseLong(Files.readString(catalogFolder.resolve("captura-inventario-epoch.txt")).strip().replace("\ufeff","")));
        var inventory=new Inventory(hash("readonly:127.0.0.1:5433/webjudicial/public.casos"),captured,occupied);
        var reader=new HistoricalWorkbookReader();var h12=new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader));
        var planner=new HistoricalBatchPlanner(reader,h12);
        // No hay ledger desplegado ni sesión de importación autenticada. No simular que existen.
        var report=planner.preview(original,"abogado-ejemplo-h1","",new BranchCatalog(aliases),inventory,null,
                hash("offline-review-not-an-authenticated-import-user"),Instant.now());
        Files.createDirectories(out);
        Files.writeString(out.resolve("previsualizacion.csv"),report.batch().csv(),StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("manifiesto.csv"),report.batch().manifestCsv(),StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("h12-evidencia.csv"),report.h12().csv(),StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("normalizacion-financiera.csv"),report.batch().financial().csv(report.batch().sourceSnapshot()),StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("actuaciones-por-caso.csv"),report.batch().actionPlan().csv(report.batch().sourceSnapshot()),StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("factibilidad-individual.csv"),report.batch().feasibility().csv(report.batch().sourceSnapshot()),StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("distribucion-financiera.csv"),report.batch().distribution().csv(report.batch().sourceSnapshot()),StandardOpenOption.CREATE_NEW);
        if(privateOut!=null)Files.writeString(privateOut.resolveSibling(privateOut.getFileName()+".distribucion.csv"),report.batch().distribution().restrictedCsv(report.batch().sourceSnapshot()),StandardOpenOption.CREATE_NEW);
        if(privateOut!=null)Files.writeString(privateOut,report.batch().financial().restrictedCsv(report.batch().sourceSnapshot()),StandardOpenOption.CREATE_NEW);
        var summary=new StringBuilder();
        summary.append("DRY_RUN=true\nWRITES=0\nLEDGER=NOT_DEPLOYED\nAUTHENTICATED_IMPORT_USER=UNRESOLVED\n");
        summary.append("cases=").append(report.h12().reconciliation().cases().size()).append('\n');
        summary.append("linked=").append(report.batch().actionPlan().sheets().stream().filter(s->s.caseSourceId()!=null).count()).append('\n');
        summary.append("pendingSheets=").append(report.batch().actionPlan().sheets().stream().filter(s->s.caseSourceId()==null).count()).append('\n');
        summary.append("associatedCaseActions=").append(report.batch().actionPlan().associated()).append('\n');
        summary.append("pendingActions=").append(report.batch().actionPlan().pending()).append('\n');
        summary.append("caseHistories=").append(report.batch().actionPlan().histories().size()).append('\n');
        summary.append("associatedActionsUnknownHistoricalAuthor=").append(report.batch().actionPlan().actions().stream().filter(a->a.state().name().equals("ASSOCIATED")&&a.historicalAuthorRef()==null).count()).append('\n');
        summary.append("validActionsH12=").append(report.h12().reconciliation().validActions()).append('\n');
        summary.append("pendingActionsH12=").append(report.h12().reconciliation().pendingActions()).append('\n');
        summary.append("discardedActionsH12=").append(report.h12().reconciliation().discardedActions()).append('\n');
        summary.append("financialRule=").append(HistoricalBatchPlanner.RULE_VERSION).append('\n');
        summary.append("normalizedMora=").append(report.batch().financial().mora().stream().filter(m->m.state().name().equals("NORMALIZED")).count()).append('\n');
        summary.append("changedMora=").append(report.batch().financial().mora().stream().filter(m->m.state().name().equals("NORMALIZED")&&m.changed()).count()).append('\n');
        summary.append("accumulatedMoraDifference=").append(report.batch().financial().accumulatedDifference().toPlainString()).append('\n');
        summary.append("dependentTotalsManualReview=").append(report.batch().financial().totals().stream().filter(t->Set.of("CHANGED_REVIEW","RETAINED_REVIEW").contains(t.state().name())).count()).append('\n');
        summary.append("unverifiedTotalsManualReview=").append(report.batch().financial().totals().stream().filter(t->t.state().name().equals("UNVERIFIED_REVIEW")).count()).append('\n');
        summary.append("acceptedRepresentationComponents=").append(report.batch().financial().components().stream().filter(c->c.accepted()).count()).append('\n');
        summary.append("verifiedIndividuals=").append(report.batch().feasibility().identifiedPeople()).append('\n');
        summary.append("calculableIndividualBalances=").append(report.batch().feasibility().calculableBalances()).append('\n');
        summary.append("pendingIndividualPartySets=").append(report.batch().feasibility().cases().stream().filter(c->!c.individualBalanceCalculable()).count()).append('\n');
        summary.append("potentialCaseIdentityIntents=").append(report.batch().feasibility().cases().size()).append('\n');
        summary.append("numericIdentityValuesAssigned=0\n");
        summary.append("identifiedDistributionMembers=").append(report.batch().distribution().identifiedMembers()).append('\n');
        summary.append("proposedIndividualSaldos=").append(report.batch().distribution().balancesProposed()).append('\n');
        summary.append("proposedCompleteIndividualTotals=").append(report.batch().distribution().cases().stream().flatMap(c->c.balances().stream()).filter(b->b.total()!=null).count()).append('\n');
        summary.append("inferredEmptyEdictos=").append(report.batch().distribution().cases().stream().flatMap(c->c.components().stream()).filter(a->a.inferredFromEmpty()).count()).append('\n');
        summary.append("distributedComponentAmounts=").append(report.batch().distribution().cases().stream().flatMap(c->c.shares().stream()).filter(s->!s.component().equals("reference_claim")).count()).append('\n');
        summary.append("distributedReferenceClaimAmounts=").append(report.batch().distribution().cases().stream().flatMap(c->c.shares().stream()).filter(s->s.component().equals("reference_claim")).count()).append('\n');
        summary.append("casesWithUnconfirmedMembers=").append(report.batch().distribution().cases().stream().filter(c->!c.parties().state().equals("CONFIRMED")).count()).append('\n');
        summary.append("remainderCentAllocations=").append(report.batch().distribution().cases().stream().flatMap(c->c.shares().stream()).filter(s->s.remainderCent()&&!s.component().equals("reference_claim")).count()).append('\n');
        summary.append("optionalCreditAbsent=").append(report.batch().feasibility().cases().stream().filter(c->c.credit().state().equals("ABSENT_NULL_ALLOWED")).count()).append('\n');
        summary.append("historicalUpdatedAbsent=").append(report.batch().feasibility().cases().stream().filter(c->c.historicalUpdated().state().equals("ABSENT_NULL_ALLOWED")).count()).append('\n');
        summary.append("historicalUpdatedNeedsReview=").append(report.batch().feasibility().cases().stream().filter(c->c.historicalUpdated().state().equals("REVIEW")).count()).append('\n');
        var counts=new TreeMap<String,Integer>();
        for(var c:report.batch().changes())counts.merge(c.kind()+"/"+c.state(),1,Integer::sum);
        for(var f:report.batch().fields())if(f.state().name().equals("BLOCKED")||f.state().name().equals("REVIEW"))
            counts.merge("FIELD/"+f.cause(),1,Integer::sum);
        for(var i:report.h12().reconciliation().incidents())counts.merge(i.cause().equals("AUTHOR_AND_ACTION_SCOPE_UNRESOLVED")?
                "H1_EVIDENCE/AUTHOR_UNRESOLVED_SCOPE_RESOLVED_H2A3":"H1_ISSUE/"+i.severity()+"/"+i.impact()+"/"+i.cause(),1,Integer::sum);
        counts.forEach((key,value)->summary.append(key).append('=').append(value).append('\n'));
        summary.append("numberingIntents=").append(report.batch().branchLocks().stream().filter(b->b.confirmable()).count()).append('\n');
        if(!Arrays.equals(original,Files.readAllBytes(workbook)))throw new IllegalStateException();
        summary.append("ORIGINAL_UNCHANGED=true\n");
        Files.writeString(out.resolve("resumen.txt"),summary.toString(),StandardOpenOption.CREATE_NEW);
        System.out.print(summary);
    }
}
