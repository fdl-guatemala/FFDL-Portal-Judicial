package com.ffdl.webjudicial.historico;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ffdl.webjudicial.historico.service.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CaseApproval;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.Status;
import static org.assertj.core.api.Assertions.*;

class HistoricalApprovedRulesTests {
    final HistoricalApprovedRules rules=new HistoricalApprovedRules();
    @Test void xYFechaSeConservanSinCrearEstado()throws Exception{try(var w=new XSSFWorkbook()){var r=w.createSheet().createRow(0);var m=r.createCell(0);m.setCellValue(" X ");var d=r.createCell(1);d.setCellValue("2020-11-19");var p=rules.presentation(m,0,false,d,true,false);assertThat(p.mark().value()).isTrue();assertThat(p.mark().original()).isEqualTo(" X ");assertThat(p.date()).isEqualTo(LocalDate.of(2020,11,19));assertThat(p.dateState()).isEqualTo("VALID_ORIGINAL_DATE");}}
    @Test void encabezadoDuplicadoYColumnaAusenteNoSeInterpretan()throws Exception{try(var w=new XSSFWorkbook()){var c=w.createSheet().createRow(0).createCell(0);c.setCellValue("X");var duplicate=rules.mark(c,0,true);assertThat(duplicate.value()).isNull();assertThat(duplicate.cause()).isEqualTo("DUPLICATE_HEADER");var absent=rules.mark(null,null,false);assertThat(absent.value()).isNull();assertThat(absent.cause()).isEqualTo("COLUMN_ABSENT");}}
    @Test void elVacioEnUnaColumnaPresenteEsFalsoYRetieneSuTipo()throws Exception {
        try (var w=new XSSFWorkbook()) {
            var c=w.createSheet().createRow(0).createCell(3);
            var physical=rules.mark(c,3,false);
            var implicit=rules.mark(null,3,false);
            assertThat(physical.value()).isFalse();
            assertThat(implicit.value()).isFalse();
            assertThat(physical.column()).isEqualTo(4);
            assertThat(physical.originalType()).isEqualTo("BLANK");
            assertThat(implicit.originalType()).isEqualTo("CELL_ABSENT");
            assertThat(implicit.originalDigest()).isNotEqualTo(physical.originalDigest());
            c.setCellValue(" ");
            assertThat(rules.mark(c,3,false).value()).isFalse();
            assertThat(rules.mark(c,3,false).original()).isEqualTo(" ");
        }
    }
    @Test void textosNoReconocidosQuedanPendientesYSeConservan()throws Exception {
        try (var w=new XSSFWorkbook()) {
            var c=w.createSheet().createRow(0).createCell(0);
            for (var text:List.of("SI","NO","X.")) {
                c.setCellValue(text);
                var mark=rules.mark(c,0,false);
                assertThat(mark.value()).isNull();
                assertThat(mark.original()).isEqualTo(text);
                assertThat(mark.cause()).isEqualTo("MARK_REQUIRES_INTERPRETATION");
            }
        }
    }
    @Test void noAplicaYUnaMarcaNegativaConservanEvidenciaDistinta() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var row = workbook.createSheet().createRow(1);
            var cell = row.createCell(25);
            cell.setCellValue(" n/a ");
            var noAplica = rules.mark(cell,25,false);
            assertThat(noAplica.value()).isFalse();
            assertThat(noAplica.cause()).isEqualTo("NO_APLICA");
            assertThat(noAplica.original()).isEqualTo(" n/a ");
            assertThat(noAplica.column()).isEqualTo(26);
            cell.setCellValue(false);
            var negative = rules.mark(cell,25,false);
            var empty = rules.mark(null,25,false);
            assertThat(negative.value()).isFalse();
            assertThat(negative.cause()).isEqualTo("EXPLICIT_BOOLEAN");
            assertThat(empty.cause()).isEqualTo("APPROVED_EMPTY_FALSE");
            assertThat(noAplica.originalDigest()).isNotEqualTo(negative.originalDigest()).isNotEqualTo(empty.originalDigest());
        }
    }
    @Test void formulaNuncaSeEvalua()throws Exception{try(var w=new XSSFWorkbook()){var c=w.createSheet().createRow(0).createCell(0);c.setCellFormula("1=1");var mark=rules.mark(c,0,false);assertThat(mark.value()).isNull();assertThat(mark.cause()).isEqualTo("FORMULA_NOT_EVALUATED");assertThat(mark.original()).isEqualTo("1=1");}}
    @Test void fechaAmbiguaNoSeSustituye()throws Exception{try(var w=new XSSFWorkbook()){var r=w.createSheet().createRow(0);var c=r.createCell(0);c.setCellValue("X");var d=r.createCell(1);d.setCellValue("01/02/2020");var p=rules.presentation(c,0,false,d,true,false);assertThat(p.mark().value()).isTrue();assertThat(p.date()).isNull();assertThat(p.dateState()).isEqualTo("DATE_INVALID_OR_AMBIGUOUS");}}
    @Test void fechaYBooleanoNativosConservados()throws Exception{try(var w=new XSSFWorkbook()){var r=w.createSheet().createRow(0);var c=r.createCell(0);c.setCellValue(true);var d=r.createCell(1);d.setCellValue(LocalDate.of(2020,11,19));var style=w.createCellStyle();style.setDataFormat(w.createDataFormat().getFormat("mm/dd/yyyy"));d.setCellStyle(style);var p=rules.presentation(c,0,false,d,true,false);assertThat(p.date()).isEqualTo(LocalDate.of(2020,11,19));assertThat(p.mark().value()).isTrue();}}
    @Test void demandaResueltaNoResuelveEstadoNiDesconocidos()throws Exception{var f=new HistoricalEligibilityTests();try(var w=f.book()){var h=w.getSheetAt(0).getRow(0);var r=w.getSheetAt(0).getRow(1);h.createCell(19).setCellValue("Demanda presentada");r.createCell(19).setCellValue("X");h.createCell(20).setCellValue("Fecha de presentacion de la demanda");r.createCell(20).setCellValue("2020-11-19");var p=f.baseline(f.fixture.bytes(w));var a=f.first(p);assertThat(a.persistenceIssues()).contains("JUDICIAL_STATE_DECISION_REQUIRED","cancelado:NULL_PRESERVED_CURRENT_MODEL_INCOMPATIBLE").noneMatch(issue -> issue.startsWith("transaccion:") || issue.startsWith("archivado:") || issue.startsWith("demanda_presentada:"));assertThat(a.status()).isNotEqualTo(Status.READY);}}
    @Test void planificaLasSeisMarcasSinAprobacionesIndividualesConservandoProcedencia()throws Exception {
        var f=new HistoricalEligibilityTests();
        try(var w=f.book()) {
            var h=w.getSheetAt(0).getRow(0);
            var r=w.getSheetAt(0).getRow(1);
            String[] headers={"Con lugar","Desistido","Archivado","Oficios entregados por juzgado",
                    "Oficios de bancos presentado","Oficio de salario presentado"};
            for(int i=0;i<headers.length;i++) {
                h.createCell(19+i).setCellValue(headers[i]);
                if(i%2==0)r.createCell(19+i).setCellValue("X");
            }
            r.getCell(23).setCellValue("N/A");
            var bytes=f.fixture.bytes(w);
            var approval=f.approval();
            var flags=Map.of("demanda_presentada",false,"cancelado",false);
            var facts=f.facts(bytes,f.catalogs(true),new CaseApproval(approval.catalogIds(),approval.stateId(),flags,true,null));
            var plan=f.plan(bytes,facts);
            assertThat(f.first(plan).status()).isEqualTo(Status.READY);
            assertThat(plan.fields()).filteredOn(value->value.column()>=20).hasSize(6)
                    .allSatisfy(value->assertThat(value.originalDigest()).isNotBlank())
                    .extracting(value->value.cause()).containsExactlyInAnyOrder(
                            "APPROVED_X_TRUE","APPROVED_EMPTY_FALSE","INITIALIZED_FALSE_WEBJUDICIAL",
                            "APPROVED_EMPTY_FALSE","NO_APLICA","APPROVED_EMPTY_FALSE");
            assertThat(plan.fields()).filteredOn(field -> field.cause().equals("NO_APLICA")).singleElement()
                    .satisfies(field -> {
                        assertThat(field.target()).isEqualTo("casos.oficios_bancos_presentados");
                        assertThat(field.valueDigest()).isEqualTo(
                                com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash("H2A-field\0" + field.target() + "\0false"));
                    });
            assertThat(plan.fields()).filteredOn(field -> field.target().equals("casos.archivado") ||
                            field.target().equals("casos.transaccion"))
                    .allSatisfy(field -> assertThat(field.valueDigest()).isEqualTo(
                            com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash("H2A-field\0" + field.target() + "\0false")));
            assertThat(f.plan(bytes,facts)).isEqualTo(plan);
        }
    }
    @Test void modeloYDtoSoportanNullSinUnboxing()throws Exception{var type=com.ffdl.webjudicial.casos.entity.Caso.class;assertThat(type.getDeclaredField("cancelado").getType()).isEqualTo(Boolean.class);assertThat(type.getDeclaredField("transaccion").getType()).isEqualTo(Boolean.class);var caso=new com.ffdl.webjudicial.casos.entity.Caso(null,1,null);caso.setCancelado(null);caso.setTransaccion(null);assertThat(caso.isCancelado()).isNull();assertThat(caso.isTransaccion()).isNull();for(var c:com.ffdl.webjudicial.casos.dto.CasoDto.class.getRecordComponents())if(Set.of("cancelado","transaccion").contains(c.getName()))assertThat(c.getType()).isEqualTo(Boolean.class);}
    @Test void auditoriaDistingueNullDeFalseSinInventarCambio(){var old=new LinkedHashMap<String,Object>();old.put("cancelado",null);var same=new LinkedHashMap<>(old);assertThat(com.ffdl.webjudicial.auditoria.service.ValoresAuditoria.iguales(old,same)).isTrue();same.put("cancelado",false);assertThat(com.ffdl.webjudicial.auditoria.service.ValoresAuditoria.iguales(old,same)).isFalse();var json=tools.jackson.databind.json.JsonMapper.builder().build().valueToTree(old);assertThat(json.get("cancelado").isNull()).isTrue();}
}
