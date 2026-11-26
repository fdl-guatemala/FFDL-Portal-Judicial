package com.ffdl.webjudicial.historico;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.ffdl.webjudicial.historico.config.HistoricalMigrationConfig;
import com.ffdl.webjudicial.historico.service.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static org.assertj.core.api.Assertions.*;

class HistoricalMigrationPlannerTests {
    @TempDir Path temp;
    final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    final HistoricalMigrationPlanner planner=new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader));
    final BranchCatalog catalog=new BranchCatalog(Map.of("SUCURSAL_SINTETICA",hash("branchA")));
    XSSFWorkbook book() {
        var w=new XSSFWorkbook();var s=w.createSheet("Resumen");var header=s.createRow(0);
        String[] labels={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","No. De Proceso"};
        for(int c=0;c<labels.length;c++)header.createCell(c).setCellValue(labels[c]);
        var row=s.createRow(1);row.createCell(0).setCellValue(7);row.createCell(1).setCellValue("SUCURSAL_SINTETICA");
        row.createCell(2).setCellValue("EXP_PRIVADO");row.createCell(4).setCellValue("PRO_PRIVADO");
        var f=w.createSheet("PERSONA_PRIVADA");var h=f.createRow(1);
        h.createCell(0).setCellValue("Sucursal");h.createCell(1).setCellValue("No. De Proceso");h.createCell(2).setCellValue("No.De expediente");h.createCell(3).setCellValue("Correlativo fisico");
        var values=f.createRow(2);values.createCell(0).setCellValue("SUCURSAL_SINTETICA");values.createCell(1).setCellValue("PRO_PRIVADO");values.createCell(2).setCellValue("EXP_PRIVADO");values.createCell(3).setCellValue(7);
        var ah=f.createRow(4);ah.createCell(1).setCellValue("FECHA");ah.createCell(2).setCellValue("GESTIONES");
        var ar=f.createRow(5);ar.createCell(1).setCellValue("2025-12-13");ar.createCell(2).setCellValue("DESCRIPCION_PRIVADA");return w;
    }
    byte[] bytes(XSSFWorkbook w)throws Exception{var out=new ByteArrayOutputStream();w.write(out);return out.toByteArray();}
    HistoricalPlanReport plan(byte[] bytes,String csv){return planner.plan(bytes,"fixture",csv,catalog,null);}
    String csv(HistoricalPlanReport p,String type,String value) {
        var s=p.reconciliation().sheets().getFirst();var c=p.reconciliation().cases().getFirst();
        return "snapshot,catalog_snapshot,sheet_source_id,case_source_id,branch_ref,identity_type,identity_digest\n"+
                p.snapshot()+","+catalog.fingerprint()+","+s.sourceId()+","+c.sourceId()+","+hash("branchA")+","+type+","+identityDigest("fixture",type,value)+"\n";
    }
    void makePending(XSSFWorkbook w) {w.getSheetAt(1).getRow(2).getCell(0).setBlank();}
    @Test void aplicaArchivoAuxiliarSoloEnVistaDryRunYConservaH11()throws Exception {
        try(var w=book()) {
            makePending(w);byte[] data=bytes(w),before=data.clone();var base=plan(data,"");
            assertThat(base.reconciliation().validActions()).isZero();
            String mapping=csv(base,"EXPEDIENTE","EXP_PRIVADO");Path file=temp.resolve("correspondencias.csv");Files.writeString(file,mapping);
            var result=planner.planFile(data,"fixture",file,catalog,null);
            assertThat(result.corrections().getFirst().accepted()).isTrue();assertThat(result.reconciliation().validActions()).isEqualTo(1);
            assertThat(new HistoricalReconciliation(reader).reconcile(data,"fixture",List.of()).validActions()).isZero();
            assertThat(data).isEqualTo(before);assertThat(Files.readString(file)).isEqualTo(mapping);
            assertThat(result.csv()).doesNotContain("PRIVAD","SUCURSAL_SINTETICA","2025-12-13");
            assertThat(result.toString()).doesNotContain("PRIVAD");
        }
    }
    @Test void rechazaCambiosDeOrigenCatalogoDuplicadosIdentidadYSucursal()throws Exception {
        try(var w=book()) {
            makePending(w);byte[] data=bytes(w);var b=plan(data,"");String good=csv(b,"EXPEDIENTE","EXP_PRIVADO");
            assertThat(plan(data,good.replace(b.snapshot(),"0".repeat(64))).corrections().getFirst().cause()).isEqualTo("STALE_SNAPSHOT");
            assertThat(plan(data,good.replace(catalog.fingerprint(),"0".repeat(64))).corrections().getFirst().cause()).isEqualTo("STALE_BRANCH_CATALOG");
            String row=good.split("\n")[1]+"\n";
            assertThat(plan(data,good+row).corrections()).allSatisfy(c->assertThat(c.cause()).isEqualTo("DUPLICATE_CORRECTION"));
            assertThat(plan(data,good.replace(hash("branchA"),hash("otra"))).corrections().getFirst().accepted()).isFalse();
            assertThat(plan(data,csv(b,"PROCESO","DATO_INCORRECTO")).corrections().getFirst().cause()).isEqualTo("IDENTITY_DIGEST_MISMATCH");
            assertThat(planner.plan(data,"otroNamespace",good,catalog,null).corrections().getFirst().cause()).isEqualTo("UNKNOWN_ORIGIN");
        }
    }
    @Test void noUsaPropuestasParaAsociarNiParaValidarCorrecciones()throws Exception {
        try(var w=book()) {
            makePending(w);w.getSheetAt(0).getRow(1).getCell(0).setBlank();w.getSheetAt(1).getRow(2).getCell(3).setCellValue(1);
            byte[] data=bytes(w);var p=plan(data,"");assertThat(p.numbers().getFirst().proposed()).isEqualTo(1);
            assertThat(p.reconciliation().validActions()).isZero();
            assertThat(plan(data,csv(p,"CORRELATIVO","1")).corrections().getFirst().cause()).isEqualTo("GENERATED_OR_INVALID_IDENTITY_FORBIDDEN");
        }
    }
    @Test void rechazaReasignacionContradiccionesYDuplicadosHistoricos()throws Exception {
        try(var w=book()) {
            w.getSheetAt(0).getRow(1).createCell(3).setCellFormula("'PERSONA_PRIVADA'!C3");
            byte[] data=bytes(w);var p=plan(data,"");
            assertThat(plan(data,csv(p,"EXPEDIENTE","EXP_PRIVADO")).corrections().getFirst().cause()).isEqualTo("ALREADY_ASSIGNED");
        }
        try(var w=book()) {
            makePending(w);w.getSheetAt(1).getRow(2).getCell(1).setCellValue("OTRO_PROCESO");
            byte[] data=bytes(w);var p=plan(data,"");
            assertThat(plan(data,csv(p,"EXPEDIENTE","EXP_PRIVADO")).corrections().getFirst().cause()).isEqualTo("IDENTIFIER_CONFLICT");
        }
        try(var w=book()) {
            makePending(w);var r=w.getSheetAt(0).createRow(2);r.createCell(0).setCellValue(7);r.createCell(1).setCellValue("SUCURSAL_SINTETICA");r.createCell(2).setCellValue("EXP_OTRO");
            byte[] data=bytes(w);var p=plan(data,"");
            assertThat(plan(data,csv(p,"EXPEDIENTE","EXP_PRIVADO")).corrections().getFirst().cause()).isEqualTo("CORRELATIVE_CONFLICT");
        }
    }
    @Test void clasificaNumerosInvalidosComoPropuestasYNoPierdeValoresValidos()throws Exception {
        for(String value:List.of("","0","-1","1.5","2147483648","abc"))try(var w=book()) {
            w.getSheetAt(0).getRow(1).getCell(0).setCellValue(value);var p=plan(bytes(w),"");
            assertThat(p.numbers().getFirst().state()).isEqualTo("PROPOSED");assertThat(p.numbers().getFirst().proposed()).isEqualTo(1);
        }
        try(var w=book()) {
            var cell=w.getSheetAt(0).getRow(1).getCell(0);cell.setCellValue(45000);
            var style=w.createCellStyle();style.setDataFormat(w.createDataFormat().getFormat("m/d/yy"));cell.setCellStyle(style);
            assertThat(plan(bytes(w),"").numbers().getFirst().state()).isEqualTo("PROPOSED");
        }
    }
    @Test void incertidumbreDeSucursalInventarioYAgotamientoSeReportanSinDb()throws Exception {
        try(var w=book()) {
            w.getSheetAt(0).getRow(1).getCell(0).setBlank();byte[] data=bytes(w);
            var unresolved=planner.plan(data,"fixture","",new BranchCatalog(Map.of()),null);
            assertThat(unresolved.numbers().getFirst().state()).isEqualTo("REVIEW");assertThat(unresolved.numbers().getFirst().proposed()).isNull();
            Inventory empty=new Inventory(hash("ref"),Instant.EPOCH,Map.of(hash("branchA"),List.of()));
            var covered=planner.plan(data,"fixture","",catalog,empty);assertThat(covered.numbers().getFirst().inventoryCovered()).isTrue();
            assertThat(plan(data,"").numbers().getFirst().inventoryCovered()).isFalse();
            Inventory full=new Inventory(hash("ref"),Instant.EPOCH,Map.of(hash("branchA"),List.of(new Range(1,Integer.MAX_VALUE))));
            assertThat(planner.plan(data,"fixture","",catalog,full).numbers().getFirst().cause()).isEqualTo("NUMBER_RANGE_EXHAUSTED");
            assertThat(covered.planId()).isNotEqualTo(planner.plan(data,"fixture","",catalog,full).planId());
        }
    }
    @Test void formulaDirectaSoloSeRecuperaConSemanticaIdentidadYAmbitoIndependientes()throws Exception {
        try(var w=book()) {
            var formula=w.getSheetAt(0).getRow(1).getCell(2);formula.setCellFormula("'PERSONA_PRIVADA'!C3");formula.getCTCell().unsetV();
            byte[] input=bytes(w),before=input.clone();var p=plan(input,"");
            assertThat(p.formulas().getFirst().state()).isEqualTo("RECOVERED_DRY_RUN");
            assertThat(p.formulas().getFirst().candidateDigest()).isEqualTo(identityDigest("fixture","EXPEDIENTE","EXP_PRIVADO"));
            var corrected=plan(input,csv(p,"EXPEDIENTE","EXP_PRIVADO"));
            assertThat(corrected.corrections().getFirst().accepted()).isTrue();
            assertThat(corrected.reconciliation().validActions()).isEqualTo(1);
            assertThat(p.csv()).doesNotContain("EXP_PRIVADO","PERSONA_PRIVADA");assertThat(input).isEqualTo(before);
            formula.getCTCell().setV("999");
            assertThat(plan(bytes(w),"").formulas().getFirst().cause()).isEqualTo("FORMULA_CACHE_CONFLICT");
        }
    }
    @Test void formulasNoConcluyentesNuncaEjecutanFuncionesCadenasOCiclos()throws Exception {
        for(String expression:List.of("SUM(1,2)","1+1","'[externo.xlsx]Hoja'!A1","'PERSONA_PRIVADA'!B3","Resumen!C2","'PERSONA_PRIVADA'!C9"))try(var w=book()) {
            var c=w.getSheetAt(0).getRow(1).getCell(2);
            // Algunas expresiones externas no pueden construirse por la API de POI sin registrar un enlace.
            if(expression.contains("externo")) {c.setCellFormula("1+1");c.getCTCell().getF().setStringValue(expression);}
            else c.setCellFormula(expression);
            if(c.getCTCell().isSetV())c.getCTCell().unsetV();
            assertThat(plan(bytes(w),"").formulas().getFirst().state()).isEqualTo("REVIEW");
        }
        try(var w=book()) {
            w.getSheetAt(1).getRow(2).getCell(2).setCellFormula("Resumen!C2");
            var source=w.getSheetAt(0).getRow(1).getCell(2);source.setCellFormula("'PERSONA_PRIVADA'!C3");source.getCTCell().unsetV();
            assertThat(plan(bytes(w),"").formulas().getFirst().state()).isEqualTo("REVIEW");
        }
    }
    @Test void formulaRechazaIdentidadContradictoriaOSinSucursalYCerosSeConservan()throws Exception {
        try(var w=book()) {
            var source=w.getSheetAt(0).getRow(1).getCell(2);source.setCellFormula("'PERSONA_PRIVADA'!C3");source.getCTCell().unsetV();
            w.getSheetAt(1).getRow(2).getCell(2).setCellValue("000123");
            assertThat(plan(bytes(w),"").formulas().getFirst().candidateDigest()).isEqualTo(identityDigest("fixture","EXPEDIENTE","000123"));
            w.getSheetAt(1).getRow(2).getCell(0).setBlank();
            assertThat(plan(bytes(w),"").formulas().getFirst().state()).isEqualTo("REVIEW");
            w.getSheetAt(1).getRow(2).getCell(0).setCellValue("SUCURSAL_SINTETICA");w.getSheetAt(1).getRow(2).getCell(1).setCellValue("OTRO");
            assertThat(plan(bytes(w),"").formulas().getFirst().state()).isEqualTo("REVIEW");
        }
    }
    @Test void determinismoTrazabilidadCambiosDeSnapshotYModoSoloLectura()throws Exception {
        try(var w=book()) {
            byte[] data=bytes(w);var p=plan(data,"");assertThat(plan(data,"")).isEqualTo(p);
            assertThat(plan(data,"").planId()).isEqualTo(p.planId());
            w.getSheetAt(1).getRow(5).getCell(2).setCellValue("Cambio");assertThat(plan(bytes(w),"").planId()).isNotEqualTo(p.planId());
        }
        new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class).run(c->assertThat(c).doesNotHaveBean(HistoricalMigrationPlanner.class));
        new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class).withPropertyValues("historical.migration.enabled=true","historical.migration.dry-run=false").run(c->assertThat(c).hasFailed());
        new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class).withPropertyValues("historical.migration.enabled=true").run(c->{assertThat(c).hasSingleBean(HistoricalMigrationPlanner.class);assertThat(c).doesNotHaveBean(javax.sql.DataSource.class);});
    }
    @Test void archivosAuxiliaresNoPermitenOrigenDesconocidoNiFilasIncompletas()throws Exception {
        try(var w=book()) {
            makePending(w);byte[] data=bytes(w);var p=plan(data,"");
            assertThatThrownBy(()->HistoricalMigrationPlanner.parseCorrections(p.correctionTemplateCsv())).isInstanceOf(IllegalArgumentException.class);
            String good=csv(p,"EXPEDIENTE","EXP_PRIVADO");
            assertThat(plan(data,good.replace(p.reconciliation().sheets().getFirst().sourceId(),hash("desconocido"))).corrections().getFirst().cause()).isEqualTo("UNKNOWN_ORIGIN");
            assertThatThrownBy(()->HistoricalMigrationPlanner.parseCorrections("cabecera incorrecta\nPERSONA_REAL")).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("PERSONA_REAL");
            var unknownInventory=new Inventory(hash("ref"),Instant.EPOCH,Map.of(hash("sucursal no verificada"),List.of()));
            assertThatThrownBy(()->planner.plan(data,"fixture","",catalog,unknownInventory)).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void formulaConDatoNoSeguroNoSeUsaEnCorreccionManual()throws Exception {
        for(int mode=0;mode<4;mode++)try(var w=book()) {
            var source=w.getSheetAt(0).getRow(1).getCell(2);source.setCellFormula("'PERSONA_PRIVADA'!C3");source.getCTCell().unsetV();
            var target=w.getSheetAt(1).getRow(2).getCell(2);
            switch(mode) {
                case 0->target.setCellValue(1234567890123456d);
                case 1->target.setCellValue(1.5);
                case 2->target.setCellErrorValue(org.apache.poi.ss.usermodel.FormulaError.VALUE.getCode());
                default->target.setBlank();
            }
            byte[] data=bytes(w);var p=plan(data,"");
            assertThat(p.formulas().getFirst().state()).isEqualTo("REVIEW");
            assertThat(plan(data,csv(p,"PROCESO","PRO_PRIVADO")).corrections().getFirst().accepted()).isFalse();
        }
    }
}
