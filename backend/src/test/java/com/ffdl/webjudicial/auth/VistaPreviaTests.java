package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.config.VistaPreviaConfig;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.dto.SucursalDto;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.sucursales.service.SucursalService;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** La conexion la impone IsolatedPostgresInitializer; jamas usa la base real. */
@SpringBootTest(properties = "app.dev.permission-preview.enabled=true")
@AutoConfigureMockMvc
class VistaPreviaTests {
    static final String PASSWORD = "Vista-previa-123!";
    static final String HASH = new BCryptPasswordEncoder().encode(PASSWORD);
    static final Instant NOW = Instant.parse("2026-11-06T12:00:00Z");
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired CasoRepository casos;
    @Autowired com.ffdl.webjudicial.demandados.repository.DemandadoRepository demandados;
    @Autowired com.ffdl.webjudicial.actuaciones.repository.ActuacionRepository actuaciones;
    @Autowired com.ffdl.webjudicial.documentos.repository.DocumentoRepository documentos;
    @Autowired SucursalService catalogo;
    @Autowired SesionService sesiones;
    @Autowired AccesoExpedientes acceso;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    // No se permite dev en las pruebas de integracion: solo se reemplaza el interruptor,
    // cuya validacion de entorno se prueba por separado sin conexion externa.
    @MockitoBean VistaPreviaConfig config;
    @MockitoBean Clock clock;
    Usuario admin, asistente;
    Sucursal a, b;
    Caso ca, cb;
    com.ffdl.webjudicial.demandados.entity.Demandado da, db;
    com.ffdl.webjudicial.actuaciones.entity.Actuacion aa, ab;
    com.ffdl.webjudicial.documentos.entity.Documento doca, docb;
    MockHttpSession session;
    String revision = "0";
    @BeforeEach void preparar() throws Exception {
        when(config.enabled()).thenReturn(true); when(clock.instant()).thenReturn(NOW);
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        String code = UUID.randomUUID().toString().substring(0, 7);
        a = sucursales.saveAndFlush(new Sucursal("A"+code, "Sucursal 1"));
        b = sucursales.saveAndFlush(new Sucursal("B"+code, "Sucursal 160"));
        admin = usuarios.saveAndFlush(new Usuario("Admin original", code+"@example.test", HASH, roles.findByNombre("Admin").orElseThrow(), null));
        asistente = usuarios.saveAndFlush(new Usuario("Asistente", "a"+code+"@example.test", HASH, roles.findByNombre("Asistente").orElseThrow(), a));
        ca = casos.saveAndFlush(new Caso(a, 1, LocalDate.of(2026, 1, 1)));
        cb = casos.saveAndFlush(new Caso(b, 1, LocalDate.of(2026, 1, 1)));
        da = demandados.saveAndFlush(new com.ffdl.webjudicial.demandados.entity.Demandado(ca.getId(), "Demandado A"));
        db = demandados.saveAndFlush(new com.ffdl.webjudicial.demandados.entity.Demandado(cb.getId(), "Demandado B"));
        aa = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(ca.getId(), da.getId(), LocalDate.of(2026, 1, 1), "Actuacion A", admin.getId()));
        ab = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(cb.getId(), db.getId(), LocalDate.of(2026, 1, 1), "Actuacion B", admin.getId()));
        doca = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(ca.getId(), da.getId(), "Documento A", "/a", "application/pdf", 1, admin.getId()));
        docb = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(cb.getId(), db.getId(), "Documento B", "/b", "application/pdf", 1, admin.getId()));
        session = login(admin);
    }
    MockHttpSession login(Usuario usuario) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf().asHeader()).contentType("application/json")
                .content(JsonMapper.builder().build().writeValueAsString(Map.of("correo", usuario.getCorreo(), "contrasena", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }
    @AfterEach void limpiar() {
        SecurityContextHolder.clearContext(); sesiones.invalidar(session);
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            documentos.deleteAllById(List.of(doca.getId(), docb.getId()));
            actuaciones.deleteAllById(List.of(aa.getId(), ab.getId()));
            demandados.deleteAllById(List.of(da.getId(), db.getId()));
            casos.deleteAllById(List.of(ca.getId(), cb.getId()));
            usuarios.deleteAllById(List.of(admin.getId(), asistente.getId()));
            sucursales.deleteAllById(List.of(a.getId(), b.getId()));
        });
    }
    String me() throws Exception {
        var result = mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("usuario.id").value(admin.getId())).andReturn();
        revision = JsonMapper.builder().build().readTree(result.getResponse().getContentAsString()).get("vistaPrevia").get("revision").asString();
        return result.getResponse().getContentAsString();
    }
    void cambiar(String rol, Integer sucursalId) throws Exception {
        var body = new HashMap<String, Object>(); body.put("rolId", roles.findByNombre(rol).orElseThrow().getId()); body.put("sucursalId", sucursalId);
        mvc.perform(post("/api/auth/preview/switch").session(session).with(csrf().asHeader())
                .header(VistaPreviaService.REVISION, revision).contentType("application/json")
                .content(JsonMapper.builder().build().writeValueAsString(body))).andExpect(status().isNoContent());
        me();
    }
    @ParameterizedTest @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void sieteRolesAplicanEnHttpYConsultasSinModificarIdentidad(String rol) throws Exception {
        boolean global = Set.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones").contains(rol);
        cambiar(rol, global ? null : a.getId());
        mvc.perform(get("/api/casos").session(session).header(VistaPreviaService.REVISION, revision).param("sucursalId", b.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + ca.getId() + ")]").isNotEmpty());
        mvc.perform(get("/api/casos/"+cb.getId()).session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().is(global ? 200 : 404));
        for (var recurso : List.of(new Object[]{"demandados", da.getId(), db.getId()},
                new Object[]{"actuaciones", aa.getId(), ab.getId()}, new Object[]{"documentos", doca.getId(), docb.getId()})) {
            mvc.perform(get("/api/" + recurso[0] + "/" + recurso[1]).session(session).header(VistaPreviaService.REVISION, revision))
                    .andExpect(status().isOk());
            mvc.perform(get("/api/" + recurso[0] + "/" + recurso[2]).session(session).header(VistaPreviaService.REVISION, revision))
                    .andExpect(status().is(global ? 200 : 404));
            mvc.perform(get("/api/" + recurso[0]).param("casoId", cb.getId().toString()).session(session).header(VistaPreviaService.REVISION, revision))
                    .andExpect(status().is(global ? 200 : 404));
        }
        mvc.perform(get("/api/usuarios").session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().is(rol.equals("Admin") ? 200 : 403));
        mvc.perform(get("/api/auditoria").session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().is(rol.equals("Admin") ? 200 : 403));
        if (!global) {
            cambiar(rol, b.getId());
            mvc.perform(get("/api/casos/"+ca.getId()).session(session).header(VistaPreviaService.REVISION, revision)).andExpect(status().isNotFound());
            mvc.perform(get("/api/casos/"+cb.getId()).session(session).header(VistaPreviaService.REVISION, revision)).andExpect(status().isOk());
        }
        var actual = usuarios.findByCorreo(admin.getCorreo()).orElseThrow();
        assertThat(actual.getRol().getNombre()).isEqualTo("Admin"); assertThat(actual.getSucursal()).isNull();
        assertThat(actual.getContrasenaHash()).isEqualTo(HASH); assertThat(actual.getVersion()).isEqualTo(admin.getVersion());
    }
    @ParameterizedTest @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void deniegaTodaEscrituraHttpIncluidoAdminYLoginDuranteVista(String rol) throws Exception {
        var antes = snapshot();
        cambiar(rol, Set.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones").contains(rol) ? null : a.getId());
        for (String modulo : List.of("casos", "grupos", "demandados", "actuaciones", "documentos", "usuarios", "roles", "sucursales", "estados", "oficiales", "tiposJuicio", "tiposGarantia", "auditoria")) {
            for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
                mvc.perform(request(org.springframework.http.HttpMethod.valueOf(method), "/api/"+modulo)
                        .session(session).with(csrf().asHeader()).header(VistaPreviaService.REVISION, revision)
                        .contentType("application/json").content("{}")).andExpect(status().isForbidden());
            }
        }
        mvc.perform(post("/api/auth/login").session(session).with(csrf().asHeader()).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        for (String ruta : List.of("/api/casos/registro-completo", "/api/casos/" + ca.getId() + "/grupo"))
            mvc.perform(post(ruta).session(session).with(csrf().asHeader()).header(VistaPreviaService.REVISION, revision)
                    .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        assertThat(casos.findById(ca.getId()).orElseThrow().getVersion()).isEqualTo(ca.getVersion());
        assertThat(snapshot()).isEqualTo(antes);
    }
    Map<String, String> snapshot() {
        var result = new LinkedHashMap<String, String>();
        for (String table : List.of("casos", "demandados", "grupos", "actuaciones", "documentos", "usuarios", "roles",
                "sucursales", "estados", "oficiales", "tipos_juicio", "tipos_garantia", "auditoria"))
            result.put(table, jdbc.queryForObject("select md5(coalesce(jsonb_agg(to_jsonb(t) order by id)::text, '[]')) from " + table + " t", String.class));
        return result;
    }
    @Test void serviciosYPostgresRechazanEscriturasInclusoConTransaccionMarcadaLectura() throws Exception {
        cambiar("Asistente", a.getId());
        var token = UsernamePasswordAuthenticationToken.authenticated(admin.getId().toString(), null, List.of());
        token.setDetails(new VistaPreviaDto(true, true, roles.findByNombre("Asistente").orElseThrow().getId(), "Asistente", a.getId(), revision));
        SecurityContextHolder.getContext().setAuthentication(token);
        try {
            assertThat(acceso.lectura().sucursalId()).isEqualTo(a.getId());
            assertThatThrownBy(acceso::escritura).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            assertThatThrownBy(() -> catalogo.crear(new SucursalDto(null, "BLOCKED", "No crear"))).isInstanceOf(RuntimeException.class);
            var tx = new TransactionTemplate(manager); tx.setReadOnly(true);
            String readOnly = tx.execute(status -> jdbc.queryForObject("show transaction_read_only", String.class));
            assertThat(readOnly).isEqualTo("on");
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> jdbc.update("update casos set correlativo=2 where id=?", ca.getId())))
                    .hasRootCauseInstanceOf(java.sql.SQLException.class);
        } finally { SecurityContextHolder.clearContext(); }
        assertThat(sucursales.existsByCodigo("BLOCKED")).isFalse();
        assertThat(casos.findById(ca.getId()).orElseThrow().getCorrelativo()).isEqualTo(1);
    }
    @Test void csrfAdminLocalYValoresValidados() throws Exception {
        mvc.perform(get("/api/auth/preview/roles").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(7));
        mvc.perform(post("/api/auth/preview/switch").session(session).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        for (String body : List.of("{\"rolId\":999999}", "{\"rolId\":2}", "{\"rolId\":2,\"sucursalId\":999999}"))
            mvc.perform(post("/api/auth/preview/switch").session(session).with(csrf().asHeader()).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/preview/roles").session(session).with(request -> { request.setRemoteAddr("192.0.2.1"); return request; }))
                .andExpect(status().isNotFound());
        var other = login(asistente);
        try {
            mvc.perform(get("/api/auth/preview/roles").session(other)).andExpect(status().isForbidden());
        } finally { sesiones.invalidar(other); }
    }
    @Test void recargaRevisionRetornoYCierreNoRevivenVista() throws Exception {
        String fin = JsonMapper.builder().build().readTree(me()).get("expiresAt").asString();
        cambiar("Asistente", a.getId());
        assertThat(me()).contains("\"activa\":true", "\"rol\":\"Asistente\"", fin);
        mvc.perform(get("/api/casos").session(session).header(VistaPreviaService.REVISION, "0"))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("PREVIEW_CONTEXT_CHANGED"));
        mvc.perform(post("/api/auth/preview/exit").session(session).with(csrf().asHeader()).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().isNoContent());
        assertThat(me()).contains("\"activa\":false", fin);
        mvc.perform(get("/api/usuarios").session(session).header(VistaPreviaService.REVISION, revision)).andExpect(status().isOk());
        cambiar("Auditoria", null);
        mvc.perform(post("/api/auth/logout").session(session).with(csrf().asHeader())).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
    }
    @Test void caducidadYRevocacionDelAdminOriginalSiguenVigentes() throws Exception {
        cambiar("Asistente", a.getId());
        when(clock.instant()).thenReturn(NOW.plusSeconds(3600));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        when(clock.instant()).thenReturn(NOW); session = login(admin); revision = "0";
        cambiar("Auditoria", null);
        new TransactionTemplate(manager).executeWithoutResult(status -> sesiones.revocarUsuario(admin.getId(), "PRUEBA"));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
    @Test void cambioEsperaPeticionesAnterioresDeLaMismaSesion() throws Exception {
        var started = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<MvcResult> future;
            synchronized (session) {
                future = pool.submit(() -> { started.countDown(); return mvc.perform(post("/api/auth/preview/switch").session(session)
                        .with(csrf().asHeader()).contentType("application/json").content("{\"rolId\":1}")).andReturn(); });
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> future.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            }
            assertThat(future.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(204);
        }
    }
}
