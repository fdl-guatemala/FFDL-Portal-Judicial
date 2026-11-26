package com.ffdl.webjudicial.historico;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.TotalState;
import static org.assertj.core.api.Assertions.*;

class HistoricalComponentNormalizationTests {
    final HistoricalMoraNormalizationTests fixture=new HistoricalMoraNormalizationTests();
    @Test void aceptaSoloResiduosDeRepresentacionConProcedenciaYConservaTotalesEnRevision()throws Exception {
        try(var w=fixture.book("0.031")) {
            fixture.numeric(w.getSheetAt(0).getRow(1),5,"10.000000000000002");
            fixture.numeric(w.getSheetAt(0).getRow(1),6,"1.0000000000000002");
            var result=fixture.preview(fixture.bytes(w),fixture.ledger).batch();
            assertThat(result.financial().components()).hasSize(2).allMatch(c->c.accepted());
            assertThat(result.financial().components().getFirst().originalRaw()).isEqualTo("10.000000000000002");
            assertThat(result.financial().components().getFirst().normalized()).isEqualByComparingTo("10.00");
            assertThat(result.fields()).filteredOn(f->f.target().equals("demandados.capital")||f.target().equals("demandados.gastos_administrativos"))
                    .allMatch(f->f.state()==FieldState.REVIEW&&f.cause().equals("REPRESENTATION_ACCEPTED_INDIVIDUAL_OWNERSHIP_UNVERIFIED"));
            assertThat(result.financial().restrictedCsv(result.sourceSnapshot())).contains("10.000000000000002");
            assertThat(result.toString()+result.financial().csv(result.sourceSnapshot())).doesNotContain("10.000000000000002");
        }
    }
    @Test void fraccionSignificativaYNegativoSiguenBloqueados()throws Exception {
        for(String raw:new String[]{"10.001","-0.000000000000001"})try(var w=fixture.book("0.031")) {
            fixture.numeric(w.getSheetAt(0).getRow(1),5,raw);
            var result=fixture.preview(fixture.bytes(w),fixture.ledger).batch();
            assertThat(result.financial().components()).allMatch(c->!c.accepted());
            assertThat(result.changes()).anyMatch(c->c.kind()==Kind.CASO&&c.state()==State.BLOCKED);
        }
    }
    @Test void revisionAnteriorDelTotalNoDesaparecePorUnaNormalizacionAdicional()throws Exception {
        try(var w=fixture.book("0.054")) {
            var row=w.getSheetAt(0).getRow(1);String raw="9.999999999999999";fixture.numeric(row,5,raw);
            var saldo=new BigDecimal(raw).add(new BigDecimal("0.054"));var costas=saldo.multiply(new BigDecimal("0.1"));
            fixture.formula(row,8,"SUM(F2+G2+H2)",saldo.toPlainString());fixture.formula(row,10,"SUM(I2:J2)*0.1",costas.toPlainString());
            fixture.formula(row,12,"SUM(I2:L2)",saldo.add(costas).toPlainString());
            var result=fixture.preview(fixture.bytes(w),fixture.ledger).batch();
            assertThat(result.financial().totals().getFirst().state()).isEqualTo(TotalState.RETAINED_REVIEW);
            assertThat(result.changes()).anyMatch(c->c.kind()==Kind.CASO&&c.causes().contains("PREVIOUS_TOTAL_DIFFERENCE_UNRESOLVED"));
        }
    }
}
