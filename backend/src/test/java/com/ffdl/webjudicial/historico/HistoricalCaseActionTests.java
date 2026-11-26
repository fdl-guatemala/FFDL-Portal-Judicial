package com.ffdl.webjudicial.historico;

import java.io.ByteArrayOutputStream;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalActionReport.State;
import com.ffdl.webjudicial.historico.service.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static org.assertj.core.api.Assertions.*;

class HistoricalCaseActionTests {
    final String branch=hash("branch"),actor=hash("import-actor");
    final Instant now=Instant.parse("2026-11-18T12:00:00Z");
    final BranchCatalog catalog=new BranchCatalog(Map.of("Sucursal sintetica",branch));
    final Inventory inventory=new Inventory(hash("readonly"),now,Map.of(branch,List.of()));
    final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    final HistoricalBatchPlanner planner=new HistoricalBatchPlanner(reader,new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader)));
    XSSFWorkbook book() {
        var w=new XSSFWorkbook();var s=w.createSheet("Resumen");var h=s.createRow(0);
        String[] labels={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","Demandados"};
        for(int i=0;i<labels.length;i++)h.createCell(i).setCellValue(labels[i]);
        var r=s.createRow(1);r.createCell(0).setCellValue(7);r.createCell(1).setCellValue("Sucursal sintetica");r.createCell(2).setCellValue("EXP_PRIVADO");
        r.createCell(4).setCellValue("Persona A y Persona B");return w;
    }
    XSSFSheet ficha(XSSFWorkbook w,String name,String date,String desc) {
        var s=w.createSheet(name);var h=s.createRow(0);h.createCell(0).setCellValue("Sucursal");h.createCell(1).setCellValue("No.De expediente");
        var r=s.createRow(1);r.createCell(0).setCellValue("Sucursal sintetica");r.createCell(1).setCellValue("EXP_PRIVADO");
        var ah=s.createRow(4);ah.createCell(0).setCellValue("FECHA");ah.createCell(1).setCellValue("GESTIONES");
        var a=s.createRow(5);a.createCell(0).setCellValue(date);a.createCell(1).setCellValue(desc);return s;
    }
    byte[] bytes(XSSFWorkbook w)throws Exception{var out=new ByteArrayOutputStream();w.write(out);return out.toByteArray();}
    HistoricalBatchPlanner.Preview preview(byte[] bytes){return planner.preview(bytes,"fixture","",catalog,inventory,null,actor,now);}
    @Test void variasFichasVerificadasFormanUnHistorialSinMultiplicarPorDemandados()throws Exception {
        try(var w=book()) {
            ficha(w,"NOMBRE_PRIVADO_A","2025-12-14","  DESCRIPCION_PRIVADA\noriginal  ");
            ficha(w,"NOMBRE_PRIVADO_B","2025-12-13","Segunda gestion sintetica");
            byte[] b=bytes(w),copy=b.clone();var p=preview(b);var actions=p.batch().actionPlan();
            assertThat(actions.associated()).isEqualTo(2);assertThat(actions.histories()).hasSize(1);
            assertThat(actions.actions()).hasSize(2).allSatisfy(a->{
                assertThat(a.scope()).isEqualTo("CASE");assertThat(a.demandadoId()).isNull();assertThat(a.historicalAuthorRef()).isNull();
                assertThat(a.importResponsibleRef()).isEqualTo(actor);assertThat(a.caseSourceId()).isNotNull();
            });
            assertThat(actions.actions()).anyMatch(a->a.description().equals("  DESCRIPCION_PRIVADA\noriginal  ")&&a.date().equals(LocalDate.of(2025,12,14)));
            assertThat(actions.histories().values().iterator().next().getFirst().date()).isEqualTo(LocalDate.of(2025,12,13));
            assertThat(actions.csv(p.batch().sourceSnapshot())+p.batch()).doesNotContain("PRIVADA","PRIVADO","2025-12-14");
            assertThat(preview(b).batch()).isEqualTo(p.batch());assertThat(b).isEqualTo(copy);
        }
    }
    @Test void fichaSinSucursalSiguePendienteAunqueCoincidanExpedienteONombre()throws Exception {
        try(var w=book()) {
            var s=ficha(w,"EXP_PRIVADO","2025-12-13","Descripcion");s.getRow(1).getCell(0).setBlank();
            var result=preview(bytes(w)).batch().actionPlan();
            assertThat(result.associated()).isZero();assertThat(result.pending()).isEqualTo(1);assertThat(result.histories()).isEmpty();
        }
    }
    @Test void procesoNoSustituyeExpedienteYSucursalContradictoriaNoSeAsocia()throws Exception {
        try(var w=book()) {
            var s=ficha(w,"Ficha","2025-12-13","Descripcion");s.getRow(0).getCell(1).setCellValue("No.De proceso");
            assertThat(preview(bytes(w)).batch().actionPlan().associated()).isZero();
            s.getRow(0).getCell(1).setCellValue("No.De expediente");s.getRow(1).getCell(0).setCellValue("Otra sucursal");
            assertThat(preview(bytes(w)).batch().actionPlan().associated()).isZero();
        }
    }
    @Test void expedienteDuplicadoNoEligeGanador()throws Exception {
        try(var w=book()) {
            var r=w.getSheetAt(0).createRow(2);r.createCell(0).setCellValue(8);r.createCell(1).setCellValue("Sucursal sintetica");r.createCell(2).setCellValue("EXP_PRIVADO");
            ficha(w,"Ficha","2025-12-13","Descripcion");
            assertThat(preview(bytes(w)).batch().actionPlan().associated()).isZero();
        }
    }
    @Test void igualesTextosEnOrigenesDistintosConservanProcedenciaYAdviertenDuplicidad()throws Exception {
        try(var w=book()) {
            ficha(w,"Ficha1","2025-12-13","Descripcion repetida");ficha(w,"Ficha2","2025-12-13","Descripcion repetida");
            var result=preview(bytes(w)).batch().actionPlan();
            assertThat(result.actions()).hasSize(2).extracting(HistoricalActionReport.Action::sourceId).doesNotHaveDuplicates();
            assertThat(result.actions()).allMatch(a->a.reviewCauses().contains("POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW"));
            assertThat(result.histories()).hasSize(1);
        }
    }
    @Test void metadatosDelArchivoNoSeConviertenEnAutorHistoricoYFechaInvalidaSiguePendiente()throws Exception {
        try(var w=book()) {
            w.getProperties().getCoreProperties().setCreator("ABOGADO_PRIVADO");
            ficha(w,"Ficha","01/02/2025","Descripcion");
            var result=preview(bytes(w)).batch().actionPlan();
            assertThat(result.actions()).allMatch(a->a.historicalAuthorRef()==null&&a.importResponsibleRef().equals(actor)&&a.state()==State.PENDING);
        }
    }
}
