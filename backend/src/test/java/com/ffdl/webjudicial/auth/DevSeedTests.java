package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.dev.DevSeed;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.domain.Sort;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DevSeedTests {
    final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    final RolRepository roles = mock(RolRepository.class);
    final SucursalRepository sucursales = mock(SucursalRepository.class);
    final CasoRepository casos = mock(CasoRepository.class);
    final DemandadoRepository demandados = mock(DemandadoRepository.class);
    final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    final MockEnvironment env = new MockEnvironment();

    DevSeed seed(String password) {
        return new DevSeed(usuarios, roles, sucursales, casos, demandados, encoder, env, password);
    }

    @Test
    void inactivoSinDevInclusoConBanderaEncendida() {
        for (String perfil : List.of("default", "prod", "production")) {
            new ApplicationContextRunner().withUserConfiguration(DevSeed.class)
                    .withPropertyValues("spring.profiles.active=" + perfil, "app.dev.seed.enabled=true")
                    .run(context -> assertThat(context).doesNotHaveBean(DevSeed.class));
        }
        new ApplicationContextRunner().withUserConfiguration(DevSeed.class)
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> assertThat(context).doesNotHaveBean(DevSeed.class));
    }

    @Test
    void rechazaPerfilesMixtosYPasswordAusenteSinEscrituras() {
        env.setActiveProfiles("dev", "prod");
        assertThatIllegalStateException().isThrownBy(() -> seed("prueba").run(new DefaultApplicationArguments()));
        env.setActiveProfiles("dev");
        assertThatThrownBy(() -> seed("").run(new DefaultApplicationArguments())).isInstanceOf(RuntimeException.class);
        verifyNoInteractions(usuarios, roles, sucursales, casos, demandados);
    }

    @Test
    void creaTodosLosRolesDosSucursalesYDatosFicticiosSinSobrescribir() {
        env.setActiveProfiles("dev");
        List<String> nombres = List.of("Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
                "Jefe de operaciones", "Gerencia general", "Auditoria");
        List<Rol> catalogo = new ArrayList<>();
        for (int i = 0; i < nombres.size(); i++) {
            Rol rol = new Rol(nombres.get(i));
            ReflectionTestUtils.setField(rol, "id", i + 1);
            catalogo.add(rol);
        }
        Sucursal a = new Sucursal("DEV1", "Primera"), b = new Sucursal("DEV2", "Segunda");
        ReflectionTestUtils.setField(a, "id", 1);
        ReflectionTestUtils.setField(b, "id", 2);
        when(roles.findAll(any(Sort.class))).thenReturn(catalogo);
        when(sucursales.findAll(any(Sort.class))).thenReturn(List.of(a, b));
        Map<String, Usuario> creados = new HashMap<>();
        // Correo ya ocupado: no se modifica aunque tenga otra contraseña o rol.
        Usuario previo = new Usuario("Anterior", "dev.rol1.global@example.test", "hash-anterior", catalogo.get(1), b);
        creados.put(previo.getCorreo(), previo);
        when(usuarios.existsByCorreo(anyString())).thenAnswer(i -> creados.containsKey(i.getArgument(0)));
        when(usuarios.save(any())).thenAnswer(i -> {
            Usuario u = i.getArgument(0);
            assertThat(encoder.matches("Prueba-123!", u.getContrasenaHash())).isTrue();
            creados.put(u.getCorreo(), u);
            return u;
        });
        Map<Integer, List<Caso>> datos = new HashMap<>();
        when(casos.listarVisibles(eq(false), anyInt())).thenAnswer(i -> datos.getOrDefault(i.getArgument(1), List.of()));
        when(casos.existsBySucursalIdAndCorrelativo(anyInt(), eq(1))).thenReturn(true);
        when(casos.save(any())).thenAnswer(i -> {
            Caso c = i.getArgument(0);
            assertThat(c.getCorrelativo()).isEqualTo(2);
            ReflectionTestUtils.setField(c, "id", c.getSucursal().getId());
            datos.put(c.getSucursal().getId(), List.of(c));
            return c;
        });
        seed("Prueba-123!").run(new DefaultApplicationArguments());
        seed("Otra-password").run(new DefaultApplicationArguments());
        assertThat(creados).hasSize(11);
        assertThat(previo.getContrasenaHash()).isEqualTo("hash-anterior");
        assertThat(previo.getRol()).isEqualTo(catalogo.get(1));
        for (Rol rol : catalogo.subList(1, 5)) {
            assertThat(creados.values().stream().filter(u -> u != previo && u.getRol() == rol)
                    .map(Usuario::getSucursal)).containsExactlyInAnyOrder(a, b);
        }
        assertThat(creados.get("dev.rol6.global@example.test").getSucursal()).isNull();
        assertThat(creados.get("dev.rol7.global@example.test").getSucursal()).isNull();
        verify(usuarios, times(10)).save(any());
        verify(casos, times(2)).save(any());
        verify(demandados, times(2)).save(any());
    }

    @Test
    void catalogosInsuficientesNoCreanDatos() {
        env.setActiveProfiles("dev");
        assertThatIllegalStateException().isThrownBy(() -> seed("prueba").run(new DefaultApplicationArguments()));
        verifyNoInteractions(usuarios, casos, demandados);
    }
}
