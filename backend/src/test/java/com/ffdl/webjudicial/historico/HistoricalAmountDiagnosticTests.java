package com.ffdl.webjudicial.historico;

import org.junit.jupiter.api.Test;
import com.ffdl.webjudicial.historico.service.HistoricalAmountDiagnostic;
import static com.ffdl.webjudicial.historico.service.HistoricalAmountDiagnostic.Classification.*;
import static org.assertj.core.api.Assertions.*;

class HistoricalAmountDiagnosticTests {
    @Test void residuoCompatibleConDobleConservaOriginalSinModificarImportador() {
        var a=HistoricalAmountDiagnostic.analyze("92.67999999999999");
        assertThat(a.original()).isEqualByComparingTo("92.67999999999999");
        assertThat(a.classification()).isEqualTo(REPRESENTATION_COMPATIBLE);
        assertThat(a.difference()).isEqualByComparingTo("0.00000000000001");
        assertThat(a.toString()).doesNotContain("92");
    }
    @Test void fraccionSignificativaNoSeDeclaraArtefactoDeRepresentacion() {
        var a=HistoricalAmountDiagnostic.analyze("100.125");
        assertThat(a.classification()).isEqualTo(SIGNIFICANT_DECIMAL_DIFFERENCE);
        assertThat(a.difference()).isEqualByComparingTo("0.005");
    }
    @Test void ceroYDecimalesExactosNoGeneranDiferencia() {
        assertThat(HistoricalAmountDiagnostic.analyze("0").classification()).isEqualTo(CENT_EXACT);
        assertThat(HistoricalAmountDiagnostic.analyze("123.4500").difference()).isEqualByComparingTo("0");
    }
    @Test void signoYRangoNoSeApruebanPorTolerancia() {
        assertThat(HistoricalAmountDiagnostic.analyze("-1.001").classification()).isEqualTo(OUT_OF_TARGET_RANGE);
        assertThat(HistoricalAmountDiagnostic.analyze("10000000000.00").classification()).isEqualTo(OUT_OF_TARGET_RANGE);
    }
    @Test void entradaAusenteOInvalidaNoSeConvierteEnCero() {
        assertThatThrownBy(()->HistoricalAmountDiagnostic.analyze("")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(()->HistoricalAmountDiagnostic.analyze("1,234.567")).isInstanceOf(NumberFormatException.class);
    }
}
