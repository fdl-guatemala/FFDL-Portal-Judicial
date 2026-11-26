package com.ffdl.webjudicial.historico;

import com.ffdl.webjudicial.historico.service.HistoricalWorkbookReader;
import com.ffdl.webjudicial.historico.config.HistoricalMigrationConfig;
import java.io.*;
import java.time.LocalDate;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.*;

class HistoricalMigrationTests {
    private final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    private XSSFWorkbook book() {
        var w=new XSSFWorkbook();var s=w.createSheet("Resumen");var h=s.createRow(0);
        String[] labels={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","fecha de actualizacion","No. De Proceso"};
        for(int c=0;c<labels.length;c++)h.createCell(c).setCellValue(labels[c]);
        var r=s.createRow(1);r.createCell(0).setCellValue(1);r.createCell(1).setCellValue("SINTETICA");
        r.createCell(2).setCellValue("EXP-1");r.createCell(3).setCellFormula("'Ficha A'!H3");r.createCell(4).setCellFormula("'Ficha A'!G3");
        var f=w.createSheet("Ficha A");var meta=f.createRow(1);meta.createCell(1).setCellValue("No. De Proceso");
        f.createRow(2).createCell(1).setCellValue("PRO-1");f.getRow(2).createCell(6).setCellValue("2025-12-13");
        f.getRow(2).createCell(7).setCellValue("Última gestión duplicada visualmente");
        var ah=f.createRow(4);ah.createCell(1).setCellValue("FECHA");ah.createCell(2).setCellValue("GESTIONES");
        var action=f.createRow(5);action.createCell(1).setCellValue(LocalDate.of(2025,12,13));
        var style=w.createCellStyle();style.setDataFormat(w.createDataFormat().getFormat("yyyy-mm-dd"));action.getCell(1).setCellStyle(style);
        action.createCell(2).setCellValue("Actuación sintética");return w;
    }
    private byte[] bytes(XSSFWorkbook w)throws IOException {var out=new ByteArrayOutputStream();w.write(out);return out.toByteArray();}
    @Test void vinculaPorReferenciaSeparaExpedienteProcesoYNoDuplicaUltimaGestion()throws Exception {
        try(var w=book()) {
            var report=reader.read(bytes(w),"fixture");
            assertThat(report.cases()).hasSize(1);assertThat(report.linkedSheets()).isEqualTo(1);
            assertThat(report.actions()).singleElement().satisfies(a->{assertThat(a.date()).isEqualTo(LocalDate.of(2025,12,13));assertThat(a.location().row()).isEqualTo(6);});
            assertThat(report.cases().getFirst().expediente()).isEqualTo("EXP-1");assertThat(report.cases().getFirst().proceso()).isEqualTo("PRO-1");
            assertThat(report.errors()).isZero();
        }
    }
    @Test void huerfanaNoSeAsociaPorNombre()throws Exception {
        try(var w=book()) {
            w.getSheetAt(0).getRow(1).getCell(3).setBlank();
            w.getSheetAt(0).getRow(1).getCell(3).setCellValue("Ficha A");w.getSheetAt(0).getRow(1).getCell(4).setBlank();
            var report=reader.read(bytes(w),"fixture");assertThat(report.linkedSheets()).isZero();assertThat(report.actions()).isEmpty();
            assertThat(report.issues()).extracting("code").contains("ORPHAN_OR_UNRESOLVED_SHEET","ACTION_ASSOCIATION_UNRESOLVED");
        }
    }
    @Test void fechaAmbiguaOIncompletaNoProduceActuacion()throws Exception {
        for(String date:new String[]{"3/4/2025","diciembre",""})try(var w=book()) {
            w.getSheetAt(1).getRow(5).getCell(1).setCellValue(date);
            var report=reader.read(bytes(w),"fixture");assertThat(report.actions()).isEmpty();
            assertThat(report.issues()).extracting("code").contains(date.isEmpty()?"DATE_MISSING":date.startsWith("3/")?"DATE_AMBIGUOUS":"DATE_INVALID");
        }
    }
    @Test void formulasNoSeEvaluanNiUsanCacheYNoSeSiguenEnlacesExternos()throws Exception {
        try(var w=book()) {
            w.getSheetAt(1).getRow(5).getCell(2).setCellFormula("1+1");
            assertThat(reader.read(bytes(w),"fixture").issues()).extracting("code").contains("ACTION_FORMULA_NOT_EVALUATED");
            w.getSheetAt(0).getRow(1).getCell(3).setCellFormula("SUM(1,2)");
            var report=reader.read(bytes(w),"fixture");assertThat(report.linkedSheets()).isZero();
            assertThat(report.issues()).extracting("code").contains("REFERENCE_UNSUPPORTED");
        }
    }
    @Test void duplicadosYMultiplesPropietariosNoEligenGanador()throws Exception {
        try(var w=book()) {
            var s=w.getSheetAt(0);var r=s.createRow(2);
            r.createCell(0).setCellValue(1);r.createCell(1).setCellValue("SINTETICA");r.createCell(2).setCellValue("EXP-1");
            r.createCell(3).setCellFormula("'Ficha A'!H3");
            var report=reader.read(bytes(w),"fixture");assertThat(report.linkedSheets()).isZero();assertThat(report.actions()).isEmpty();
            assertThat(report.issues()).extracting("code").contains("DUPLICATE_CASE");
            r.getCell(0).setCellValue(2);r.getCell(2).setCellValue("EXP-2");
            assertThat(reader.read(bytes(w),"fixture").issues()).extracting("code").contains("MULTIPLE_CASES_FOR_SHEET");
        }
    }
    @Test void identificadoresContradictoriosBloqueanAsociacion()throws Exception {
        try(var w=book()) {
            w.getSheetAt(0).getRow(1).createCell(5).setCellValue("OTRO-PROCESO");
            var report=reader.read(bytes(w),"fixture");assertThat(report.linkedSheets()).isZero();
            assertThat(report.issues()).extracting("code").contains("IDENTIFIER_CONFLICT");
        }
    }
    @Test void xlsmConProyectoVbaSeLeeSinEjecutarloYSinAlterarBytes()throws Exception {
        try(var w=book()) {
            w.setWorkbookType(XSSFWorkbookType.XLSM);
            w.setVBAProject(new ByteArrayInputStream(new byte[]{1,2,3,4})); // Carga inerte sintética, no macro funcional.
            byte[] input=bytes(w),before=input.clone();var report=reader.read(input,"fixture");
            assertThat(input).isEqualTo(before);assertThat(report.actions()).hasSize(1);
            assertThat(report.issues()).extracting("code").contains("MACROS_NOT_EXECUTED");
        }
    }
    @Test void origenEstableSnapshotYHuellaSeparados()throws Exception {
        try(var w=book()) {
            var before=reader.read(bytes(w),"fixture");w.getSheetAt(1).getRow(5).getCell(2).setCellValue("Cambio sintético");
            var after=reader.read(bytes(w),"fixture");
            assertThat(before.actions().getFirst().sourceId()).isEqualTo(after.actions().getFirst().sourceId());
            assertThat(before.snapshot()).isNotEqualTo(after.snapshot());
            assertThat(before.actions().getFirst().fingerprint()).isNotEqualTo(after.actions().getFirst().fingerprint());
            assertThat(reader.read(bytes(w),"otro-origen").actions().getFirst().sourceId()).isNotEqualTo(after.actions().getFirst().sourceId());
        }
    }
    @Test void desactivadoPorDefectoYSinModoEscritura() {
        new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class).run(c->assertThat(c).doesNotHaveBean(HistoricalWorkbookReader.class));
        new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class)
                .withPropertyValues("historical.migration.enabled=true","historical.migration.dry-run=false").run(c->assertThat(c).hasFailed());
        new ApplicationContextRunner().withUserConfiguration(HistoricalMigrationConfig.class)
                .withPropertyValues("historical.migration.enabled=true").run(c->{assertThat(c).hasSingleBean(HistoricalWorkbookReader.class);assertThat(c).doesNotHaveBean(javax.sql.DataSource.class);});
        assertThat(reader.read(new byte[]{1,2,3},"fixture").errors()).isEqualTo(1);
    }
    @Test void referenciasVaciasYActuacionesSinDescripcionSeReportanPorCoordenada()throws Exception {
        try(var w=book()) {
            w.getSheetAt(1).getRow(4).getCell(2).setCellValue("ACCIONES REALIZADAS");
            assertThat(reader.read(bytes(w),"fixture").actions()).hasSize(1);
            w.getSheetAt(1).getRow(5).getCell(2).setBlank();
            var report=reader.read(bytes(w),"fixture");
            assertThat(report.actions()).isEmpty();
            assertThat(report.issues()).filteredOn(i->i.code().equals("DESCRIPTION_MISSING_OR_INVALID")).singleElement()
                    .satisfies(i->{assertThat(i.location().sheet()).isEqualTo(2);assertThat(i.location().row()).isEqualTo(6);});
            w.getSheetAt(0).getRow(1).getCell(3).setCellFormula("'Ficha A'!H4");
            report=reader.read(bytes(w),"fixture");assertThat(report.linkedSheets()).isZero();
            assertThat(report.issues()).extracting("code").contains("REFERENCE_TARGET_EMPTY");
        }
    }
}
