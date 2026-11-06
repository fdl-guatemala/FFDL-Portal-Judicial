package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.roles.dto.RolDto;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.roles.service.RolService;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Fixtures persistidas y conexiones independientes, exclusivamente en Testcontainers. */
@SpringBootTest
class UltimoAdminTests {
    @Autowired UsuarioService servicio;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired RolService catalogoRoles;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    @MockitoSpyBean AuditoriaService auditoria;
    private TransactionTemplate tx;
    private int a, b, adminRol, otroRol;
    private final String marca = UUID.randomUUID().toString();

    @BeforeEach
    void preparar() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        tx = new TransactionTemplate(manager);
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isZero();
        tx.executeWithoutResult(status -> {
            adminRol = roles.findByNombre("Admin").orElseThrow().getId();
            otroRol = roles.findByNombre("Asistente").orElseThrow().getId();
            a = crear(true);
        });
    }

    private int crear(boolean admin) {
        return usuarios.saveAndFlush(new Usuario("Prueba", UUID.randomUUID() + "@example.test", "sin-login",
                roles.findById(admin ? adminRol : otroRol).orElseThrow(), null)).getId();
    }

    private void segundo(boolean admin) { b = tx.execute(status -> crear(admin)); }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
        // Solo nuestras fixtures en la BD temporal; ninguna base existente se utiliza.
        tx.executeWithoutResult(status -> {
            jdbc.update("delete from auditoria where usuario_id in (?,?)", a, b);
            jdbc.update("delete from usuarios where id in (?,?)", a, b);
        });
    }

    private void autenticar(int actor) {
        var contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("" + actor, null, List.of()));
        SecurityContextHolder.setContext(contexto);
    }

    private UsuarioDto entrada(int id, boolean activo, boolean admin) {
        return tx.execute(status -> {
            var usuario = usuarios.findById(id).orElseThrow();
            return new UsuarioDto(null, usuario.getNombre(), usuario.getCorreo(), "Solo-pruebas-123!",
                    admin ? adminRol : otroRol, null, activo, null, usuario.getVersion());
        });
    }

    private long eventos() { return jdbc.queryForObject("select count(*) from auditoria where usuario_id in (?,?)", Long.class, a, b); }

    @ParameterizedTest
    @ValueSource(strings = {"desactivar", "rol", "ambos"})
    void ultimoAdminNoPuedePerderSuCondicion(String cambio) {
        autenticar(a);
        var dto = entrada(a, cambio.equals("rol"), cambio.equals("desactivar"));
        assertThatThrownBy(() -> servicio.actualizar(a, dto)).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
        assertThat(eventos()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void conOtroAdminPermiteCambioPropioYAudita(boolean desactivar) {
        segundo(true);
        autenticar(a);
        servicio.actualizar(a, entrada(a, !desactivar, desactivar));
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
        assertThat(eventos()).isEqualTo(1);
        var evento = jdbc.queryForMap("select usuario_id, valor_anterior::text anterior, valor_nuevo::text nuevo from auditoria where usuario_id=?", a);
        assertThat(evento.get("usuario_id")).isEqualTo(a);
        assertThat(evento.get("anterior").toString()).contains("\"activo\": true", "\"rolId\": " + adminRol);
        assertThat(evento.get("nuevo").toString()).contains(desactivar ? "\"activo\": false" : "\"rolId\": " + otroRol);
        assertThat(evento.toString()).doesNotContain("Solo-pruebas-123!", "sin-login", "contrasena", "hash");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void adminPuedeModificarOtroAdminSiPermaneceUno(boolean desactivar) {
        segundo(true);
        autenticar(a);
        servicio.actualizar(b, entrada(b, !desactivar, desactivar));
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
        assertThat(eventos()).isEqualTo(1);
    }

    @Test
    void adminInactivoNoCuentaComoAlternativa() {
        segundo(true);
        tx.executeWithoutResult(status -> jdbc.update("update usuarios set activo=false where id=?", b));
        autenticar(a);
        assertThatThrownBy(() -> servicio.actualizar(a, entrada(a, false, true))).isInstanceOf(ResponseStatusException.class);
        assertThat(eventos()).isZero();
    }

    @Test
    void autoeliminacionSeConservaAunqueExistaOtroAdmin() {
        segundo(true);
        autenticar(a);
        assertThatThrownBy(() -> servicio.eliminar(a, 0L)).isInstanceOf(AccessDeniedException.class);
        assertThat(usuarios.existsById(a)).isTrue();
        assertThat(eventos()).isZero();
    }

    @Test
    void usuarioNoAdminConservaEdicionYDesactivacion() {
        segundo(false);
        autenticar(a);
        servicio.actualizar(b, entrada(b, false, false));
        assertThat(usuarios.findById(b).orElseThrow().isActivo()).isFalse();
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
        assertThat(eventos()).isEqualTo(1);
    }

    @Test
    void ultimoAdminPuedeEditarSuPerfilSinPerderRolNiEstado() {
        autenticar(a);
        servicio.actualizar(a, entrada(a, true, true));
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
        assertThat(eventos()).isEqualTo(1);
    }

    @Test
    void adminPuedeEliminarOtroAdminSinEliminarse() {
        segundo(true);
        autenticar(a);
        servicio.eliminar(b, 0L);
        assertThat(usuarios.existsById(b)).isFalse();
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
        assertThat(eventos()).isEqualTo(1);
    }

    @Test
    void renombrarAdminNoPuedeEliminarSuAlcance() {
        autenticar(a);
        assertThatThrownBy(() -> catalogoRoles.actualizar(adminRol, new RolDto(null, marca)))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void falloDeAuditoriaOErrorPosteriorRevierteTodo(boolean fallaAuditoria) {
        segundo(true);
        autenticar(a);
        var dto = entrada(a, false, true);
        if (fallaAuditoria) {
            AuditoriaService spy = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoria);
            doAnswer(invocacion -> { invocacion.callRealMethod(); throw new IllegalStateException("Auditoria fallida"); })
                    .when(spy).crear(any());
        }
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            servicio.actualizar(a, dto);
            usuarios.flush();
            throw new IllegalStateException("Error posterior");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(2);
        assertThat(eventos()).isZero();
    }

    private static void esperar(CountDownLatch latch) {
        try { assertThat(latch.await(15, TimeUnit.SECONDS)).isTrue(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
    }

    @ParameterizedTest
    @ValueSource(strings = {"estado-estado", "rol-rol", "estado-rol", "rol-estado"})
    void operacionesConcurrentesConservanUnAdminYUnSoloEvento(String cambios) throws Exception {
        segundo(true);
        boolean estadoA = cambios.startsWith("estado"), estadoB = cambios.endsWith("estado");
        var dtoA = entrada(a, !estadoA, estadoA);
        var dtoB = entrada(b, !estadoB, estadoB);
        var primeraTerminada = new CountDownLatch(1);
        var permitirCommit = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        Future<?> primera = null;
        Future<?> segunda = null;
        try {
            primera = workers.submit(() -> {
                autenticar(a);
                try { tx.executeWithoutResult(status -> {
                    servicio.actualizar(a, dtoA);
                    primeraTerminada.countDown();
                    esperar(permitirCommit);
                }); } finally { SecurityContextHolder.clearContext(); }
            });
            esperar(primeraTerminada);
            segunda = workers.submit(() -> {
                autenticar(b);
                try {
                    assertThatThrownBy(() -> servicio.actualizar(b, dtoB))
                            .isInstanceOfSatisfying(ResponseStatusException.class,
                                    e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
                } finally { SecurityContextHolder.clearContext(); }
            });
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            boolean bloqueoObservado = false;
            while (System.nanoTime() < limite) {
                if (jdbc.queryForObject("select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock'", Integer.class) > 0) {
                    bloqueoObservado = true;
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(bloqueoObservado).as("La segunda conexion espera el bloqueo hasta el commit").isTrue();
            permitirCommit.countDown();
            primera.get(20, TimeUnit.SECONDS);
            segunda.get(20, TimeUnit.SECONDS);
            assertThat(usuarios.countByRolNombreAndActivoTrue("Admin")).isEqualTo(1);
            assertThat(eventos()).isEqualTo(1);
        } finally {
            permitirCommit.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        }
    }
}
