package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.dto.LoginRequest;
import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.*;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class SesionConcurrenciaTests {
    static final String PASSWORD = "Solo-pruebas-123!";
    static final String HASH = new BCryptPasswordEncoder().encode(PASSWORD);
    @Autowired AuthService auth;
    @Autowired SesionService sesiones;

    @Autowired UsuarioRepository usuarios;
    @Autowired UsuarioService administracion;
    @Autowired RolRepository roles;
    @Autowired PlatformTransactionManager manager;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    TransactionTemplate tx;
    ExecutorService workers;
    int admin, usuario;
    String correo;

    @BeforeEach void preparar() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        tx = new TransactionTemplate(manager);
        workers = Executors.newFixedThreadPool(2);
        tx.executeWithoutResult(status -> {
            var rol = roles.findByNombre("Admin").orElseThrow();
            admin = usuarios.saveAndFlush(new Usuario("Admin", UUID.randomUUID()+"@example.test", HASH, rol, null)).getId();
            correo = UUID.randomUUID()+"@example.test";
            usuario = usuarios.saveAndFlush(new Usuario("Sesion", correo, HASH, roles.findByNombre("Auditoria").orElseThrow(), null)).getId();
        });
    }
    @AfterEach void limpiar() throws Exception {
        workers.shutdownNow();
        assertThat(workers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        tx.executeWithoutResult(status -> {
            jdbc.update("delete from auditoria where usuario_id=?", admin);
            usuarios.deleteById(usuario); usuarios.deleteById(admin);
        });
    }
    private org.springframework.mock.web.MockHttpSession login() {
        var request=new org.springframework.mock.web.MockHttpServletRequest();
        auth.login(new LoginRequest(correo,PASSWORD,true),request,new org.springframework.mock.web.MockHttpServletResponse());
        return (org.springframework.mock.web.MockHttpSession)request.getSession(false);
    }
    private void cambiar(boolean desactivar) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(""+admin, null, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            var u = usuarios.findById(usuario).orElseThrow();
            administracion.actualizar(usuario, new UsuarioDto(null, u.getNombre(), u.getCorreo(),
                    desactivar ? PASSWORD : "Otra-clave-segura-123!", u.getRol().getId(), null, !desactivar, null, u.getVersion()));
        } finally { SecurityContextHolder.clearContext(); }
    }
    private static void esperar(CountDownLatch latch) {
        try { if (!latch.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Timeout de prueba"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
    }

    @Test void dosLogoutsConcurrentesSonIdempotentesYNoResucitanSesion() throws Exception {
        var session = login();
        var start = new CountDownLatch(1);
        Callable<Void> logout = () -> { esperar(start); sesiones.invalidar(session); return null; };
        var a = workers.submit(logout); var b = workers.submit(logout); start.countDown();
        a.get(20, TimeUnit.SECONDS); b.get(20, TimeUnit.SECONDS);
        assertThatThrownBy(() -> sesiones.validar(session)).isInstanceOf(AuthenticationException.class);
        assertThat(session.isInvalid()).isTrue();
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void loginEsperaCambioDeEstadoOCredencialYNoCreaSesionObsoleta(boolean desactivar) throws Exception {
        var bloqueado = new CountDownLatch(1); var continuar = new CountDownLatch(1);
        var cambio = workers.submit(() -> tx.executeWithoutResult(status -> {
            roles.bloquearAdmin(); sesiones.coordinar(usuario); usuarios.bloquearPorId(usuario); bloqueado.countDown(); esperar(continuar); cambiar(desactivar);
        }));
        esperar(bloqueado);
        var entrada = workers.submit(this::login);
        try { assertThatThrownBy(() -> entrada.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class); }
        finally { continuar.countDown(); }
        cambio.get(20, TimeUnit.SECONDS);
        assertThatThrownBy(() -> entrada.get(20, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(AuthenticationException.class);

    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void cambioPosteriorALoginRevocaInclusoSesionRecienCreada(boolean desactivar) throws Exception {
        var creada = new CountDownLatch(1); var continuar = new CountDownLatch(1);
        var entrada = workers.submit(() -> tx.execute(status -> {
            var sesion = login(); creada.countDown(); esperar(continuar); return sesion;
        }));
        esperar(creada);
        var cambio = workers.submit(() -> tx.executeWithoutResult(status -> cambiar(desactivar)));
        try { assertThatThrownBy(() -> cambio.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class); }
        finally { continuar.countDown(); }
        var session = entrada.get(20, TimeUnit.SECONDS); cambio.get(20, TimeUnit.SECONDS);
        assertThatThrownBy(() -> sesiones.validar(session)).isInstanceOf(AuthenticationException.class);
    }
}
