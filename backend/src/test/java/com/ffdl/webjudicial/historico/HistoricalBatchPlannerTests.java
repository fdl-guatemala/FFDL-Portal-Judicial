package com.ffdl.webjudicial.historico;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.ffdl.webjudicial.historico.config.*;
import com.ffdl.webjudicial.historico.service.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static org.assertj.core.api.Assertions.*;

class HistoricalBatchPlannerTests {
    final Instant now=Instant.parse("2026-11-17T12:00:00Z");
    final String branch=hash("branch"),actor=hash("server-authenticated-actor");
    final BranchCatalog catalog=new BranchCatalog(Map.of("Sucursal sintetica",branch));
    final Inventory inventory=new Inventory(hash("readonly-db"),now,Map.of(branch,List.of()));
    final Ledger empty=new Ledger(hash("ledger-readonly"),now,List.of());
    final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    final HistoricalBatchPlanner planner=new HistoricalBatchPlanner(reader,new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader)));
    XSSFWorkbook workbook() {
        var w=new XSSFWorkbook();var s=w.createSheet("Resumen");var h=s.createRow(0);
        String[] headers={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","fecha de trasalado a Juridico","Capital","Mora","Demandados"};
        for(int i=0;i<headers.length;i++)h.createCell(i).setCellValue(headers[i]);
        var r=s.createRow(1);r.createCell(0).setCellValue(7);r.createCell(1).setCellValue("Sucursal sintetica");
        r.createCell(2).setCellValue("EXP_PRIVADO");r.createCell(3).setCellFormula("'FICHA_PRIVADA'!C6");
        r.createCell(4).setCellValue("2025-12-13");r.createCell(5).setCellValue(0);r.createCell(7).setCellValue("NOMBRE_PRIVADO");
        var f=w.createSheet("FICHA_PRIVADA");var fh=f.createRow(4);fh.createCell(1).setCellValue("FECHA");fh.createCell(2).setCellValue("GESTIONES");
        var a=f.createRow(5);a.createCell(1).setCellValue("2025-12-13");a.createCell(2).setCellValue("DESCRIPCION_PRIVADA");
        return w;
    }
    byte[] bytes(XSSFWorkbook w)throws Exception {var out=new ByteArrayOutputStream();w.write(out);return out.toByteArray();}
    HistoricalBatchPlanner.Preview preview(byte[] b,Ledger ledger){return planner.preview(b,"namespace","",catalog,inventory,ledger,actor,now);}
    @Test void reutilizaH12SinAlterarBytesNiExportarDatosPersonales()throws Exception {
        try(var w=workbook()) {
            byte[] b=bytes(w),copy=b.clone();var p=preview(b,empty);
            assertThat(p.h12().reconciliation().cases()).hasSize(1);assertThat(p.h12().reconciliation().validActions()).isEqualTo(1);
            assertThat(p.batch().changes()).hasSize(3);assertThat(p.batch().changes()).allMatch(c->c.state()==State.REVIEW);
            assertThat(p.batch().csv()+p.batch()).doesNotContain("PRIVAD","2025-12-13","Sucursal sintetica");
            assertThat(b).isEqualTo(copy);
        }
    }
    @Test void mismoArchivoGeneraMismoLoteYClavesSinDuplicados()throws Exception {
        try(var w=workbook()) {
            byte[] b=bytes(w);var first=preview(b,empty).batch();var second=preview(b,empty).batch();
            assertThat(first).isEqualTo(second);
            assertThat(first.changes()).extracting(Change::originKey).doesNotHaveDuplicates();
            assertThat(first.branchLocks()).hasSize(1);assertThat(first.branchLocks().getFirst().branchRef()).isEqualTo(branch);
        }
    }
    @Test void registroConfirmadoSeOmiteYContenidoModificadoSeBloquea()throws Exception {
        try(var w=workbook()) {
            byte[] b=bytes(w);var p=preview(b,empty).batch();
            var receipts=p.changes().stream().map(c->new Receipt(c.originKey(),p.sourceSnapshot(),c.contentDigest(),hash(c.originKey()+"target"),0)).toList();
            var ledger=new Ledger(hash("db-ledger"),now,receipts);
            assertThat(preview(b,ledger).batch().changes()).allMatch(c->c.state()==State.ALREADY_IMPORTED);
            var afterImport=new Inventory(hash("readonly-db"),now.plusSeconds(1),Map.of(branch,List.of(new Range(7,7))));
            var retry=planner.preview(b,"namespace","",catalog,afterImport,ledger,actor,now);
            assertThat(retry.batch().changes()).allMatch(c->c.state()==State.ALREADY_IMPORTED);
            w.getSheetAt(0).getRow(1).getCell(7).setCellValue("CAMBIO_PRIVADO");
            assertThat(preview(bytes(w),ledger).batch().changes()).allMatch(c->c.state()==State.BLOCKED);
        }
    }
    @Test void importesAusentesNoSonCeroNiSeRedondean()throws Exception {
        try(var w=workbook()) {
            var p=preview(bytes(w),empty).batch();
            assertThat(p.fields().stream().filter(f->f.target().equals("demandados.capital")).findFirst().orElseThrow().valueDigest()).isNotNull();
            assertThat(p.fields().stream().filter(f->f.target().equals("demandados.mora")).findFirst().orElseThrow().state()).isEqualTo(FieldState.ABSENT);
            w.getSheetAt(0).getRow(1).getCell(5).setCellValue("123,45");
            assertThat(preview(bytes(w),empty).batch().fields()).anyMatch(f->f.target().equals("demandados.capital")&&f.state()==FieldState.REVIEW&&f.valueDigest()!=null);
            w.getSheetAt(0).getRow(1).getCell(5).setCellValue(123.456);
            assertThat(preview(bytes(w),empty).batch().changes()).anyMatch(c->c.kind()==Kind.CASO&&c.state()==State.BLOCKED);
        }
    }
    @Test void fechaAmbiguaYFormulaArbitrariaNoSeAceptan()throws Exception {
        try(var w=workbook()) {
            w.getSheetAt(0).getRow(1).getCell(4).setCellValue("01/02/2025");
            assertThat(preview(bytes(w),empty).batch().fields()).anyMatch(f->f.cause().equals("DATE_INVALID_OR_AMBIGUOUS"));
            w.getSheetAt(0).getRow(1).getCell(5).setCellFormula("1+2");
            assertThat(preview(bytes(w),empty).batch().fields()).anyMatch(f->f.target().equals("demandados.capital")&&f.cause().equals("FORMULA_NOT_EVALUATED")&&f.valueDigest()==null);
        }
    }
    @Test void trasladoOpcionalConservaFechaValidaYNoUsaFechaDePresentacionComoSustituto()throws Exception {
        try(var w=workbook()) {
            var valid=preview(bytes(w),empty).batch().fields().stream().filter(f->f.target().equals("casos.fecha_traslado_juridico")).findFirst().orElseThrow();
            assertThat(valid.state()).isEqualTo(FieldState.VALID);
            w.getSheetAt(0).getRow(0).createCell(8).setCellValue("Fecha de Presentacion de la Demanda");
            w.getSheetAt(0).getRow(1).createCell(8).setCellValue("2026-11-10");
            w.getSheetAt(0).getRow(1).getCell(4).setBlank();
            var absent=preview(bytes(w),empty).batch().fields().stream().filter(f->f.target().equals("casos.fecha_traslado_juridico")).findFirst().orElseThrow();
            assertThat(absent.state()).isEqualTo(FieldState.ABSENT);assertThat(absent.valueDigest()).isNull();
            assertThat(absent.cause()).isEqualTo("ABSENT_NOT_ZERO");
        }
    }
    @Test void rechazaInventarioDuplicadoYMarcaAusenciaDeInventario()throws Exception {
        var r=new Receipt(hash("k"),hash("s"),hash("c"),hash("t"),0);
        assertThatThrownBy(()->new Ledger(hash("l"),now,List.of(r,r))).isInstanceOf(IllegalArgumentException.class);
        try(var w=workbook()) {
            assertThat(preview(bytes(w),null).batch().changes()).anyMatch(c->c.causes().contains("IDEMPOTENCY_INVENTORY_MISSING"));
        }
    }
    @Test void libroCorruptoBloqueaLoteYFichaHuerfanaQuedaEnRevision()throws Exception {
        assertThat(preview(new byte[]{1,2,3},empty).batch().changes()).allMatch(c->c.state()==State.BLOCKED);
        try(var w=workbook()) {
            w.getSheetAt(0).getRow(1).getCell(3).setBlank();
            assertThat(preview(bytes(w),empty).batch().changes()).anyMatch(c->c.kind()==Kind.FICHA&&c.state()==State.REVIEW);
        }
    }
    @Test void desactivadoPorDefectoYSolicitudDeEscrituraRechazada() {
        var runner=new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class,HistoricalBatchConfig.class);
        runner.run(c->assertThat(c).doesNotHaveBean(HistoricalBatchPlanner.class));
        runner.withPropertyValues("historical.migration.enabled=true","historical.migration.h2a.enabled=true")
                .run(c->assertThat(c).hasSingleBean(HistoricalBatchPlanner.class));
        runner.withPropertyValues("historical.migration.enabled=true","historical.migration.h2a.enabled=true","historical.migration.h2a.writes-enabled=true")
                .run(c->assertThat(c).hasFailed());
        assertThatThrownBy(()->HistoricalBatchSafety.requireDryRun(false,false)).isInstanceOf(IllegalStateException.class);
    }
    @Test void reversionExigeVersionHuellaPropiedadYGrafoCompleto() {
        var clean=new ReversalEvidence(hash("k"),0,0,hash("a"),hash("a"),true,false,true);
        assertThat(HistoricalBatchSafety.reversalBlockers(List.of(clean))).isEmpty();
        var changed=new ReversalEvidence(hash("k"),0,1,hash("a"),hash("b"),false,true,false);
        assertThat(HistoricalBatchSafety.reversalBlockers(List.of(changed))).containsExactly("EXTERNAL_DEPENDENTS","FOREIGN_BATCH_OWNER","INCOMPLETE_DEPENDENCY_GRAPH","MODIFIED_AFTER_IMPORT");
        assertThat(HistoricalBatchSafety.reversalBlockers(List.of())).contains("MISSING_BATCH_GRAPH");
        assertThat(HistoricalBatchSafety.reversalBlockers(List.of(clean,clean))).contains("DUPLICATE_ORIGIN");
    }
    @Test void preparaContinuidadMaxMasUnoYDetectaOcupacionSinDesbordar() {
        String source=hash("case"),other=hash("branch2");
        var loc=new HistoricalReport.Location(1,2);
        var a=new HistoricalPlanReport.NumberDecision(source,loc,1,branch,hash("7"),"VALID","PRESERVED","HISTORICAL_VALID",null,true);
        var b=new HistoricalPlanReport.NumberDecision(hash("new"),loc,1,branch,hash("missing"),"MISSING","PROPOSED","FIRST_FREE",1,true);
        var covered=new Inventory(hash("db"),now,Map.of(branch,List.of(new Range(3,5)),other,List.of()));
        var intent=HistoricalNumberingIntent.prepare(branch,List.of(a,b),Map.of(source,7),covered);
        assertThat(intent.assignments()).containsEntry(source,7).containsEntry(hash("new"),1);
        assertThat(intent.next()).isEqualTo(8);
        assertThat(intent.toString()).doesNotContain(source,"7");
        var occupied=new Inventory(hash("db"),now,Map.of(branch,List.of(new Range(7,7))));
        assertThatThrownBy(()->HistoricalNumberingIntent.prepare(branch,List.of(a),Map.of(source,7),occupied)).isInstanceOf(IllegalArgumentException.class);
        assertThat(HistoricalNumberingIntent.prepare(branch,List.of(a),Map.of(source,Integer.MAX_VALUE),inventory).next()).isEqualTo(2147483648L);
        assertThatThrownBy(()->HistoricalNumberingIntent.prepare(branch,List.of(a),Map.of(source,7),null)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void xlsmConVbaInerteConservaBytesYActuacionesNoRecibenAutorInventado()throws Exception {
        try(var w=workbook()) {
            w.setVBAProject(new java.io.ByteArrayInputStream(new byte[]{1,2,3,4}));
            byte[] b=bytes(w),copy=b.clone();var p=preview(b,empty);
            assertThat(p.h12().reconciliation().incidents()).anyMatch(i->i.cause().equals("MACROS_NOT_EXECUTED"));
            assertThat(p.batch().changes()).anyMatch(c->c.kind()==Kind.ACTUACION&&c.causes().contains("CASE_SCOPE_VERIFIED_AUTHOR_UNKNOWN"));
            assertThat(p.batch().actionPlan().actions()).allSatisfy(a->{assertThat(a.scope()).isEqualTo("CASE");assertThat(a.demandadoId()).isNull();assertThat(a.historicalAuthorRef()).isNull();});
            assertThat(b).isEqualTo(copy);
        }
    }
}
