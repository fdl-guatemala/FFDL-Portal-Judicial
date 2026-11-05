package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class UltimoAdminServiceTests {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void validacionUsaRolPersistidoSinIdFijoYRechazaAntesDeAuditar(boolean desactivar) {
        var usuarios = mock(UsuarioRepository.class);
        var roles = mock(RolRepository.class);
        var acceso = mock(AccesoExpedientes.class);
        var auditoria = mock(AuditoriaService.class);
        var encoder = mock(PasswordEncoder.class);
        var admin = new Rol("Admin");
        var asistente = new Rol("Asistente");
        ReflectionTestUtils.setField(admin, "id", 83);
        ReflectionTestUtils.setField(asistente, "id", 92);
        var destino = new Usuario("Admin", "admin@example.test", "hash-no-exponer", admin, null);
        ReflectionTestUtils.setField(destino, "version", 0L);
        when(roles.bloquearAdmin()).thenReturn(Optional.of(admin));
        when(acceso.administracion()).thenReturn(new AccesoExpedientes.Alcance(7, null, true, true));
        when(usuarios.bloquearPorId(7)).thenReturn(Optional.of(destino));
        when(roles.findById(desactivar ? 83 : 92)).thenReturn(Optional.of(desactivar ? admin : asistente));
        when(usuarios.countByRolNombreAndActivoTrue("Admin")).thenReturn(1L);
        var servicio = new UsuarioService(usuarios, roles, mock(SucursalRepository.class), encoder, acceso, auditoria,
                mock(com.ffdl.webjudicial.auth.service.SesionService.class));
        var dto = new UsuarioDto(null, "Admin", destino.getCorreo(), "Solo-pruebas-123!", desactivar ? 83 : 92,
                null, !desactivar, null, 0L);
        assertThatThrownBy(() -> servicio.actualizar(7, dto)).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        var orden = inOrder(roles, acceso, usuarios);
        orden.verify(roles).bloquearAdmin();
        orden.verify(acceso).administracion();
        orden.verify(usuarios).bloquearPorId(7);
        verifyNoInteractions(auditoria, encoder);
        verify(usuarios, never()).save(any());
        assertThat(destino.isActivo()).isTrue();
        assertThat(destino.getRol()).isSameAs(admin);
    }
}
