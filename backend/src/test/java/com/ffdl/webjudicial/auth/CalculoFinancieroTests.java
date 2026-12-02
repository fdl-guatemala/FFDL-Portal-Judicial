package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

class CalculoFinancieroTests {
    @Test void correspondenciaCarteraExactaSinRedondearNiPerderComponentes() {
        var a=CalculoFinanciero.asignarCartera(new BigDecimal("10.001"),new BigDecimal("20.002"),
                new BigDecimal("30.003"),new BigDecimal("40.004"));
        assertThat(a.version()).isEqualTo("CARTERA-1");
        assertThat(a.capital()).isEqualByComparingTo("10.001");
        assertThat(a.gastosAdministrativos()).isEqualByComparingTo("50.005");
        assertThat(a.mora()).isEqualByComparingTo("40.004");
        assertThatThrownBy(()->CalculoFinanciero.base(a.capital())).isInstanceOf(ResponseStatusException.class);
        assertThat(a.diferencias(new BigDecimal("10.00"),new BigDecimal("50.01"),new BigDecimal("40.00")))
                .containsEntry("capital",new BigDecimal("-0.001"))
                .containsEntry("gastosAdministrativos",new BigDecimal("0.005"))
                .containsEntry("mora",new BigDecimal("-0.004"));
    }
    @Test void sugerenciasIgualesNoCambianLasReglasJudiciales() {
        var a=CalculoFinanciero.asignarCartera(new BigDecimal("6000.00"),new BigDecimal("200.00"),
                new BigDecimal("100.00"),new BigDecimal("50.00"));
        var result=CalculoFinanciero.calcular(a.capital(),a.gastosAdministrativos(),a.mora(),
                CalculoFinanciero.GASTOS_COBRANZA_ALTA_MANUAL,new BigDecimal("3.00"));
        assertThat(result.saldoSistema()).isEqualByComparingTo("6350.00");
        assertThat(result.costasProcesales()).isEqualByComparingTo("635.00");
        assertThat(result.totalCobrar()).isEqualByComparingTo("7338.00");
        assertThat(a.diferencias(a.capital(),a.gastosAdministrativos(),a.mora()).values())
                .allSatisfy(v->assertThat(v.signum()).isZero());
    }
    @Test void sugerenciasNoOcultanDesbordesNiAusencias() {
        var a=CalculoFinanciero.asignarCartera(BigDecimal.ZERO,new BigDecimal("9999999999.99"),BigDecimal.ONE,BigDecimal.ZERO);
        assertThatThrownBy(()->CalculoFinanciero.base(a.gastosAdministrativos())).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->CalculoFinanciero.asignarCartera(null,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest
    @CsvSource({"100,20,5,10,3,125.00,500.00,638.00", "0,0,0,0,0,0.00,500.00,500.00",
            "1.01,2.02,3.03,4.04,5.05,6.06,500.00,515.15", "10.05,0,0,0,0,10.05,500.00,510.05",
            "10.04,0,0,0,0,10.04,500.00,510.04"})
    void formulasYRedondeo(String capital, String administrativos, String mora, String cobranza, String edictos,
                          String saldo, String costas, String total) {
        var resultado = CalculoFinanciero.calcular(new BigDecimal(capital), new BigDecimal(administrativos),
                new BigDecimal(mora), new BigDecimal(cobranza), new BigDecimal(edictos));
        assertThat(resultado.saldoSistema()).isEqualTo(new BigDecimal(saldo));
        assertThat(resultado.costasProcesales()).isEqualTo(new BigDecimal(costas));
        assertThat(resultado.totalCobrar()).isEqualTo(new BigDecimal(total));
    }

    @ParameterizedTest
    @CsvSource({"4999.99,500.00", "5000.00,500.00", "5000.05,500.01", "5000.10,500.01"})
    void costasAutomaticasAplicanMinimoPorcentajeYRedondeo(String saldo, String costas) {
        var resultado = CalculoFinanciero.calcular(new BigDecimal(saldo), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(resultado.costasProcesales()).isEqualByComparingTo(costas);
    }

    @Test
    void conservaCostasIngresadasManualmente() {
        var resultado = CalculoFinanciero.calcular(new BigDecimal("6000"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("125.50"));
        assertThat(resultado.costasProcesales()).isEqualByComparingTo("125.50");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "10000000000.00", "1.001"})
    void rechazaEntradasInvalidas(String valor) {
        assertThatThrownBy(() -> CalculoFinanciero.base(new BigDecimal(valor)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void rechazaSumaYTotalFueraDePrecision() {
        BigDecimal maximo = new BigDecimal("9999999999.99");
        assertThatThrownBy(() -> CalculoFinanciero.calcular(maximo, BigDecimal.ONE, null, null, null))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> CalculoFinanciero.calcular(maximo, null, null, null, null))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(CalculoFinanciero.base(maximo)).isEqualTo(maximo);
    }

    @Test
    void totalHistoricoNoRecalculaDerivadosNiInventaSaldo() {
        assertThat(CalculoFinanciero.total(new BigDecimal("777.00"), new BigDecimal("10.00"),
                new BigDecimal("33.00"), new BigDecimal("5.00"))).isEqualTo(new BigDecimal("825.00"));
        var cero = BigDecimal.ZERO;
        assertThat(CalculoFinanciero.total(cero, cero, cero, cero)).isEqualByComparingTo(cero);
        assertThat(CalculoFinanciero.total(null, cero, cero, cero)).isNull();
        assertThat(CalculoFinanciero.total(cero, null, cero, cero)).isNull();
        assertThat(CalculoFinanciero.total(cero, cero, null, cero)).isNull();
        assertThat(CalculoFinanciero.total(cero, cero, cero, null)).isNull();
    }
}
