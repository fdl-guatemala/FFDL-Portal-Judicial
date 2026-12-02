package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class DemandadoServiceTests {
    final DemandadoRepository repository = mock(DemandadoRepository.class);
    final AccesoExpedientes acceso = mock(AccesoExpedientes.class);
    final RelacionesExpediente relaciones = mock(RelacionesExpediente.class);
    final AuditoriaService auditoria = mock(AuditoriaService.class);
    final DemandadoService service = new DemandadoService(repository, acceso, relaciones, auditoria);
    final AccesoExpedientes.Alcance admin = new AccesoExpedientes.Alcance(7, null, true, true);
    Caso origen;
    Caso destino;
    Demandado demandado;

    @BeforeEach
    void preparar() {
        Sucursal sede = new Sucursal("S1", "Sucursal");
        ReflectionTestUtils.setField(sede, "id", 1);
        origen = new Caso(sede, 1, LocalDate.now());
        destino = new Caso(sede, 2, LocalDate.now());
        origen.setDemandaPresentada(false); destino.setDemandaPresentada(false);
        demandado = new Demandado(10, "Prueba");
        ReflectionTestUtils.setField(demandado, "version", 0L);
        when(acceso.escritura()).thenReturn(admin);
        when(repository.buscarVisible(1, true, null)).thenReturn(Optional.of(demandado));
        when(relaciones.caso(10, admin)).thenReturn(origen);
        when(relaciones.caso(20, admin)).thenReturn(destino);
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    DemandadoDto dto(int caso) {
        return new DemandadoDto(null, caso, "Prueba", null, null, null, null, null, null, null, null, null, null, 0L);
    }

    void rechaza() {
        assertThatThrownBy(() -> service.actualizar(1, dto(20))).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(409));
        assertThat(demandado.getCasoId()).isEqualTo(10);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    void rechazaReferencias() {
        when(repository.tieneReferencias(1)).thenReturn(true);
        rechaza();
    }

    @ParameterizedTest
    @CsvSource({"origen,true,false", "destino,true,false", "origen,false,true", "destino,false,true"})
    void rechazaBooleanoOFechaEnCualquieraDeLosCasos(String caso, boolean presentada, boolean conFecha) {
        Caso afectado = caso.equals("origen") ? origen : destino;
        afectado.setDemandaPresentada(presentada);
        afectado.setFechaPresentacionDemanda(conFecha ? LocalDate.of(2026, 1, 1) : null);
        rechaza();
        assertThat(demandado.getNombre()).isEqualTo("Prueba");
    }

    @Test
    void rechazaOtraSucursal() {
        Sucursal otra = new Sucursal("S2", "Otra");
        ReflectionTestUtils.setField(otra, "id", 2);
        destino.setSucursal(otra);
        rechaza();
    }

    @Test
    void rechazaEditorAunqueNoExistanReferencias() {
        var editor = new AccesoExpedientes.Alcance(8, 1, false, false);
        when(acceso.escritura()).thenReturn(editor);
        when(repository.buscarVisible(1, false, 1)).thenReturn(Optional.of(demandado));
        when(relaciones.caso(20, editor)).thenReturn(destino);
        assertThatThrownBy(() -> service.actualizar(1, dto(20))).isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    void sinCambioDeCasoNoAuditaNiImponeReglasDeTraslado() {
        origen.setDemandaPresentada(true);
        origen.setFechaPresentacionDemanda(LocalDate.of(2026, 1, 1));
        service.actualizar(1, dto(10));
        verify(repository, never()).tieneReferencias(anyInt());
        verifyNoInteractions(auditoria);
    }

    @Test
    void auditoriaUsaActorYValoresDelServicio() {
        service.actualizar(1, dto(20));
        assertThat(demandado.getCasoId()).isEqualTo(20);
        verify(auditoria).crear(argThat(a -> a.usuarioId().equals(7) && a.tabla().equals("demandados")
                && a.valorAnterior().get("casoId").equals(10) && a.valorNuevo().get("casoId").equals(20)));
    }

    DemandadoDto financiero(String capital, String administrativos, String mora, String cobranza, String edictos) {
        return new DemandadoDto(null, 10, "Editado", new BigDecimal("999.00"), new BigDecimal(capital),
                new BigDecimal(administrativos), new BigDecimal(mora), new BigDecimal("9999"),
                new BigDecimal(cobranza), null, new BigDecimal(edictos), "CLIENTE", null, 0L);
    }

    @Test
    void creacionAplicaCobranzaFijaEIgnoraDerivadosManipuladosInclusoDesdeServicio() {
        var creado = service.crear(financiero("100", "20", "5", "10", "3"));
        assertThat(creado.saldoSistema()).isEqualByComparingTo("125.00");
        assertThat(creado.costasProcesales()).isEqualByComparingTo("500.00");
        assertThat(creado.gastosCobranza()).isEqualByComparingTo("350.00");
        assertThat(creado.totalCobrar()).isEqualByComparingTo("978.00");
        assertThat(creado.montoDemanda()).isEqualByComparingTo("978.00");
    }

    @Test
    void creacionCalculaCostasCuandoNoSeIndican() {
        var creado = service.crear(new DemandadoDto(null, 10, "Prueba", null, new BigDecimal("5000.10"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, null, BigDecimal.ZERO, null, null, null));
        assertThat(creado.saldoSistema()).isEqualByComparingTo("5000.10");
        assertThat(creado.costasProcesales()).isEqualByComparingTo("500.01");
    }

    @Test
    void edicionNoFinancieraConservaHistoricoYComparaSinEscala() {
        demandado.setCapital(new BigDecimal("100.00"));
        demandado.setSaldoSistema(new BigDecimal("777.00"));
        demandado.setCostasProcesales(new BigDecimal("33.00"));
        demandado.setGastosCobranza(new BigDecimal("10.00"));
        var editado = service.actualizar(1, financiero("100.0", "0", "0", "350", "0"));
        assertThat(editado.saldoSistema()).isEqualByComparingTo("777");
        assertThat(editado.costasProcesales()).isEqualByComparingTo("33");
        assertThat(editado.gastosCobranza()).isEqualByComparingTo("10");
        assertThat(editado.totalCobrar()).isEqualByComparingTo("820");
        assertThat(editado.nombre()).isEqualTo("Editado");
    }

    @ParameterizedTest
    @CsvSource({"1,0,0,0", "0,1,0,0", "0,0,1,0", "0,0,0,1"})
    void cambioDeCadaBaseRecalculaHistorico(String capital, String administrativos, String mora, String edictos) {
        demandado.setSaldoSistema(new BigDecimal("777"));
        demandado.setCostasProcesales(new BigDecimal("33"));
        demandado.setGastosCobranza(new BigDecimal("10"));
        var editado = service.actualizar(1, financiero(capital, administrativos, mora, "350", edictos));
        var esperado = com.ffdl.webjudicial.demandados.service.CalculoFinanciero.calcular(new BigDecimal(capital),
                new BigDecimal(administrativos), new BigDecimal(mora), new BigDecimal("10"), new BigDecimal(edictos), new BigDecimal("33"));
        assertThat(editado.saldoSistema()).isEqualTo(esperado.saldoSistema());
        assertThat(editado.costasProcesales()).isEqualTo(esperado.costasProcesales());
        assertThat(editado.gastosCobranza()).isEqualByComparingTo("10");
        assertThat(editado.totalCobrar()).isEqualTo(esperado.totalCobrar());
    }

    @Test
    void desbordamientoNoMutaEntidadNiGuarda() {
        assertThatThrownBy(() -> service.actualizar(1, financiero("9999999999.99", "1", "0", "0", "0")))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(demandado.getNombre()).isEqualTo("Prueba");
        assertThat(demandado.getCapital()).isEqualByComparingTo("0");
        assertThat(demandado.getSaldoSistema()).isNull();
        verify(repository, never()).saveAndFlush(any());
    }
    @Test
    void baseHistoricaDesconocidaNoSeSustituyePorCero() {
        demandado.setCapital(null);
        assertThatThrownBy(() -> service.actualizar(1, dto(10))).isInstanceOf(ResponseStatusException.class)
                .satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode().value()).isEqualTo(400));
        assertThat(demandado.getCapital()).isNull();
        verifyNoInteractions(auditoria);
        var corregido = service.actualizar(1, financiero("50", "0", "0", "0", "0"));
        assertThat(corregido.capital()).isEqualByComparingTo("50");
        assertThat(corregido.montoDemanda()).isEqualByComparingTo("550");
    }

    @Test void procedenciaConPilotoApagadoNuncaSeConvierteEnAltaManual() {
        var dto=new DemandadoDto(null,10,"Prueba",null,null,null,null,null,null,null,null,null,null,null,
                java.util.UUID.randomUUID().toString());
        assertThatThrownBy(()->service.crear(dto)).isInstanceOf(ResponseStatusException.class);
        verify(repository,never()).save(any());verifyNoInteractions(auditoria);
    }

}
