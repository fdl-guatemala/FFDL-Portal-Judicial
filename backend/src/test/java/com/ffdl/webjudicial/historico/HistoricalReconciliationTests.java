package com.ffdl.webjudicial.historico;

import com.ffdl.webjudicial.historico.service.*;
import com.ffdl.webjudicial.historico.dto.ReconciliationReport.*;
import java.io.*;
import java.time.LocalDate;
import java.util.*;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class HistoricalReconciliationTests {
    private final HistoricalReconciliation reconciliation=new HistoricalReconciliation(new HistoricalWorkbookReader());
    private XSSFWorkbook book(boolean referenced) {
        var w=new XSSFWorkbook();var s=w.createSheet("RESUMEN_PRIVADO");var h=s.createRow(0);
        String[] labels={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","No. De Proceso"};
        for(int c=0;c<labels.length;c++)h.createCell(c).setCellValue(labels[c]);
        var r=s.createRow(1);r.createCell(0).setCellValue(1);r.createCell(1).setCellValue("SUCURSAL_PRIVADA");r.createCell(2).setCellValue("EXP_PRIVADO");
        r.createCell(3);if(referenced)r.getCell(3).setCellFormula("'NOMBRE_PRIVADO'!H3");
        var f=w.createSheet("NOMBRE_PRIVADO");var meta=f.createRow(1);meta.createCell(1).setCellValue("No. De Proceso");
        f.createRow(2).createCell(1).setCellValue("PROCESO_PRIVADO");f.getRow(2).createCell(7).setCellValue("ULTIMA_PRIVADA");
        var ah=f.createRow(4);ah.createCell(1).setCellValue("FECHA");ah.createCell(2).setCellValue("GESTIONES");
        var a=f.createRow(5);a.createCell(1).setCellValue(LocalDate.of(2025,12,13));
        var style=w.createCellStyle();style.setDataFormat(w.createDataFormat().getFormat("yyyy-mm-dd"));a.getCell(1).setCellStyle(style);
        a.createCell(2).setCellValue("DESCRIPCION_PRIVADA");return w;
    }
    private byte[] bytes(XSSFWorkbook w)throws Exception {var out=new ByteArrayOutputStream();w.write(out);return out.toByteArray();}
    @Test void conservaH1YNoExponeDatosPersonalesEnReporte()throws Exception {
        try(var w=book(true)) {
            var result=reconciliation.reconcile(bytes(w),"fixture",List.of());
            assertThat(result.validActions()).isEqualTo(1);assertThat(result.datedRows()).isEqualTo(1);
            assertThat(result.sheets().getFirst().link()).isEqualTo(Link.H1_REFERENCE);
            assertThat(result.csv()).doesNotContain("PRIVAD","PROCESO","EXP_");
            assertThat(result.toString()).doesNotContain("PRIVAD");
            assertThat(result.incidents()).allSatisfy(i->{assertThat(i.sourceId()).matches("[0-9a-f]{64}|FILE");assertThat(i.location().sheet()).isPositive();});
        }
    }
    @Test void particionExactaEntreValidasPendientesYDescartadas()throws Exception {
        try(var w=book(false)) {
            var f=w.getSheetAt(1);f.createRow(6).createCell(1).setCellValue("2025-12-13");
            var r=f.createRow(7);r.createCell(1).setCellValue("3/4/2025");r.createCell(2).setCellValue("SINTETICA");
            var result=reconciliation.reconcile(bytes(w),"fixture",List.of());
            assertThat(result.datedRows()).isEqualTo(2);assertThat(result.nativeDatedRows()).isEqualTo(1);
            assertThat(result.actions()).hasSize(3);assertThat(result.pendingActions()).isEqualTo(2);assertThat(result.discardedActions()).isEqualTo(1);
            assertThat(result.validActions()).isZero();
            assertThat(result.actions().stream().filter(ActionResult::hasValidDate).count()).isEqualTo(result.datedRows());
        }
    }
    @Test void identificadorMismoTipoYSucursalPermiteCorrespondenciaUnica()throws Exception {
        try(var w=book(false)) {
            var f=w.getSheetAt(1);f.getRow(1).createCell(3).setCellValue("Sucursal");f.getRow(2).createCell(3).setCellValue("SUCURSAL_PRIVADA");
            f.getRow(1).createCell(4).setCellValue("No.De expediente");f.getRow(2).createCell(4).setCellValue("EXP_PRIVADO");
            var result=reconciliation.reconcile(bytes(w),"fixture",List.of());
            assertThat(result.sheets().getFirst().link()).isEqualTo(Link.VERIFIED_IDENTIFIERS);assertThat(result.validActions()).isEqualTo(1);
            f.getRow(2).getCell(3).setCellValue("OTRA_SUCURSAL");
            assertThat(reconciliation.reconcile(bytes(w),"fixture",List.of()).validActions()).isZero();
        }
    }
    @Test void noEquiparaProcesoConExpedienteNiNombreYExigeAmbito()throws Exception {
        try(var w=book(false)) {
            w.getSheetAt(1).getRow(2).getCell(1).setCellValue("EXP_PRIVADO");
            var result=reconciliation.reconcile(bytes(w),"fixture",List.of());
            assertThat(result.sheets().getFirst().link()).isEqualTo(Link.PENDING);
            assertThat(result.sheets().getFirst().candidates()).isEmpty();
        }
    }
    @Test void planManualEsLocalYNoPromueveAccionesNiModificaOriginal()throws Exception {
        try(var w=book(false)) {
            byte[] input=bytes(w),original=input.clone();var baseline=reconciliation.reconcile(input,"fixture",List.of());
            var mapping=new ManualMapping(baseline.snapshot(),baseline.sheets().getFirst().sourceId(),baseline.cases().getFirst().sourceId());
            var result=reconciliation.reconcile(input,"fixture",List.of(mapping));
            assertThat(result.manualPlans().getFirst().structurallyValid()).isTrue();
            assertThat(result.validActions()).isZero();assertThat(result.pendingActions()).isEqualTo(1);
            assertThat(input).isEqualTo(original);
            assertThat(HistoricalReconciliation.parseManualCsv(baseline.manualTemplateCsv().replace(",\n",","+mapping.caseSourceId()+"\n"))).containsExactly(mapping);
            assertThatThrownBy(()->HistoricalReconciliation.parseManualCsv(baseline.manualTemplateCsv())).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void rechazaPlanesObsoletosDuplicadosYOrigenDesconocido()throws Exception {
        try(var w=book(false)) {
            byte[] input=bytes(w);var b=reconciliation.reconcile(input,"fixture",List.of());
            var mapping=new ManualMapping(b.snapshot(),b.sheets().getFirst().sourceId(),b.cases().getFirst().sourceId());
            assertThat(reconciliation.reconcile(input,"fixture",List.of(mapping,mapping)).manualPlans()).allSatisfy(p->assertThat(p.reason()).isEqualTo("DUPLICATE_MANUAL_ASSIGNMENT"));
            var stale=new ManualMapping("0".repeat(64),mapping.sheetSourceId(),mapping.caseSourceId());
            assertThat(reconciliation.reconcile(input,"fixture",List.of(stale)).manualPlans().getFirst().reason()).isEqualTo("STALE_SNAPSHOT");
            var unknown=new ManualMapping(b.snapshot(),"0".repeat(64),mapping.caseSourceId());
            assertThat(reconciliation.reconcile(input,"fixture",List.of(unknown)).manualPlans().getFirst().reason()).isEqualTo("UNKNOWN_ORIGIN");
            assertThatThrownBy(()->new ManualMapping("NOMBRE_PERSONAL",""," ")).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("NOMBRE_PERSONAL");
        }
    }
    @Test void formulasYCorrupcionNoGeneranExitoParcial()throws Exception {
        try(var w=book(true)) {
            w.getSheetAt(1).getRow(5).getCell(2).setCellFormula("1+1");
            var result=reconciliation.reconcile(bytes(w),"fixture",List.of());
            assertThat(result.validActions()).isZero();assertThat(result.actions().getFirst().reason()).isEqualTo("FORMULA_REQUIRES_REVIEW");
        }
        var result=reconciliation.reconcile(new byte[]{1,2},"fixture",List.of());
        assertThat(result.actions()).isEmpty();assertThat(result.incidents().getFirst().impact()).isEqualTo(Impact.BLOCKER);
    }
    @Test void nuncaResuelveCandidatosAmbiguos()throws Exception {
        try(var w=book(false)) {
            var f=w.getSheetAt(1);f.getRow(1).createCell(3).setCellValue("Sucursal");f.getRow(2).createCell(3).setCellValue("SUCURSAL_PRIVADA");
            f.getRow(1).createCell(4).setCellValue("No.De expediente");f.getRow(2).createCell(4).setCellValue("EXP_PRIVADO");
            var row=w.getSheetAt(0).createRow(2);row.createCell(0).setCellValue(2);row.createCell(1).setCellValue("SUCURSAL_PRIVADA");row.createCell(2).setCellValue("EXP_PRIVADO");
            var result=reconciliation.reconcile(bytes(w),"fixture",List.of());
            assertThat(result.sheets().getFirst().candidates()).hasSize(2);assertThat(result.validActions()).isZero();
        }
    }
    @Test void planesNoReasignanVinculosNiIgnoranConflictosIdentificables()throws Exception {
        try(var w=book(true)) {
            var b=reconciliation.reconcile(bytes(w),"fixture",List.of());
            var m=new ManualMapping(b.snapshot(),b.sheets().getFirst().sourceId(),b.cases().getFirst().sourceId());
            assertThat(reconciliation.reconcile(bytes(w),"fixture",List.of(m)).manualPlans().getFirst().reason()).isEqualTo("ALREADY_ASSIGNED");
        }
        try(var w=book(false)) {
            w.getSheetAt(0).getRow(1).createCell(4).setCellValue("OTRO_PROCESO");
            byte[] data=bytes(w);var b=reconciliation.reconcile(data,"fixture",List.of());
            var m=new ManualMapping(b.snapshot(),b.sheets().getFirst().sourceId(),b.cases().getFirst().sourceId());
            assertThat(reconciliation.reconcile(data,"fixture",List.of(m)).manualPlans().getFirst().reason()).isEqualTo("IDENTIFIER_CONFLICT");
        }
    }
}
