package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.reportes.dto.LimitesReportes;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExportacionReportesTests {
    @Test
    void impideLaEntregaSiFallaElRegistroDeAuditoria() throws Exception {
        var reportes = mock(ReporteService.class);
        var auditoria = mock(AuditoriaExportaciones.class);
        var limites = new LimitesReportes(10, 10, 100, 8192, 1, 30, 8192);
        var servicio = new ExportacionReportes(reportes, auditoria, limites);
        var lectura = new AccesoExpedientes.Lectura(new AccesoExpedientes.Alcance(5, null, true, false), "Auditoria");
        when(reportes.autorizarExportacion()).thenReturn(lectura);
        when(reportes.autorizarEntrega(isNull())).thenReturn(lectura);
        var archivo = new LibroExcel.Archivo(8192, new LimitesExportacion(limites));
        archivo.write(1);
        when(reportes.generar(anyList(), any())).thenReturn(new ReporteService.LibroGenerado(archivo, List.of(1)));
        when(auditoria.registrar(any(), anyList(), eq(1), eq(1), eq(AuditoriaExportaciones.Resultado.GENERADO)))
                .thenThrow(IllegalStateException.class).thenReturn(7L);
        var solicitud = JsonMapper.builder().build().readTree("""
                {"hojas":[{"modo":"consolidada","entidad":"grupos","columnas":["expediente.correlativo"]}]}
                """);
        var entrega = mock(ExportacionReportes.Entrega.class);
        assertThatThrownBy(() -> servicio.exportar(solicitud, entrega))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(503));
        verifyNoInteractions(entrega);
        var salida = new ByteArrayOutputStream();
        servicio.exportar(solicitud, bytes -> salida);
        assertThat(salida.toByteArray()).containsExactly((byte) 1);
        verify(auditoria).registrarEntrega(any(), eq(7L), eq(AuditoriaExportaciones.Entrega.ENTREGAR_REPORTE));
    }

    @Test
    void rechazaCambioDeAlcanceAntesDeAbrirLaEntrega() throws Exception {
        var reportes = mock(ReporteService.class);
        var auditoria = mock(AuditoriaExportaciones.class);
        var limites = new LimitesReportes(10, 10, 100, 8192, 1, 30, 8192);
        var servicio = new ExportacionReportes(reportes, auditoria, limites);
        var anterior = new AccesoExpedientes.Lectura(new AccesoExpedientes.Alcance(5, 1, false, false), "Asistente");
        var actual = new AccesoExpedientes.Lectura(new AccesoExpedientes.Alcance(5, 2, false, false), "Asistente");
        when(reportes.autorizarExportacion()).thenReturn(anterior);
        when(reportes.autorizarEntrega(isNull())).thenReturn(actual);
        var archivo = new LibroExcel.Archivo(8192, new LimitesExportacion(limites));
        archivo.write(1);
        when(reportes.generar(anyList(), eq(anterior))).thenReturn(new ReporteService.LibroGenerado(archivo, List.of(1)));
        when(auditoria.registrar(any(), anyList(), eq(1), eq(1), eq(AuditoriaExportaciones.Resultado.GENERADO)))
                .thenReturn(7L);
        var solicitud = JsonMapper.builder().build().readTree("""
                {"hojas":[{"modo":"consolidada","entidad":"grupos","columnas":["expediente.correlativo"]}]}
                """);
        var entrega = mock(ExportacionReportes.Entrega.class);
        assertThatThrownBy(() -> servicio.exportar(solicitud, entrega))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(entrega);
        verify(auditoria).registrarEntrega(new AuditoriaExportaciones.Actor(5, "Asistente", 1), 7,
                AuditoriaExportaciones.Entrega.DENEGAR_ENTREGA);
    }

    @Test
    void limitaConcurrenciaYLiberaElCupoAlInterrumpirseLaEntrega() throws Exception {
        var reportes = mock(ReporteService.class);
        var auditoria = mock(AuditoriaExportaciones.class);
        var limites = new LimitesReportes(10, 10, 100, 8192, 1, 30, 8192);
        var servicio = new ExportacionReportes(reportes, auditoria, limites);
        var actor = new AccesoExpedientes.Lectura(new AccesoExpedientes.Alcance(5, 1, false, false), "Asistente");
        var otroActor = new AccesoExpedientes.Lectura(new AccesoExpedientes.Alcance(6, 1, false, false), "Asistente");
        var solicitud = JsonMapper.builder().build().readTree("""
                {"hojas":[{"modo":"consolidada","entidad":"grupos","columnas":["expediente.correlativo"]}]}
                """);
        when(reportes.autorizarExportacion()).thenReturn(actor, actor, otroActor, actor);
        when(reportes.autorizarEntrega(isNull())).thenReturn(actor);
        var archivo = new LibroExcel.Archivo(8192, new LimitesExportacion(limites));
        archivo.write(1);
        when(reportes.generar(anyList(), any())).thenReturn(new ReporteService.LibroGenerado(archivo, List.of(1)));
        var enEntrega = new CountDownLatch(1);
        var continuar = new CountDownLatch(1);
        try (var ejecutor = Executors.newSingleThreadExecutor()) {
            var primero = ejecutor.submit(() -> assertThatThrownBy(() -> servicio.exportar(solicitud, bytes -> {
                enEntrega.countDown();
                try {
                    if (!continuar.await(5, TimeUnit.SECONDS)) throw new AssertionError("Entrega no liberada");
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
                throw new IOException("cliente desconectado");
            })).isInstanceOf(IOException.class));
            try {
                assertThat(enEntrega.await(5, TimeUnit.SECONDS)).isTrue();
                for (int i = 0; i < 2; i++) {
                    assertThatThrownBy(() -> servicio.exportar(solicitud, bytes -> new ByteArrayOutputStream()))
                            .isInstanceOfSatisfying(ResponseStatusException.class,
                                    error -> assertThat(error.getStatusCode().value()).isEqualTo(429));
                }
            } finally {
                continuar.countDown();
            }
            primero.get(5, TimeUnit.SECONDS);
        }
        var salida = new ByteArrayOutputStream();
        servicio.exportar(solicitud, bytes -> salida);
        assertThat(salida.toByteArray()).containsExactly((byte) 1);
        verify(auditoria, times(2)).registrar(any(), anyList(), eq(1), eq(1),
                eq(AuditoriaExportaciones.Resultado.GENERADO));
        verify(auditoria).registrarEntrega(any(), anyLong(), eq(AuditoriaExportaciones.Entrega.FALLAR_ENTREGA));
        verify(auditoria, times(2)).registrar(any(), anyList(), isNull(), isNull(),
                eq(AuditoriaExportaciones.Resultado.RECHAZADO));
        verify(auditoria, times(2)).registrar(any(),
                eq(List.of(new AuditoriaExportaciones.Hoja("grupos", null, "consolidada", List.of("expedientes")))),
                isNull(), isNull(), eq(AuditoriaExportaciones.Resultado.RECHAZADO));
    }
}
