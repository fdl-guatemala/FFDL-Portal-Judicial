package com.ffdl.webjudicial.historico;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.*;
import static org.assertj.core.api.Assertions.*;

class HistoricalEmptyEdictosTests {
    final HistoricalMoraNormalizationTests fixture=new HistoricalMoraNormalizationTests();
    final HistoricalDistributionTests partyFixture=new HistoricalDistributionTests();
    CaseDistribution plan(XSSFWorkbook w)throws Exception{return batch(w).distribution().cases().getFirst();}
    HistoricalBatchReport batch(XSSFWorkbook w)throws Exception{return fixture.preview(fixture.bytes(w),fixture.ledger).batch();}
    Amount edictos(CaseDistribution c){return c.components().stream().filter(a->a.component().equals("edictos")).findFirst().orElseThrow();}
    @Test void celdaAusenteBlancaOVaciaSeInfiereSoloConColumnaConocida()throws Exception {
        for(String mode:List.of("MISSING_CELL","BLANK","EMPTY","SPACES"))try(var w=fixture.book("1")) {
            var row=w.getSheetAt(0).getRow(1);
            if(!mode.equals("MISSING_CELL")){var c=row.createCell(11);if(mode.equals("BLANK"))c.setBlank();else c.setCellValue(mode.equals("EMPTY")?"":"  ");}
            var amount=edictos(plan(w));assertThat(amount.normalized()).isEqualTo(new BigDecimal("0.00"));
            assertThat(amount.original()).isNull();assertThat(amount.normalizationDifference()).isNull();
            assertThat(amount.inferredFromEmpty()).isTrue();assertThat(amount.cause()).isEqualTo(HistoricalDistributionReport.EDICTOS_EMPTY_INFERRED_ZERO);
        }
    }
    @Test void ceroExplicitoConservaSuProcedenciaExplicita()throws Exception {try(var w=fixture.book("1")){
        fixture.numeric(w.getSheetAt(0).getRow(1),11,"0");var a=edictos(plan(w));
        assertThat(a.original()).isEqualByComparingTo("0");assertThat(a.normalized()).isEqualTo(new BigDecimal("0.00"));
        assertThat(a.inferredFromEmpty()).isFalse();assertThat(a.cause()).isEqualTo("EXPLICIT_CASE_COMPONENT");
    }}
    @Test void importePositivoSeConservaYDistribuyeCentavosExactos()throws Exception {try(var w=fixture.book("1")){
        partyFixture.parties(w,"Persona Alfa, Persona Beta y Persona Gamma");fixture.numeric(w.getSheetAt(0).getRow(1),11,"0.02");
        var c=plan(w);var a=edictos(c);assertThat(a.original()).isEqualByComparingTo("0.02");assertThat(a.inferredFromEmpty()).isFalse();
        assertThat(c.shares().stream().filter(s->s.component().equals("edictos")).map(Share::amount)).containsExactly(new BigDecimal("0.01"),new BigDecimal("0.01"),new BigDecimal("0.00"));
    }}
    @Test void ceroInferidoSeReparteYConservaTotalSinCompensarMontoReclamado()throws Exception {try(var w=fixture.book("1")){
        partyFixture.parties(w,"Persona Alfa, Persona Beta y Persona Gamma");var c=plan(w);
        assertThat(c.shares().stream().filter(s->s.component().equals("edictos"))).hasSize(3).allSatisfy(s->{assertThat(s.amount()).isEqualTo(new BigDecimal("0.00"));assertThat(s.roundingNumerator()).isZero();});
        assertThat(c.balances().stream().map(Balance::total).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo("12.10");
        assertThat(c.originalClaim()).isEqualByComparingTo("300");assertThat(c.originalTotal()).isEqualByComparingTo("12.10");
    }}
    @Test void procedenciaPublicaYPrivadaDistingueAusenciaDeCeroOriginal()throws Exception {try(var w=fixture.book("1")){
        partyFixture.parties(w,"Persona Alfa");var p=batch(w);var c=p.distribution().cases().getFirst();
        assertThat(p.distribution().csv(p.sourceSnapshot())).contains(HistoricalDistributionReport.EDICTOS_EMPTY_INFERRED_ZERO).doesNotContain("Persona Alfa");
        assertThat(p.distribution().restrictedCsv(p.sourceSnapshot())).contains("COMPONENT,,edictos,,0.00,,");
        assertThat(c.sourceOriginals()).doesNotContainKey("edictos_literal");
        assertThat(p.fields()).anySatisfy(f->{assertThat(f.target()).isEqualTo("demandados.edictos");assertThat(f.column()).isEqualTo(12);assertThat(f.cause()).isEqualTo(HistoricalDistributionReport.EDICTOS_EMPTY_INFERRED_ZERO);});
    }}
    @Test void ausenciaDeOtrosComponentesNoSeConvierteEnCero()throws Exception {
        var positions=Map.of("capital",5,"administrativos",6,"mora",7,"cobranza",9,"costas",10);
        for(var entry:positions.entrySet())try(var w=fixture.book("1")){
            partyFixture.parties(w,"Persona Alfa");var row=w.getSheetAt(0).getRow(1);row.removeCell(row.getCell(entry.getValue()));
            var c=plan(w);assertThat(c.components()).noneMatch(a->a.component().equals(entry.getKey()));
            assertThat(edictos(c).normalized()).isEqualTo(new BigDecimal("0.00"));assertThat(c.balances()).allSatisfy(b->assertThat(b.total()).isNull());
        }
    }
    @Test void encabezadoAusenteODuplicadoNoAutorizaInferencia()throws Exception {for(boolean duplicate:List.of(false,true))try(var w=fixture.book("1")){
        var header=w.getSheetAt(0).getRow(0);if(duplicate)header.createCell(15).setCellValue("Edictos");else header.removeCell(header.getCell(11));
        assertThat(plan(w).components()).noneMatch(a->a.component().equals("edictos"));
    }}
    @Test void formulaOMarcadorOImporteInvalidoNoEsCeldaVacia()throws Exception {for(String value:List.of("FORMULA","- -","-1","1.001","invalido"))try(var w=fixture.book("1")){
        var c=w.getSheetAt(0).getRow(1).createCell(11);if(value.equals("FORMULA"))c.setCellFormula("A2");else c.setCellValue(value);
        assertThat(plan(w).components()).noneMatch(a->a.component().equals("edictos"));
    }}
    @Test void inferenciaNoResuelveTotalesDiscrepantesNiSeDuplicaAlRepetir()throws Exception {try(var w=fixture.book("0.045")){
        partyFixture.parties(w,"Persona Alfa y Persona Beta");byte[] input=fixture.bytes(w);
        var p=fixture.preview(input,fixture.ledger).batch();var c=p.distribution().cases().getFirst();
        assertThat(c.state()).isEqualTo("REVIEW");assertThat(c.causes()).contains("ORIGINAL_TOTAL_REQUIRES_MANUAL_REVIEW");
        assertThat(c.components().stream().filter(Amount::inferredFromEmpty)).hasSize(1);
        assertThat(fixture.preview(input,fixture.ledger).batch()).isEqualTo(p);
    }}
}
