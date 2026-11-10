package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.casos.service.*;
import com.ffdl.webjudicial.estados.repository.EstadoRepository;
import com.ffdl.webjudicial.oficiales.repository.OficialRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.tiposgarantia.repository.TipoGarantiaRepository;
import com.ffdl.webjudicial.tiposjuicio.repository.TipoJuicioRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CasoServiceTests {
    final CasoRepository repository = mock(CasoRepository.class);
    final SucursalRepository sucursales = mock(SucursalRepository.class);
    final AccesoExpedientes acceso = mock(AccesoExpedientes.class);
    final RelacionesExpediente relaciones = mock(RelacionesExpediente.class);
    final AuditoriaService auditoria = mock(AuditoriaService.class);
    final CasoService service = new CasoService(repository, sucursales, mock(TipoGarantiaRepository.class),
            mock(OficialRepository.class), mock(TipoJuicioRepository.class), mock(EstadoRepository.class),
            acceso, relaciones, auditoria, mock(com.ffdl.webjudicial.grupos.repository.GrupoRepository.class),
            mock(com.ffdl.webjudicial.juzgados.repository.JuzgadoRepository.class),
            mock(com.ffdl.webjudicial.correlativos.service.CorrelativoService.class));
    final AccesoExpedientes.Alcance admin = new AccesoExpedientes.Alcance(7, null, true, true);
    Caso caso;

    @BeforeEach
    void preparar() {
        Sucursal origen = new Sucursal("S1", "Origen"), destino = new Sucursal("S2", "Destino");
        ReflectionTestUtils.setField(origen, "id", 1);
        ReflectionTestUtils.setField(destino, "id", 2);
        caso = new Caso(origen, 1, LocalDate.of(2026, 1, 1));
        caso.setDemandaPresentada(false);
        ReflectionTestUtils.setField(caso, "version", 0L);
        ReflectionTestUtils.setField(caso, "id", 10);
        when(acceso.escritura()).thenReturn(admin);
        when(relaciones.caso(10, admin)).thenReturn(caso);
        when(sucursales.findById(2)).thenReturn(Optional.of(destino));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    CasoDto dto(int correlativo, String expediente) {
        return new CasoDto(null, 2, correlativo, null, null, null, LocalDate.of(2026, 1, 1), null,
                expediente, null, null, null, null, false, false, false, false, false, false, false, false, null, 0L);
    }

    @Test
    void trasladoNoRenumeraNiCambiaExpediente() {
        for (CasoDto dto : new CasoDto[]{dto(2, null), dto(1, "CAMBIO")}) {
            assertThatThrownBy(() -> service.actualizar(10, dto)).isInstanceOf(ResponseStatusException.class);
        }
        assertThat(caso.getSucursal().getId()).isEqualTo(1);
        verifyNoInteractions(auditoria);
        verify(repository, never()).save(any());
    }

    @Test
    void duplicadoEnDestinoSeRechazaAntesDeModificar() {
        when(repository.existsBySucursalIdAndCorrelativoAndIdNot(2, 1, 10)).thenReturn(true);
        assertThatThrownBy(() -> service.actualizar(10, dto(1, null))).isInstanceOf(ResponseStatusException.class);
        assertThat(caso.getSucursal().getId()).isEqualTo(1);
        verifyNoInteractions(auditoria);
    }

    @Test
    void trasladoAuditaActorOrigenYDestino() {
        var resultado = service.actualizar(10, dto(1, null));
        assertThat(resultado.sucursalId()).isEqualTo(2);
        assertThat(resultado.correlativo()).isEqualTo(1);
        verify(auditoria).crear(argThat(a -> a.usuarioId().equals(7) && a.tabla().equals("casos")
                && a.valorAnterior().get("sucursalId").equals(1) && a.valorNuevo().get("sucursalId").equals(2)));
    }

    @Test
    void creacionAuditaActorAutenticadoYValoresNulos() {
        when(repository.save(any())).thenAnswer(i -> {
            Caso nuevo = i.getArgument(0);
            ReflectionTestUtils.setField(nuevo, "id", 20);
            return nuevo;
        });
        service.crear(dto(1, null));
        verify(auditoria).crear(argThat(a -> a.usuarioId().equals(7) && a.accion().equals("CREAR")
                && a.registroId().equals(20) && a.valorAnterior() == null
                && a.valorNuevo().containsKey("estadoId") && a.valorNuevo().get("estadoId") == null));
    }

    @Test
    void modificacionAuditaValoresAnterioresYNuevosSinTraslado() {
        caso.setSucursal(sucursales.findById(2).orElseThrow());
        service.actualizar(10, dto(1, "EXP-EDITADO"));
        verify(auditoria).crear(argThat(a -> a.usuarioId().equals(7) && a.accion().equals("MODIFICAR")
                && a.valorAnterior().get("correlativo").equals(1)
                && a.valorAnterior().get("noExpediente") == null
                && a.valorNuevo().get("correlativo").equals(1)
                && a.valorNuevo().get("noExpediente").equals("EXP-EDITADO")));
    }

    @Test
    void mismoContenidoNoGeneraAuditoriaDeModificacion() {
        caso.setSucursal(sucursales.findById(2).orElseThrow());
        service.actualizar(10, dto(1, null));
        verifyNoInteractions(auditoria);
    }
}
