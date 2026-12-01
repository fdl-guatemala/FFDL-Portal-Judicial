package com.ffdl.webjudicial.legacy;

import static com.ffdl.webjudicial.legacy.controller.LegacyPreparacionController.RUTA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ffdl.webjudicial.auth.config.SesionConfig;
import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.auth.security.SecurityErrors;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.config.SecurityConfig;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConfig;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConexionConfig;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionHttpConfig;
import com.ffdl.webjudicial.legacy.config.LegacyPreviewConfig;
import com.ffdl.webjudicial.legacy.controller.LegacyPreparacionController;
import com.ffdl.webjudicial.legacy.controller.LegacyPreviewController;
import com.ffdl.webjudicial.legacy.service.*;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringJUnitWebConfig(LegacyPreparacionHttpTests.Config.class)
@ActiveProfiles("legacy-preparacion-lab")
@TestPropertySource(properties = {"legacy.preview.enabled=true", "legacy.preparacion.enabled=true",
        "legacy.preparacion.api.enabled=true", "legacy.preview.max-lots=100",
        "legacy.preparacion.db-user=legacy_writer", "legacy.preparacion.lab-tls-disabled=true",
        "legacy.preparacion.pool.connection-timeout-ms=1000"})
@EnabledIfSystemProperty(named = "legacy.http.test.jdbc",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy3d1_[a-f0-9]{12}")
class LegacyPreparacionHttpTests {
    private static final String VISTAS = "/api/legacy/previews";
    private static final Instant AHORA = Instant.parse("2026-11-24T12:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired WebApplicationContext context;
    @Autowired @Qualifier(LegacyPreparacionConexionConfig.FUENTE) DataSource fuente;
    @Autowired SesionCookies cookies;
    @Autowired LegacyPreviewStore store;
    @MockitoBean SesionService sesiones;
    @MockitoBean VistaPreviaService contextos;
    @MockitoBean UsuarioSecurityService usuarios;
    @MockitoBean Clock reloj;
    private MockMvc mvc;
    private JdbcTemplate sql;
    private JdbcTemplate fixture;

    @DynamicPropertySource
    static void marcador(DynamicPropertyRegistry propiedades) {
        propiedades.add("legacy.preparacion.api.lab-marker", () -> System.getenv("LEGACY_PREPARACION_API_LAB_MARKER"));
        propiedades.add("legacy.preparacion.jdbc-url", () -> System.getProperty("legacy.http.test.jdbc"));
        propiedades.add("spring.datasource.url", () -> System.getProperty("legacy.http.test.jdbc"));
        propiedades.add("legacy.preparacion.db-password", () -> System.getenv("LEGACY_3B2_TEST_PASSWORD"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @EnableTransactionManagement
    @Import({LegacyPreviewConfig.class, LegacyPreparacionConfig.class, LegacyPreparacionHttpConfig.class,
            LegacyPreparacionConexionConfig.class,
            LegacyPreparacionController.class, LegacyPreviewController.class, SecurityConfig.class,
            SesionConfig.class, SecurityErrors.class, SesionCookies.class})
    static class Config {
        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(System.getProperty("legacy.http.test.jdbc"), "legacy_auth",
                    System.getenv("LEGACY_3D3_AUTH_PASSWORD"));
        }
        @Bean
        DataSourceTransactionManager transactionManager(DataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean
        JdbcTemplate jdbcTemplate(DataSource ds) { return new JdbcTemplate(ds); }
    }

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        sql = new JdbcTemplate(fuente);
        fixture = new JdbcTemplate(new DriverManagerDataSource(System.getProperty("legacy.http.test.jdbc"),
                "legacy_fixture", System.getenv("LEGACY_3D3_FIXTURE_PASSWORD")));
        when(reloj.instant()).thenReturn(AHORA);
        when(contextos.describir(any(), any())).thenAnswer(invocacion -> invocacion.getArgument(0));
        when(contextos.estado(any())).thenAnswer(invocacion ->
                invocacion.<jakarta.servlet.http.HttpSession>getArgument(0).getAttribute("contexto"));
        doCallRealMethod().when(contextos).exigirRevision(any(), any());
        doCallRealMethod().when(contextos).exigirContextoRealVigente(any(), any());
        doCallRealMethod().when(sesiones).monitorContexto(any());
    }

    @Test
    void guardaReutilizaYConservaLaRetencionEnConcurrencia() throws Exception {
        var admin = sesion(1, "Admin", false);
        var archivo = LegacyPreparacionTests.xlsx("SINT-HTTP-DOBLE");
        var vista = subir(admin, archivo);
        var count = total("legacy_lote");
        var eventos = total("legacy_evento");
        var puerta = new CountDownLatch(2);
        try (var hilos = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<org.springframework.test.web.servlet.MvcResult> guardar = () -> {
                puerta.countDown();
                assertThat(puerta.await(5, TimeUnit.SECONDS)).isTrue();
                return post(admin, vista).andExpect(header().string("Cache-Control", "no-store")).andReturn();
            };
            var a = hilos.submit(guardar);
            var b = hilos.submit(guardar);
            var uno = a.get(20, TimeUnit.SECONDS).getResponse();
            var dos = b.get(20, TimeUnit.SECONDS).getResponse();
            assertThat(List.of(uno.getStatus(), dos.getStatus())).containsExactlyInAnyOrder(201, 200);
            var id = JSON.readTree(uno.getContentAsString()).path("loteId").asString();
            assertThat(JSON.readTree(dos.getContentAsString()).path("loteId").asString()).isEqualTo(id);
            var creado = uno.getStatus() == 201 ? uno : dos;
            assertThat(creado.getHeader("Location")).isEqualTo(RUTA + "/" + id);
            var original = retencion(id);
            post(admin, vista).andExpect(status().isOk()).andExpect(jsonPath("$.nuevo").value(false));
            assertThat(retencion(id)).isEqualTo(original);
            assertThat(sql.queryForObject("SELECT extract(epoch from (retener_hasta-creado_en))::bigint FROM legacy_lote WHERE id=?",
                    Long.class, UUID.fromString(id))).isEqualTo(7_776_000L);
            assertThat(total("legacy_lote")).isEqualTo(count + 1);
            assertThat(total("legacy_evento")).isEqualTo(eventos + 1);
            var otroLector = new LegacyPreviewService(new LegacyExcelReader(new LegacyValidator()), store,
                    LegacyCaptura.sha256(new byte[]{9}));
            String otro = otroLector.create(1, archivo, admin.getId()).id().toString();
            post(admin, otro).andExpect(status().isConflict());
            assertThat(total("legacy_evento")).isEqualTo(eventos + 1);
        }
    }

    @Test
    void todasLasEscriturasUsanUnaConexionYUnaTransaccionFinanciera() throws Exception {
        long desde = fixture.queryForObject("select coalesce(max(id),0) from legacy_test.escrituras", Long.class);
        var principal = new JdbcTemplate(context.getBean("dataSource", DataSource.class));
        var admin = sesion(1, "Admin", false);
        var pidsPrincipales = new java.util.HashSet<Integer>();
        when(sesiones.validar(admin)).thenAnswer(call -> {
            assertThat(principal.queryForObject("select session_user", String.class)).isEqualTo("legacy_auth");
            pidsPrincipales.add(principal.queryForObject("select pg_backend_pid()", Integer.class));
            return identidad(1, "Admin", false);
        });
        guardar(admin, "SINT-TRAZA");
        var traza = fixture.queryForList("""
                SELECT objeto,pid,transaccion,identidad FROM legacy_test.escrituras WHERE id>? ORDER BY id
                """, desde);
        assertThat(traza.stream().map(f -> f.get("objeto")).distinct()).containsExactlyInAnyOrder(
                "legacy_lote", "legacy_analisis", "legacy_operacion_origen", "legacy_incidencia",
                "legacy_revision", "legacy_evento");
        assertThat(traza.stream().map(f -> f.get("identidad")).distinct()).containsExactly("legacy_writer");
        assertThat(traza.stream().map(f -> f.get("transaccion")).distinct()).hasSize(1);
        assertThat(traza.stream().map(f -> f.get("pid")).distinct()).hasSize(1)
                .noneMatch(pidsPrincipales::contains);
        assertThat(pidsPrincipales).isNotEmpty();
    }

    @Test
    void agotamientoFinancieroResponde503SinUtilizarElPrincipal() throws Exception {
        var admin = sesion(1, "Admin", false);
        var conexiones = new java.util.ArrayList<java.sql.Connection>();
        var pool = (com.zaxxer.hikari.HikariDataSource) fuente;
        try {
            for (int i = 0; i < pool.getMaximumPoolSize(); i++) conexiones.add(fuente.getConnection());
            mvc.perform(get(RUTA).session(admin)).andExpect(status().isServiceUnavailable())
                    .andExpect(header().string("Cache-Control", "no-store"));
            var principal = new JdbcTemplate(context.getBean("dataSource", DataSource.class));
            assertThat(principal.queryForObject("select session_user", String.class)).isEqualTo("legacy_auth");
        } finally {
            for (var conexion : conexiones) conexion.close();
        }
        mvc.perform(get(RUTA).session(admin)).andExpect(status().isOk());
    }

    @Test
    void postgresAceptaCertificadoConfiableYRechazaOtraRaizTls() {
        var raiz = java.nio.file.Path.of(System.getenv("LEGACY_3D3_ROOT"));
        var laboratorio = new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(LegacyPreparacionConexionConfig.class)
                .withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("legacy-preparacion-lab"))
                .withPropertyValues("legacy.preview.enabled=true", "legacy.preparacion.enabled=true",
                        "legacy.preparacion.lab-tls-disabled=false", "legacy.preparacion.db-user=legacy_writer",
                        "legacy.preparacion.pool.connection-timeout-ms=1500",
                        "spring.datasource.url=" + System.getProperty("legacy.http.test.jdbc"),
                        "legacy.preparacion.jdbc-url=" + System.getProperty("legacy.http.test.jdbc"))
                .withInitializer(ctx -> ctx.getEnvironment().getPropertySources().addFirst(
                        new org.springframework.core.env.MapPropertySource("credencialesSinteticas",
                                java.util.Map.of("legacy.preparacion.db-password", System.getenv("LEGACY_3B2_TEST_PASSWORD"),
                                    "legacy.preparacion.api.lab-marker", System.getenv("LEGACY_PREPARACION_API_LAB_MARKER")))));
        laboratorio.withPropertyValues("legacy.preparacion.ssl-root-cert=" + raiz.resolve("tls.crt"))
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    var pool = ctx.getBean(LegacyPreparacionConexionConfig.FUENTE, DataSource.class);
                    assertThat(new JdbcTemplate(pool).queryForObject(
                            "select ssl from pg_stat_ssl where pid=pg_backend_pid()", Boolean.class)).isTrue();
                });
        laboratorio.withPropertyValues("legacy.preparacion.ssl-root-cert=" + raiz.resolve("tls-falsa.crt"))
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                            "Destino de preparación Legacy fuera del laboratorio autorizado");
                });
    }

    @Test
    void consultaPorPropietarioPaginaYOcultaAnalisisFueraDeVigencia() throws Exception {
        var admin = sesion(1, "Admin", false);
        var otro = sesion(2, "Admin", false);
        String uno = guardar(admin, "SINT-HTTP-LISTA1");
        String dos = guardar(admin, "SINT-HTTP-LISTA2");
        String ajeno = guardar(otro, "SINT-HTTP-AJENO");

        mvc.perform(get(RUTA + "/{id}", uno).session(admin)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.estado").value("VIGENTE"))
                .andExpect(jsonPath("$.analisis.conteos.totalFilas").value(6))
                .andExpect(jsonPath("$.analisis.numero").value(1))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Cliente de prueba"))))
                .andExpect(jsonPath("$.sha256").doesNotHaveJsonPath()).andExpect(jsonPath("$.operaciones").doesNotHaveJsonPath());
        var errorAjeno = mvc.perform(get(RUTA + "/{id}", ajeno).session(admin)).andExpect(status().isNotFound())
                .andReturn().getResponse();
        var errorInexistente = mvc.perform(get(RUTA + "/{id}", UUID.randomUUID()).session(admin))
                .andExpect(status().isNotFound()).andReturn().getResponse();
        assertThat(errorAjeno.getContentAsString()).isEqualTo(errorInexistente.getContentAsString());

        for (int pagina : List.of(0, 1)) {
            String esperado = sql.queryForObject("SELECT id::text FROM legacy_lote WHERE propietario_id=1 ORDER BY creado_en DESC,id DESC LIMIT 1 OFFSET ?",
                    String.class, pagina);
            mvc.perform(get(RUTA).session(admin).param("page", "" + pagina).param("size", "1"))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.lotes.length()").value(1)).andExpect(jsonPath("$.lotes[0].id").value(esperado));
        }
        mvc.perform(get(RUTA).session(admin).param("size","101")).andExpect(status().isBadRequest());
        mvc.perform(get(RUTA).session(admin).param("page","999999")).andExpect(status().isOk())
                .andExpect(jsonPath("$.lotes.length()").value(0));

        fixture.update("UPDATE legacy_lote SET retener_hasta=creado_en WHERE id=?", UUID.fromString(uno));
        fixture.update("UPDATE legacy_lote SET retener_hasta=NULL WHERE id=?", UUID.fromString(dos));
        for (String id : List.of(uno, dos)) {
            mvc.perform(get(RUTA + "/{id}", id).session(admin)).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.estado").value(id.equals(uno) ? "EXPIRADO" : "SIN_PLAZO"))
                    .andExpect(jsonPath("$.analisis").doesNotHaveJsonPath());
        }
        var lista = mvc.perform(get(RUTA).session(admin).param("size","100")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(lista).doesNotContain(ajeno, "Cliente de prueba", "125.1234567890123456789");
        var lotes = JSON.readTree(lista).path("lotes");
        var restringidos = java.util.stream.IntStream.range(0, lotes.size()).mapToObj(lotes::get)
                .filter(n -> List.of(uno, dos).contains(n.path("id").asString()));
        assertThat(restringidos).hasSize(2).allMatch(n -> !n.has("analisis"));
    }

    @Test
    void rechazaEntradasAjenasVencidasYElGuardadoSinCsrf() throws Exception {
        var admin = sesion(1,"Admin",false);
        var otro = sesion(2,"Admin",false);
        String vista = subir(admin, LegacyPreparacionTests.xlsx("SINT-HTTP-RECHAZO"));
        post(otro,vista).andExpect(status().isNotFound());
        post(sesion(1,"Admin",false),vista).andExpect(status().isNotFound());
        post(sesion(1,"Admin",true),vista).andExpect(status().isForbidden());
        mvc.perform(get(RUTA).session(sesion(1,"Admin",true)).header(VistaPreviaService.REVISION,"simulada")).andExpect(status().isForbidden());
        mvc.perform(get(RUTA).session(sesion(3,"Asesor legal",false))).andExpect(status().isForbidden());
        mvc.perform(get(RUTA)).andExpect(status().isUnauthorized());
        var inactiva = new MockHttpSession();
        when(sesiones.validar(inactiva)).thenThrow(new BadCredentialsException("No autorizada"));
        mvc.perform(get(RUTA).session(inactiva)).andExpect(status().isUnauthorized());
        mvc.perform(get(RUTA).session(admin).header(VistaPreviaService.REVISION,"anterior")).andExpect(status().isConflict());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(RUTA)
                        .session(admin).contentType("application/json").content(cuerpo(vista)))
                .andExpect(status().isForbidden());
        for (String json : List.of("{}", "{\"vistaId\":42}", "{\"vistaId\":\"1-1-1-1-1\"}",
                cuerpo(vista).replace("}",",\"propietario\":2}"),
                cuerpo(vista).replace("}",",\"vistaId\":\"" + vista + "\"}"), cuerpo(vista) + "{}")) {
            mvc.perform(csrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(RUTA), admin)
                            .contentType("application/json").content(json)).andExpect(status().isBadRequest())
                    .andExpect(header().string("Cache-Control","no-store"));
        }

        when(reloj.instant()).thenReturn(AHORA.plusSeconds(1800));
        post(admin,vista).andExpect(status().isNotFound());
        when(reloj.instant()).thenReturn(AHORA);
        var invalida = new MockMultipartFile("file","invalido.xlsx","application/octet-stream",new byte[]{1});
        post(admin, subir(admin,invalida)).andExpect(status().is(422));

        String paraCerrar = subir(admin, LegacyPreparacionTests.xlsx("SINT-HTTP-FIN"));
        context.publishEvent(new HttpSessionDestroyedEvent(admin));
        mvc.perform(get(VISTAS + "/{id}", paraCerrar).session(sesion(1,"Admin",false))).andExpect(status().isNotFound());
    }

    @Test
    void revierteSiFallaAuditoriaOSeRevocaLaSesionAntesDeConfirmar() throws Exception {
        var admin = sesion(1,"Admin",false);
        var antes = conteos();
        var fallo = subir(admin, LegacyPreparacionTests.xlsx("SINT-HTTP-ROLLBACK"));
        post(admin,fallo).andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Cache-Control","no-store"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SINT-HTTP-ROLLBACK"))));
        assertThat(conteos()).isEqualTo(antes);

        var vista = subir(admin, LegacyPreparacionTests.xlsx("SINT-HTTP-REVOCADO"));
        var llamadas = new AtomicInteger();
        when(sesiones.validar(admin)).thenAnswer(call -> {
            if (llamadas.incrementAndGet() >= 4) throw new BadCredentialsException("Sesión inválida");
            return identidad(1,"Admin",false);
        });
        post(admin,vista).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
        assertThat(conteos()).isEqualTo(antes);
        org.mockito.Mockito.doThrow(new BadCredentialsException("No autorizada")).when(sesiones).validar(admin);
        mvc.perform(get(RUTA).session(admin)).andExpect(status().isUnauthorized());
    }

    @Test
    void laIdentidadJdbcCareceDeEscrituraJudicial() {
        for (String sentencia : List.of("UPDATE public.casos SET correlativo=correlativo WHERE false",
                "DELETE FROM public.demandados WHERE false",
                "SELECT nextval(pg_get_serial_sequence('public.casos','id'))",
                "UPDATE public.usuarios SET nombre=nombre WHERE false",
                "UPDATE public.legacy_lote SET retener_hasta=NULL WHERE false",
                "DELETE FROM public.legacy_lote WHERE false",
                "CREATE TEMP TABLE intento_prohibido(id integer)")) {
            assertThatThrownBy(() -> sql.execute(sentencia))
                    .hasRootCauseInstanceOf(java.sql.SQLException.class)
                    .rootCause().extracting(causa -> ((java.sql.SQLException) causa).getSQLState())
                    .isEqualTo("42501");
        }
    }

    private String subir(MockHttpSession admin, MockMultipartFile archivo) throws Exception {
        var respuesta = mvc.perform(csrf(multipart(VISTAS).file(archivo),admin)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(respuesta).path("id").asString();
    }

    private String guardar(MockHttpSession admin, String codigo) throws Exception {
        String respuesta = post(admin,subir(admin,LegacyPreparacionTests.xlsx(codigo))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(respuesta).path("loteId").asString();
    }

    private ResultActions post(MockHttpSession admin, String vista) throws Exception {
        return mvc.perform(csrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(RUTA), admin)
                .contentType("application/json").content(cuerpo(vista)));
    }

    private String cuerpo(String vista) { return "{\"vistaId\":\"" + vista + "\"}"; }

    private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrf(T solicitud, MockHttpSession admin) {
        return solicitud.session(admin).cookie(new Cookie(cookies.csrfNombre(),"test")).header("X-XSRF-TOKEN","test")
                .header(VistaPreviaService.REVISION, ((VistaPreviaDto) admin.getAttribute("contexto")).revision());
    }

    private MockHttpSession sesion(int id, String rol, boolean simulada) {
        var session = new MockHttpSession();
        var identidad = identidad(id,rol,simulada);
        session.setAttribute("contexto", identidad.vistaPrevia());
        when(sesiones.validar(session)).thenReturn(identidad);
        return session;
    }

    private SesionResponse identidad(int id, String rol, boolean simulada) {
        var vista = simulada ? new VistaPreviaDto(true,true,1,"Admin",null,"simulada") : VistaPreviaDto.inactiva(false,"0");
        return new SesionResponse(new UsuarioAutenticadoDto(id,"Sintético","admin@example.invalid",1,rol,null),
                AHORA.plusSeconds(3600),false,vista);
    }

    private OffsetDateTime retencion(String id) {
        return sql.queryForObject("SELECT retener_hasta FROM legacy_lote WHERE id=?",
                (rs, fila) -> rs.getObject(1,OffsetDateTime.class), UUID.fromString(id));
    }

    private long total(String tabla) { return fixture.queryForObject("SELECT count(*) FROM " + tabla, Long.class); }

    private List<Long> conteos() {
        return List.of("legacy_lote","legacy_analisis","legacy_evento","legacy_operacion_origen","legacy_revision","legacy_incidencia")
                .stream().map(this::total).toList();
    }
}
