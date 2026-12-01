package lab.legacy3d3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConexionConfig;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionService;
import java.io.ByteArrayOutputStream;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class LegacyRevocacionLab {
    private static final String API = "/api/legacy/preparaciones";
    private static final String AUTH = "/api/auth";
    private static final String SESION = "__Host-FFDL-SESSION";
    private static final String CSRF = "__Host-XSRF-TOKEN";
    private static final String CORREO = "uno@example.test";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration LIMITE = Duration.ofSeconds(15);
    private static final List<String> TABLAS = List.of("legacy_lote", "legacy_analisis",
            "legacy_operacion_origen", "legacy_incidencia", "legacy_revision", "legacy_evento");
    private final JdbcTemplate fixture;
    private final TransactionTemplate transaccionFixture;
    private final JdbcTemplate financiero;
    private final URI servidor;
    private final Path directorio;
    private final ThreadLocal<Control> solicitud = new ThreadLocal<>();
    private final AtomicReference<Control> siguiente = new AtomicReference<>();

    static void verificar(BeanFactory contexto, JdbcTemplate fixture, int puerto, Path directorio) throws Exception {
        new LegacyRevocacionLab(contexto, fixture, puerto, directorio).ejecutar();
    }

    private LegacyRevocacionLab(BeanFactory contexto, JdbcTemplate fixture, int puerto, Path directorio) {
        this.fixture = fixture;
        this.transaccionFixture = new TransactionTemplate(new JdbcTransactionManager(fixture.getDataSource()));
        this.financiero = new JdbcTemplate(contexto.getBean(LegacyPreparacionConexionConfig.FUENTE, DataSource.class));
        this.servidor = URI.create("http://127.0.0.1:" + puerto);
        this.directorio = directorio;
        instrumentar(contexto);
    }

    private void instrumentar(BeanFactory contexto) {
        var servicio = (Advised) contexto.getBean(LegacyPreparacionService.class);
        dentroDeLaTransaccion(servicio, invocacion -> {
            if (!invocacion.getMethod().getName().equals("guardarDesdeSesion")) return invocacion.proceed();
            Control control = siguiente.getAndSet(null);
            if (control == null) return invocacion.proceed();
            solicitud.set(control);
            try {
                return invocacion.proceed();
            } finally {
                solicitud.remove();
            }
        });
        var acceso = (Advised) contexto.getBean(LegacyPreparacionAcceso.class);
        dentroDeLaTransaccion(acceso, invocacion -> {
            Control control = solicitud.get();
            if (control == null || !invocacion.getMethod().getName().equals("exigirAdminParaConfirmar"))
                return invocacion.proceed();
            if (control.punto == Punto.ULTIMA_LECTURA) control.pausar();
            var resultado = invocacion.proceed();
            if (control.punto == Punto.ANTES_COMMIT) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                control.lote = financiero.queryForObject("""
                        select id from public.legacy_lote where propietario_id=? order by creado_en desc limit 1
                        """, UUID.class, invocacion.getArguments()[0]);
                control.fechas = fechas(financiero, control.lote);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void beforeCommit(boolean readOnly) { control.pausar(); }
                    @Override public void afterCommit() { control.confirmado.countDown(); }
                });
            }
            return resultado;
        });
    }

    private static void dentroDeLaTransaccion(Advised proxy, MethodInterceptor instrumentacion) {
        var asesores = proxy.getAdvisors();
        for (int indice = 0; indice < asesores.length; indice++) {
            if (asesores[indice].getAdvice() instanceof TransactionInterceptor) {
                proxy.addAdvice(indice + 1, instrumentacion);
                return;
            }
        }
        throw new AssertionError("El proxy de prueba carece de gestor transaccional");
    }

    private void ejecutar() throws Exception {
        int actor = fixture.queryForObject("SELECT id FROM public.usuarios WHERE correo=? AND activo", Integer.class, CORREO);
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(LIMITE).build()) {
            rechazoPrevio(http, actor);
            rechazoDuranteEspera(http, actor);
            rechazoEnUltimaLectura(http, actor);
            serializaRevocacionYLogout(http, actor);
        } finally {
            activar(actor, true);
        }
    }

    private void rechazoPrevio(HttpClient http, int actor) throws Exception {
        var sesion = iniciarSesion(http);
        String vista = vista(http, sesion, excel("ANTES"));
        var base = conteos();
        activar(actor, false);
        try {
            assertThat(guardar(http, sesion, vista).statusCode()).isEqualTo(401);
            assertThat(conteos()).isEqualTo(base);
            System.out.println("3E.3 control previo: revocación confirmada, POST 401, sin escrituras.");
        } finally {
            activar(actor, true);
        }
    }

    private void rechazoDuranteEspera(HttpClient http, int actor) throws Exception {
        var sesion = iniciarSesion(http);
        String vista = vista(http, sesion, excel("ESPERA"));
        var creado = guardar(http, sesion, vista);
        assertThat(creado.statusCode()).isEqualTo(201);
        UUID lote = UUID.fromString(doc(creado).path("loteId").asString());
        var base = conteos();
        var retencion = fechas(fixture, lote);
        try {
            var pendiente = transaccionFixture.execute(tx -> {
                fixture.queryForObject("SELECT id FROM public.legacy_lote WHERE id=? FOR UPDATE", UUID.class, lote);
                int bloqueador = fixture.queryForObject("SELECT pg_backend_pid()", Integer.class);
                var respuesta = http.sendAsync(peticion(API, sesion)
                        .POST(HttpRequest.BodyPublishers.ofString(cuerpo(vista))).build(),
                        HttpResponse.BodyHandlers.ofString());
                await().pollDelay(Duration.ZERO).pollInterval(Duration.ofMillis(25))
                        .pollInSameThread().atMost(Duration.ofSeconds(2)).until(() -> {
                            fixture.execute("SELECT pg_stat_clear_snapshot()");
                            return Boolean.TRUE.equals(fixture.queryForObject("""
                                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                        WHERE usename='legacy_writer' AND wait_event_type='Lock'
                                          AND ?=ANY(pg_blocking_pids(pid)))
                                    """, Boolean.class, bloqueador));
                        });
                activar(actor, false);
                assertThat(respuesta).isNotDone();
                assertThat(fixture.queryForObject("SELECT activo FROM public.usuarios WHERE id=?", Boolean.class, actor))
                        .isFalse();
                return respuesta;
            });
            assertThat(pendiente.get(LIMITE.toSeconds(), TimeUnit.SECONDS).statusCode()).isEqualTo(401);
            assertThat(conteos()).isEqualTo(base);
            assertThat(fechas(fixture, lote)).isEqualTo(retencion);
            System.out.println("3E.3 control durante espera: bloqueo observado, revocación confirmada, POST 401.");
        } finally {
            activar(actor, true);
        }
    }

    private void rechazoEnUltimaLectura(HttpClient http, int actor) throws Exception {
        var sesion = iniciarSesion(http);
        String vista = vista(http, sesion, excel("ULTIMA"));
        var base = conteos();
        try (var control = preparar(Punto.ULTIMA_LECTURA)) {
            var pendiente = guardarAsync(http, sesion, vista);
            esperar(control.listo);
            activar(actor, false);
            control.liberar.countDown();
            int codigo = pendiente.get(LIMITE.toSeconds(), TimeUnit.SECONDS).statusCode();
            assertThat(codigo).isIn(401, 403);
            assertThat(conteos()).isEqualTo(base);
            System.out.printf("AT7 revocación antes del cerco: POST %d, rollback de seis tablas.%n", codigo);
        } finally {
            activar(actor, true);
        }
    }

    private void serializaRevocacionYLogout(HttpClient http, int actor) throws Exception {
        var sesion = iniciarSesion(http);
        byte[] archivo = excel("POLITICA-A");
        String vista = vista(http, sesion, archivo);
        var base = conteos();
        long traza = fixture.queryForObject("SELECT coalesce(max(id),0) FROM legacy_test.escrituras", Long.class);
        try (var control = preparar(Punto.ANTES_COMMIT)) {
            var pendiente = guardarAsync(http, sesion, vista);
            esperar(control.listo);
            UUID lote = control.lote;
            assertThat(conteos()).isEqualTo(base);
            System.out.println("3E.3 orden 1: última lectura JPA superada; barrera antes del COMMIT JDBC.");

            var revocacion = CompletableFuture.runAsync(() -> activar(actor, false, "10s"));
            await().atMost(LIMITE).until(() -> Boolean.TRUE.equals(fixture.queryForObject("""
                    select exists(select from pg_stat_activity where datname=current_database()
                        and wait_event_type='Lock' and query like 'UPDATE public.usuarios SET activo=%'
                        and cardinality(pg_blocking_pids(pid))>0)
                    """, Boolean.class)));
            var logout = http.sendAsync(peticion(AUTH + "/logout", sesion)
                    .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(fixture.queryForObject("SELECT activo FROM public.usuarios WHERE id=?", Boolean.class, actor)).isTrue();
            assertThat(conteos()).isEqualTo(base);
            assertThat(control.confirmado.getCount()).isOne();
            assertThat(pendiente).isNotDone();
            assertThat(revocacion).isNotDone();
            assertThatThrownBy(() -> logout.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            System.out.println("AT7 desactivación esperando bloqueo del usuario con lote aún invisible.");

            control.liberar.countDown();
            esperar(control.confirmado);
            var respuesta = pendiente.get(LIMITE.toSeconds(), TimeUnit.SECONDS);
            assertThat(respuesta.statusCode()).isEqualTo(201);
            assertThat(doc(respuesta).path("loteId").asString()).isEqualTo(lote.toString());
            revocacion.get(LIMITE.toSeconds(), TimeUnit.SECONDS);
            assertThat(logout.get(LIMITE.toSeconds(), TimeUnit.SECONDS).statusCode()).isEqualTo(204);
            assertThat(fixture.queryForObject("SELECT activo FROM public.usuarios WHERE id=?", Boolean.class, actor)).isFalse();
            verificarGuardado(actor, lote, control.fechas, base, traza);
            System.out.println("3E.3 orden 3: COMMIT financiero confirmado; HTTP 201, un lote y un evento.");

            assertThat(enviar(http, peticion(API, sesion).GET()).statusCode()).isEqualTo(401);
            assertThat(guardar(http, sesion, vista).statusCode()).isEqualTo(401);
            System.out.println("3E.3 orden 4: GET y POST posteriores con la sesión revocada devuelven 401.");

            var trasConfirmar = conteos();
            activar(actor, true);
            assertThat(enviar(http, peticion(API, sesion).GET()).statusCode()).isEqualTo(401);
            var nueva = iniciarSesion(http);
            var repetido = guardar(http, nueva, vista(http, nueva, archivo));
            assertThat(repetido.statusCode()).isEqualTo(200);
            assertThat(doc(repetido).path("loteId").asString()).isEqualTo(lote.toString());
            assertThat(conteos()).isEqualTo(trasConfirmar);
            verificarGuardado(actor, lote, control.fechas, base, traza);
            System.out.println("3E.3 orden 5: reintento tras reactivación y nuevo login devuelve 200, sin duplicados.");
        }
    }

    private void verificarGuardado(int actor, UUID lote, List<OffsetDateTime> originales,
                                  Map<String, Long> base, long traza) {
        var actuales = conteos();
        for (String tabla : TABLAS) {
            if (tabla.equals("legacy_incidencia")) assertThat(actuales.get(tabla)).isGreaterThan(base.get(tabla));
            else assertThat(actuales.get(tabla) - base.get(tabla)).as(tabla).isOne();
        }
        assertThat(fechas(fixture, lote)).isEqualTo(originales);
        assertThat(Duration.between(originales.getFirst(), originales.getLast())).isEqualTo(Duration.ofDays(90));
        assertThat(fixture.queryForObject("""
                SELECT count(*) FROM public.legacy_evento
                WHERE lote_id=? AND actor_id=? AND accion='GUARDAR_LOTE'
                """, Long.class, lote, actor)).isOne();
        var escritura = fixture.queryForMap("""
                SELECT count(DISTINCT pid) AS conexiones, count(DISTINCT transaccion) AS transacciones,
                       count(DISTINCT objeto) AS tablas, bool_and(identidad='legacy_writer') AS escritor
                FROM legacy_test.escrituras WHERE id>?
                """, traza);
        assertThat(escritura).containsEntry("conexiones", 1L).containsEntry("transacciones", 1L)
                .containsEntry("tablas", 6L).containsEntry("escritor", true);
    }

    private void activar(int actor, boolean activo) {
        activar(actor, activo, "1s");
    }

    private void activar(int actor, boolean activo, String espera) {
        var aparte = new TransactionTemplate(transaccionFixture.getTransactionManager());
        aparte.setPropagationBehaviorName("PROPAGATION_REQUIRES_NEW");
        aparte.executeWithoutResult(tx -> {
            fixture.queryForObject("SELECT set_config('lock_timeout', ?, true)", String.class, espera);
            fixture.execute("SET LOCAL statement_timeout='12s'");
            assertThat(fixture.update("UPDATE public.usuarios SET activo=? WHERE id=?", activo, actor)).isOne();
        });
    }

    private Map<String, Long> conteos() {
        var resultado = new LinkedHashMap<String, Long>();
        for (String tabla : TABLAS) {
            resultado.put(tabla, fixture.queryForObject("SELECT count(*) FROM public." + tabla, Long.class));
        }
        return resultado;
    }

    private static List<OffsetDateTime> fechas(JdbcTemplate sql, UUID lote) {
        return sql.queryForObject("SELECT creado_en,retener_hasta FROM public.legacy_lote WHERE id=?",
                (rs, i) -> List.of(rs.getObject(1, OffsetDateTime.class), rs.getObject(2, OffsetDateTime.class)), lote);
    }

    private Control preparar(Punto punto) {
        var control = new Control(punto);
        assertThat(siguiente.compareAndSet(null, control)).isTrue();
        return control;
    }

    private byte[] excel(String escenario) throws Exception {
        Path archivo = directorio.resolve("revocacion-" + escenario + ".xlsx");
        LegacyNavegadorLabTests.excel(archivo, List.of(Map.of("cod_opera", "SINT-3E3-" + escenario, "en_ejecuc", "V")));
        return Files.readAllBytes(archivo);
    }

    private Map<String, String> iniciarSesion(HttpClient http) throws Exception {
        var cookies = new LinkedHashMap<String, String>();
        var csrf = enviar(http, peticion(AUTH + "/csrf", cookies).GET());
        assertThat(csrf.statusCode()).isEqualTo(204);
        agregarCookies(cookies, csrf);
        String credencial = JSON.writeValueAsString(Map.of("correo", CORREO,
                "contrasena", System.getenv("LEGACY_3D3_USER_PASSWORD")));
        var login = enviar(http, peticion(AUTH + "/login", cookies).POST(HttpRequest.BodyPublishers.ofString(credencial)));
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(doc(login).path("usuario").path("rol").asString()).isEqualTo("Admin");
        agregarCookies(cookies, login);
        assertThat(cookies.keySet()).contains(SESION, CSRF);
        return cookies;
    }

    private String vista(HttpClient http, Map<String, String> cookies, byte[] archivo) throws Exception {
        String limite = "laboratorio-" + UUID.randomUUID();
        var bytes = new ByteArrayOutputStream();
        bytes.write(("--" + limite + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sintetico.xlsx\""
                + "\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        bytes.write(archivo);
        bytes.write(("\r\n--" + limite + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        var respuesta = enviar(http, peticion("/api/legacy/previews", cookies)
                .setHeader(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + limite)
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray())));
        assertThat(respuesta.statusCode()).isEqualTo(201);
        return doc(respuesta).path("id").asString();
    }

    private HttpResponse<String> guardar(HttpClient http, Map<String, String> cookies, String vista) throws Exception {
        return guardarAsync(http, cookies, vista).get(LIMITE.toSeconds(), TimeUnit.SECONDS);
    }

    private java.util.concurrent.CompletableFuture<HttpResponse<String>> guardarAsync(
            HttpClient http, Map<String, String> cookies, String vista) {
        return http.sendAsync(peticion(API, cookies).POST(HttpRequest.BodyPublishers.ofString(cuerpo(vista))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String cuerpo(String vista) {
        return JSON.writeValueAsString(Map.of("vistaId", vista));
    }

    private HttpRequest.Builder peticion(String ruta, Map<String, String> cookies) {
        var req = HttpRequest.newBuilder(servidor.resolve(ruta)).timeout(LIMITE)
                .header(HttpHeaders.CONTENT_TYPE, "application/json").header("X-FFDL-Context", "0");
        if (!cookies.isEmpty()) {
            req.header(HttpHeaders.COOKIE, cookies.entrySet().stream().map(c -> c.getKey() + "=" + c.getValue())
                    .collect(java.util.stream.Collectors.joining("; ")));
        }
        if (cookies.containsKey(CSRF)) req.header("X-XSRF-TOKEN", cookies.get(CSRF));
        return req;
    }

    private static HttpResponse<String> enviar(HttpClient http, HttpRequest.Builder peticion) throws Exception {
        return http.send(peticion.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode doc(HttpResponse<String> respuesta) { return JSON.readTree(respuesta.body()); }

    private static void agregarCookies(Map<String, String> cookies, HttpResponse<String> respuesta) {
        respuesta.headers().allValues(HttpHeaders.SET_COOKIE).stream().flatMap(h -> HttpCookie.parse(h).stream())
                .filter(c -> c.getName().equals(SESION) || c.getName().equals(CSRF))
                .forEach(c -> cookies.put(c.getName(), c.getValue()));
    }

    private static void esperar(CountDownLatch latch) {
        try {
            if (!latch.await(LIMITE.toSeconds(), TimeUnit.SECONDS)) throw new AssertionError("Tiempo de barrera agotado");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Barrera interrumpida");
        }
    }

    private enum Punto { ULTIMA_LECTURA, ANTES_COMMIT }

    private static final class Control implements AutoCloseable {
        private final Punto punto;
        private final CountDownLatch listo = new CountDownLatch(1);
        private final CountDownLatch liberar = new CountDownLatch(1);
        private final CountDownLatch confirmado = new CountDownLatch(1);
        private UUID lote;
        private List<OffsetDateTime> fechas;

        private Control(Punto punto) { this.punto = punto; }
        private void pausar() { listo.countDown(); esperar(liberar); }
        @Override public void close() { liberar.countDown(); }
    }
}
