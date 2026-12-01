package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.actuaciones.entity.Actuacion;
import com.ffdl.webjudicial.actuaciones.repository.ActuacionRepository;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ActuacionServiceTests {
    final ActuacionRepository repository = mock(ActuacionRepository.class);
    final AccesoExpedientes acceso = mock(AccesoExpedientes.class);
    final RelacionesExpediente relaciones = mock(RelacionesExpediente.class);
    final AuditoriaService auditoria = mock(AuditoriaService.class);
    final ActuacionService service = new ActuacionService(repository, acceso, relaciones, auditoria);
    final AccesoExpedientes.Alcance alcance = new AccesoExpedientes.Alcance(7, 1, false, false);
    final LocalDate fecha = LocalDate.of(2026, 1, 1);

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 20)
    void creaEnExpedienteUsandoActorAutenticadoYAudita(Integer demandadoId) {
        when(acceso.escritura()).thenReturn(alcance);
        when(repository.save(any())).thenAnswer(i -> {
            Actuacion a = i.getArgument(0);
            ReflectionTestUtils.setField(a, "id", 30);
            return a;
        });
        var dto = service.crear(new ActuacionDto(null, 10, demandadoId, fecha, "Prueba", 999, 0L));
        assertThat(dto.usuarioId()).isEqualTo(7);
        assertThat(dto.demandadoId()).isNull();
        verify(relaciones, never()).demandado(any(), any(), any());
        verify(auditoria).crear(argThat(a -> a.usuarioId().equals(7) && a.accion().equals("CREAR")
                && a.valorAnterior() == null && a.valorNuevo().containsKey("demandadoId")));
    }

    @Test
    void edicionPreservaAutorVinculoHistoricoYAuditaAmbosValores() {
        when(acceso.escritura()).thenReturn(alcance);
        Actuacion anterior = new Actuacion(10, 21, fecha, "Anterior", 8);
        ReflectionTestUtils.setField(anterior, "id", 30);
        ReflectionTestUtils.setField(anterior, "version", 0L);
        when(repository.buscarVisible(30, false, 1)).thenReturn(Optional.of(anterior));
        var dto = service.actualizar(30, new ActuacionDto(null, 10, 20, fecha, "Nueva", 999, 0L));
        assertThat(dto.usuarioId()).isEqualTo(8);
        assertThat(dto.demandadoId()).isEqualTo(21);
        verify(relaciones).protegerDemandados(21);
        verify(auditoria).crear(argThat(a -> a.usuarioId().equals(7) && a.accion().equals("MODIFICAR")
                && a.valorAnterior().get("demandadoId").equals(21)
                && a.valorAnterior().get("descripcion").equals("Anterior")
                && a.valorNuevo().get("demandadoId").equals(21)));
    }

    @Test
    void expedienteNoAutorizadoNoGuardaNiAudita() {
        when(acceso.escritura()).thenReturn(alcance);
        doThrow(new AccessDeniedException("Caso distinto")).when(relaciones).caso(10, alcance);
        assertThatThrownBy(() -> service.crear(new ActuacionDto(null, 10, 20, fecha, "Prueba", null, 0L)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(repository, auditoria);
    }

    @Test
    void edicionNoReasignaElExpediente() {
        when(acceso.escritura()).thenReturn(alcance);
        Actuacion anterior = new Actuacion(10, null, fecha, "Original", 8);
        when(repository.buscarVisible(30, false, 1)).thenReturn(Optional.of(anterior));
        assertThatThrownBy(() -> service.actualizar(30,
                new ActuacionDto(null, 11, null, fecha, "No guardar", null, 0L)))
                .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(409));
        assertThat(anterior.getDescripcion()).isEqualTo("Original");
        verify(repository, never()).save(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    void historialResuelveCasoDesdeDemandadoVisible() {
        when(acceso.lectura()).thenReturn(alcance);
        when(relaciones.demandado(20, alcance)).thenReturn(new Demandado(10, "Prueba"));
        when(repository.historialDemandado(false, 1, 10, 20)).thenReturn(List.of());
        assertThat(service.historialDemandado(null, 20)).isEmpty();
        verify(repository).historialDemandado(false, 1, 10, 20);
    }

    @Test
    void noPermiteEliminar() {
        assertThatThrownBy(() -> service.eliminar(30)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(repository, auditoria);
    }
}
