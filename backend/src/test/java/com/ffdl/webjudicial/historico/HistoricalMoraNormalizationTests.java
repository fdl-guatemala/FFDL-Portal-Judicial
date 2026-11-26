package com.ffdl.webjudicial.historico;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import com.ffdl.webjudicial.historico.service.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static org.assertj.core.api.Assertions.*;

class HistoricalMoraNormalizationTests {
    final Instant now=Instant.parse("2026-11-17T12:00:00Z");
    final String branch=hash("branch");
    final BranchCatalog catalog=new BranchCatalog(Map.of("Sucursal sintetica",branch));
    final Inventory inventory=new Inventory(hash("readonly"),now,Map.of(branch,List.of()));
    final Ledger ledger=new Ledger(hash("ledger"),now,List.of());
    final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    final HistoricalBatchPlanner planner=new HistoricalBatchPlanner(reader,new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader)));
    @ParameterizedTest @CsvSource({"1.23,1.23","1.234,1.23","1.235,1.24","1.245,1.25","-1.234,-1.23","-1.235,-1.24","-1.245,-1.25","0,0.00","0.004,0.00","-0.004,0.00"})
    void reglaHalfUpExactaIncluyeSignosYMediosCentavos(String original,String expected) {
        assertThat(HistoricalMoraNormalizer.normalize(new BigDecimal(original))).isEqualTo(new BigDecimal(expected));
    }
    void numeric(XSSFRow row,int col,String raw) {
        var cell=row.createCell(col,CellType.NUMERIC);cell.getCTCell().setV(raw);
    }
    void formula(XSSFRow row,int col,String expression,String cached) {
        var cell=row.createCell(col);cell.setCellFormula(expression);cell.getCTCell().setV(cached);
    }
    XSSFWorkbook book(String raw) {
        var w=new XSSFWorkbook();var s=w.createSheet("Resumen");var h=s.createRow(0);
        String[] headers={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","fecha de traslado a Juridico",
                "Capital","Gastos Administrativos","Mora","Saldo según el sistema","Gastos de Cobranza","costas Procesales","Edictos","Total a Cobrar","monto en demanda"};
        for(int i=0;i<headers.length;i++)h.createCell(i).setCellValue(headers[i]);
        var r=s.createRow(1);numeric(r,0,"7");r.createCell(1).setCellValue("Sucursal sintetica");r.createCell(2).setCellValue("EXP_PRIVADO");
        numeric(r,5,"10");numeric(r,6,"0");numeric(r,7,raw);numeric(r,9,"0");numeric(r,13,"300");
        var saldo=new BigDecimal("10").add(new BigDecimal(raw));var costas=saldo.multiply(new BigDecimal("0.1"));
        formula(r,8,"SUM(F2+G2+H2)",saldo.toPlainString());
        formula(r,10,"SUM(I2:J2)*0.1",costas.toPlainString());
        formula(r,12,"SUM(I2:L2)",saldo.add(costas).toPlainString());
        return w;
    }
    byte[] bytes(XSSFWorkbook wb)throws Exception {var out=new ByteArrayOutputStream();wb.write(out);return out.toByteArray();}
    HistoricalBatchPlanner.Preview preview(byte[] b,Ledger existing) {return planner.preview(b,"fixture","",catalog,inventory,existing,hash("actor"),now);}
    @Test void conservaOriginalNormalizadoYDeltaSinPublicarImportes()throws Exception {
        try(var w=book("0.045")) {
            byte[] b=bytes(w),copy=b.clone();var p=preview(b,ledger);var m=p.batch().financial().mora().getFirst();
            assertThat(m.originalRaw()).isEqualTo("0.045");assertThat(m.original()).isEqualTo(new BigDecimal("0.045"));
            assertThat(m.normalized()).isEqualTo(new BigDecimal("0.05"));assertThat(m.difference()).isEqualByComparingTo("0.005");
            assertThat(m.state()).isEqualTo(MoraState.NORMALIZED);
            assertThat(p.batch().financial().accumulatedDifference()).isEqualByComparingTo("0.005");
            assertThat(p.batch().csv()+p.batch()+p.batch().financial().csv(p.batch().sourceSnapshot())).doesNotContain("EXP_PRIVADO","0.045","11.0495");
            assertThat(p.batch().financial().restrictedCsv(p.batch().sourceSnapshot())).contains("0.045","0.05","0.005");
            assertThat(b).isEqualTo(copy);
        }
    }
    @Test void totalDependienteDeMoraYCostasRequiereRevisionSinCompensarDemanda()throws Exception {
        try(var w=book("0.045")) {
            var p=preview(bytes(w),ledger);var t=p.batch().financial().totals().getFirst();
            assertThat(t.state()).isEqualTo(TotalState.CHANGED_REVIEW);
            assertThat(t.originalStored()).isEqualByComparingTo("11.0495");assertThat(t.normalizedChain()).isEqualByComparingTo("11.055");
            assertThat(t.visibleDifference()).isEqualByComparingTo("0.01");
            assertThat(p.batch().changes()).anyMatch(c->c.kind()==Kind.CASO&&c.state()==State.REVIEW&&c.causes().contains("MORA_DEPENDENT_TOTAL_CHANGED_MANUAL_REVIEW"));
            assertThat(w.getSheetAt(0).getRow(1).getCell(12).getRawValue()).isEqualTo("11.0495");
            assertThat(w.getSheetAt(0).getRow(1).getCell(13).getRawValue()).isEqualTo("300");
        }
    }
    @Test void normalizacionSinCambioVisibleNoInventaRevisionPorTotal()throws Exception {
        try(var w=book("0.031")) {
            var p=preview(bytes(w),ledger);
            assertThat(p.batch().financial().totals().getFirst().state()).isEqualTo(TotalState.UNCHANGED);
            assertThat(p.batch().financial().totals().getFirst().visibleDifference()).isEqualByComparingTo("0");
        }
    }
    @Test void ausenciaNoSeConvierteEnCeroYCeroConservaProcedencia()throws Exception {
        assertThat(HistoricalMoraNormalizer.normalize(null)).isNull();
        try(var w=book("0")) {
            var zero=preview(bytes(w),ledger).batch().financial().mora().getFirst();
            assertThat(zero.state()).isEqualTo(MoraState.NORMALIZED);assertThat(zero.normalized()).isEqualTo(new BigDecimal("0.00"));
            w.getSheetAt(0).getRow(1).getCell(7).setBlank();
            var missing=preview(bytes(w),ledger).batch().financial().mora().getFirst();
            assertThat(missing.state()).isEqualTo(MoraState.ABSENT);assertThat(missing.original()).isNull();assertThat(missing.normalized()).isNull();
        }
    }
    @ParameterizedTest @CsvSource({"-1.235,-1.24","-0.004,0.00","10000000000,10000000000.00"})
    void reglaMatematicaNoRelajaSignoORangoExistentes(String raw,String expected)throws Exception {
        try(var w=book(raw)) {
            var p=preview(bytes(w),ledger);var m=p.batch().financial().mora().getFirst();
            assertThat(m.normalized()).isEqualTo(new BigDecimal(expected));assertThat(m.state()).isEqualTo(MoraState.REJECTED);
            assertThat(p.batch().changes()).anyMatch(c->c.kind()==Kind.CASO&&c.state()==State.BLOCKED);
        }
    }
    @Test void conservaBloqueosDeOtrosComponentesYFormulasDesconocidas()throws Exception {
        try(var w=book("0.045")) {
            numeric(w.getSheetAt(0).getRow(1),5,"10.001");
            var p=preview(bytes(w),ledger);
            assertThat(p.batch().fields()).anyMatch(f->f.target().equals("demandados.capital")&&f.state()==FieldState.BLOCKED);
            assertThat(p.batch().financial().mora().getFirst().state()).isEqualTo(MoraState.NORMALIZED);
            w.getSheetAt(0).getRow(1).getCell(12).setCellFormula("SUM(A1:A9)");
            var unknown=preview(bytes(w),ledger).batch().financial().totals().getFirst();
            assertThat(unknown.state()).isEqualTo(TotalState.UNVERIFIED_REVIEW);
        }
    }
    @Test void noEvaluaMoraFormulaNiAceptaCacheQueContradiceTotales()throws Exception {
        try(var w=book("0.045")) {
            w.getSheetAt(0).getRow(1).getCell(12).getCTCell().setV("999");
            assertThat(preview(bytes(w),ledger).batch().financial().totals().getFirst().state()).isEqualTo(TotalState.UNVERIFIED_REVIEW);
            w.getSheetAt(0).getRow(1).getCell(7).setCellFormula("1+2");
            var m=preview(bytes(w),ledger).batch().financial().mora().getFirst();
            assertThat(m.state()).isEqualTo(MoraState.REVIEW);assertThat(m.normalized()).isNull();
        }
    }
    @Test void reprocesarNoDuplicaOrigenesNiNormalizacionesYRespetaLedger()throws Exception {
        try(var w=book("0.045")) {
            byte[] b=bytes(w);var first=preview(b,ledger).batch();var second=preview(b,ledger).batch();
            assertThat(first).isEqualTo(second);assertThat(first.financial().mora()).hasSize(1);
            assertThat(first.changes()).extracting(Change::originKey).doesNotHaveDuplicates();
            var receipts=first.changes().stream().map(c->new Receipt(c.originKey(),first.sourceSnapshot(),c.contentDigest(),hash(c.originKey()+"target"),0)).toList();
            assertThat(preview(b,new Ledger(hash("committed"),now,receipts)).batch().changes()).allMatch(c->c.state()==State.ALREADY_IMPORTED);
        }
    }
}
