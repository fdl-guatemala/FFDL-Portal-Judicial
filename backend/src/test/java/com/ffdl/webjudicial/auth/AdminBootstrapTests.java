package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.config.AdminBootstrap;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import jakarta.validation.Validation;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminBootstrapTests {
    @Test
    void deshabilitadoPorDefecto() {
        new ApplicationContextRunner().withUserConfiguration(AdminBootstrap.class)
                .run(context -> assertThat(context).doesNotHaveBean(AdminBootstrap.class));
    }

    @Test
    void creaUnaVezSinSobrescribirPasswordYUsaBcrypt() {
        var usuarios = mock(UsuarioRepository.class);
        var roles = mock(RolRepository.class);
        var encoder = new BCryptPasswordEncoder();
        when(roles.findByNombre("Admin")).thenReturn(Optional.of(new Rol("Admin")));
        when(usuarios.findByCorreo("bootstrap@example.test")).thenReturn(Optional.empty());
        when(usuarios.save(any())).thenAnswer(invocation -> {
            Usuario usuario = invocation.getArgument(0);
            assertThat(encoder.matches("Solo-pruebas-123!", usuario.getContrasenaHash())).isTrue();
            when(usuarios.findByCorreo("bootstrap@example.test")).thenReturn(Optional.of(usuario));
            return usuario;
        });
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var bootstrap = new AdminBootstrap(usuarios, roles, encoder, factory.getValidator(),
                    "Administrador", "bootstrap@example.test", "Solo-pruebas-123!");
            bootstrap.run(new DefaultApplicationArguments());
            bootstrap.run(new DefaultApplicationArguments());
            verify(usuarios, times(1)).save(any());
        }
    }

    @Test
    void correoExistenteNoCompatibleNoSeModifica() {
        var usuarios = mock(UsuarioRepository.class);
        var roles = mock(RolRepository.class);
        var encoder = new BCryptPasswordEncoder();
        when(usuarios.findByCorreo("bootstrap@example.test")).thenReturn(Optional.of(
                new Usuario("Anterior", "bootstrap@example.test", "formato-anterior", new Rol("Admin"), null)));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var bootstrap = new AdminBootstrap(usuarios, roles, encoder, factory.getValidator(),
                    "Administrador", "bootstrap@example.test", "Solo-pruebas-123!");
            assertThatIllegalStateException().isThrownBy(() -> bootstrap.run(new DefaultApplicationArguments()));
            verify(usuarios, never()).save(any());
        }
    }

    @Test
    void habilitadoSinCredencialesFallaSinCrearUsuario() {
        var usuarios = mock(UsuarioRepository.class);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var bootstrap = new AdminBootstrap(usuarios, mock(RolRepository.class), new BCryptPasswordEncoder(),
                    factory.getValidator(), "", "", "");
            assertThatIllegalStateException().isThrownBy(() -> bootstrap.run(new DefaultApplicationArguments()));
            verifyNoInteractions(usuarios);
        }
    }
}
