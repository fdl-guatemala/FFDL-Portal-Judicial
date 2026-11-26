package com.ffdl.webjudicial.historico;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.ffdl.webjudicial.historico.service.HistoricalIndividualBalance;
import com.ffdl.webjudicial.historico.service.HistoricalIndividualBalance.Base;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.Kind;
import static org.assertj.core.api.Assertions.*;

class HistoricalFeasibilityTests {
    final HistoricalMoraNormalizationTests fixture=new HistoricalMoraNormalizationTests();
    Map<Base,BigDecimal> individualBases() {
        return new EnumMap<>(Map.of(Base.CAPITAL,new BigDecimal("100.00"),Base.ADMINISTRATIVOS,new BigDecimal("10.00"),
                Base.MORA,new BigDecimal("5.00"),Base.COBRANZA,new BigDecimal("2.00"),Base.EDICTOS,new BigDecimal("3.00"),Base.COSTAS,new BigDecimal("7.00")));
    }
    @Test void creditoAusenteEsNullYRelacionesUsanOrigenDeCasoSinAsignarIds()throws Exception {
        try(var w=fixture.book("0.031")) {
            byte[] input=fixture.bytes(w);
            var p=fixture.preview(input,fixture.ledger).batch();var c=p.feasibility().cases().getFirst();
            assertThat(c.credit().state()).isEqualTo("ABSENT_NULL_ALLOWED");assertThat(c.credit().value()).isNull();
            assertThat(c.generatedCaseId()).isNull();assertThat(c.idGeneration()).isEqualTo("POSTGRESQL_IDENTITY_AT_FUTURE_INSERT");
            var parent=p.changes().stream().filter(a->a.kind()==Kind.CASO).findFirst().orElseThrow();
            assertThat(p.changes()).anyMatch(a->a.kind()==Kind.DEMANDADOS&&parent.originKey().equals(a.parentKey()));
            assertThat(c.verifiedPersonCount()).isNull();assertThat(c.individualBalanceCalculable()).isFalse();
            assertThat(fixture.preview(input,fixture.ledger).batch()).isEqualTo(p);
        }
    }
    @Test void creditoPresenteSeConservaPeroNoSePublica()throws Exception {
        try(var w=fixture.book("0.031")) {
            w.getSheetAt(0).getRow(0).createCell(14).setCellValue("No. Asistencia Financiera");
            w.getSheetAt(0).getRow(1).createCell(14).setCellValue("000-CREDITO-PRIVADO");
            var p=fixture.preview(fixture.bytes(w),fixture.ledger).batch();
            assertThat(p.feasibility().cases().getFirst().credit().value()).isEqualTo("000-CREDITO-PRIVADO");
            assertThat(p.toString()+p.feasibility().csv(p.sourceSnapshot())).doesNotContain("000-CREDITO-PRIVADO");
        }
    }
    @Test void fechaHistoricaAusenteNoSeReemplazaPorActuacionOPresentacionOImportacion()throws Exception {
        try(var w=fixture.book("0.031")) {
            w.getSheetAt(0).getRow(0).createCell(14).setCellValue("Fecha de Presentacion de la Demanda");
            w.getSheetAt(0).getRow(1).createCell(14).setCellValue("2026-11-10");
            var date=fixture.preview(fixture.bytes(w),fixture.ledger).batch().feasibility().cases().getFirst().historicalUpdated();
            assertThat(date.value()).isNull();assertThat(date.state()).isEqualTo("ABSENT_NULL_ALLOWED");
        }
    }
    @Test void conservaFechaHistoricaLiteralYFormulaSigueEnRevisionSinTomarCache()throws Exception {
        try(var w=fixture.book("0.031")) {
            w.getSheetAt(0).getRow(0).createCell(14).setCellValue("Fecha de actualizacion");
            var date=w.getSheetAt(0).getRow(1).createCell(14);date.setCellValue("2025-12-13");
            assertThat(fixture.preview(fixture.bytes(w),fixture.ledger).batch().feasibility().cases().getFirst().historicalUpdated().value()).isEqualTo(LocalDate.of(2025,12,13));
            date.setCellFormula("A2");date.getCTCell().setV("45000");
            var result=fixture.preview(fixture.bytes(w),fixture.ledger).batch().feasibility().cases().getFirst().historicalUpdated();
            assertThat(result.value()).isNull();assertThat(result.state()).isEqualTo("FORMULA_PRESERVED_NULL_ALLOWED");assertThat(result.originalFormula()).isEqualTo("A2");
        }
    }
    @Test void calculaSoloBasesIndividualesConfirmadasUsandoReglasDelPortal() {
        var result=new HistoricalIndividualBalance().assess(true,individualBases());
        assertThat(result.calculable()).isTrue();assertThat(result.calculated().saldoSistema()).isEqualByComparingTo("115.00");
        assertThat(result.calculated().costasProcesales()).isEqualByComparingTo("7.00");
        assertThat(result.calculated().totalCobrar()).isEqualByComparingTo("127.00");
    }
    @Test void basesDeCasoNoSonIndividualesAunqueTodasSeanNumericas() {
        var result=new HistoricalIndividualBalance().assess(false,individualBases());
        assertThat(result.calculable()).isFalse();assertThat(result.calculated()).isNull();
        assertThat(result.causes()).contains("INDIVIDUAL_MEMBERSHIP_OR_OWNERSHIP_UNVERIFIED");
    }
    @Test void informaCadaBaseAusenteSinCeroNiCostasInicialesArtificiales() {
        for(var base:Base.values()) {
            var input=individualBases();input.remove(base);
            var result=new HistoricalIndividualBalance().assess(true,input);
            assertThat(result.calculable()).isFalse();assertThat(result.calculated()).isNull();assertThat(result.missing()).containsExactly(base);
            assertThat(input).doesNotContainKey(base);
        }
    }
    @Test void ceroExplicitoSeAceptaPeroPrecisionSignoYRangoSeConservan() {
        var input=individualBases();input.put(Base.EDICTOS,BigDecimal.ZERO);
        assertThat(new HistoricalIndividualBalance().assess(true,input).calculable()).isTrue();
        for(var base:Base.values())for(String invalid:List.of("-1.00","1.001","10000000000.00")) {
            var invalidInput=individualBases();invalidInput.put(base,new BigDecimal(invalid));
            var result=new HistoricalIndividualBalance().assess(true,invalidInput);
            assertThat(result.calculable()).isFalse();assertThat(result.causes()).contains("INDIVIDUAL_BASE_PRECISION_SIGN_OR_RANGE_INVALID");
        }
    }
}
