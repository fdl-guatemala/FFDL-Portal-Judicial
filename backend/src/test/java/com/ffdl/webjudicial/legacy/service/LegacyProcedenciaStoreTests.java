package com.ffdl.webjudicial.legacy.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository.FilaCartera;

class LegacyProcedenciaStoreTests {
    static final Instant AHORA=Instant.parse("2026-12-01T18:00:00Z");
    FilaCartera fila(int minutos) {
        return new FilaCartera(7,1,UUID.randomUUID(),4,2,"0001","0001","Sintético",
                java.math.BigDecimal.ONE,java.math.BigDecimal.ONE,java.math.BigDecimal.ZERO,java.math.BigDecimal.TEN,
                AHORA.plusSeconds(minutos*60L).atOffset(ZoneOffset.UTC));
    }
    @Test void referenciaOpacaLigadaAUsuarioSesionYContexto() {
        var store=new LegacyPreviewStore(Clock.fixed(AHORA,ZoneOffset.UTC),8,100000);
        var a=store.referenciar(1,"sesion","contexto",fila(90),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA);
        var b=store.referenciar(1,"sesion","contexto",fila(90),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA);
        assertThat(a.version()).isEqualTo(4);assertThat(a).isNotEqualTo(b);
        assertThat(store.procedencia(1,a,"sesion","contexto").codigo()).isEqualTo("0001");
        assertThatThrownBy(()->store.procedencia(2,a,"sesion","contexto")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->store.procedencia(1,a,"otra","contexto")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->store.procedencia(1,a,"sesion","otro")).isInstanceOf(ResponseStatusException.class);
    }
    @Test void caducaALosTreintaMinutosOSegunLaRetencionMasProxima() {
        var reloj=mock(Clock.class);when(reloj.instant()).thenReturn(AHORA);
        var store=new LegacyPreviewStore(reloj,8,100000);
        var corta=store.referenciar(1,"s","0",fila(5),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA);var larga=store.referenciar(1,"s","0",fila(90),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA);
        assertThat(store.procedencia(1,corta,"s","0").expiresAt()).isEqualTo(AHORA.plusSeconds(300));
        assertThat(store.procedencia(1,larga,"s","0").expiresAt()).isEqualTo(AHORA.plusSeconds(1800));
        when(reloj.instant()).thenReturn(AHORA.plusSeconds(1800));
        assertThatThrownBy(()->store.procedencia(1,larga,"s","0")).isInstanceOf(ResponseStatusException.class);
    }
    @Test void presupuestoYLimpiezaDeSesionSonAcotados() {
        var store=new LegacyPreviewStore(Clock.fixed(AHORA,ZoneOffset.UTC),8,1024);
        var a=store.referenciar(1,"s","0",fila(90),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA);
        assertThatThrownBy(()->store.referenciar(1,"s","0",fila(90),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA)).isInstanceOf(ResponseStatusException.class);
        store.alCambiarContexto(new com.ffdl.webjudicial.auth.service.VistaPreviaService.ContextoCambiado("s"));
        assertThatThrownBy(()->store.procedencia(1,a,"s","0")).isInstanceOf(ResponseStatusException.class);
        assertThat(store.referenciar(1,"s","nuevo",fila(90),com.ffdl.webjudicial.demandados.service.CalculoFinanciero.VERSION_ASIGNACION_CARTERA)).isNotNull();
    }
}
