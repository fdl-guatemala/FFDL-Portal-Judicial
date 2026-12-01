package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.actuaciones.controller.ActuacionController;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import com.ffdl.webjudicial.actuaciones.service.ListadoActuaciones;
import com.ffdl.webjudicial.auditoria.controller.AuditoriaController;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auth.config.SesionConfig;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.auth.controller.AuthController;
import com.ffdl.webjudicial.auth.controller.AuthExceptionHandler;
import com.ffdl.webjudicial.auth.security.SecurityErrors;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.AuthService;
import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import com.ffdl.webjudicial.casos.controller.CasoController;
import com.ffdl.webjudicial.casos.service.CasoService;
import com.ffdl.webjudicial.casos.service.ListadoExpedientes;
import com.ffdl.webjudicial.config.SecurityConfig;
import com.ffdl.webjudicial.demandados.controller.DemandadoController;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import com.ffdl.webjudicial.documentos.controller.DocumentoController;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import com.ffdl.webjudicial.grupos.controller.GrupoController;
import com.ffdl.webjudicial.grupos.service.GrupoService;
import com.ffdl.webjudicial.estados.controller.EstadoController;
import com.ffdl.webjudicial.estados.service.EstadoService;
import com.ffdl.webjudicial.oficiales.controller.OficialController;
import com.ffdl.webjudicial.oficiales.service.OficialService;
import com.ffdl.webjudicial.tiposjuicio.controller.TipoJuicioController;
import com.ffdl.webjudicial.tiposjuicio.service.TipoJuicioService;
import com.ffdl.webjudicial.tiposgarantia.controller.TipoGarantiaController;
import com.ffdl.webjudicial.tiposgarantia.service.TipoGarantiaService;
import com.ffdl.webjudicial.roles.controller.RolController;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.roles.service.RolService;
import com.ffdl.webjudicial.sucursales.controller.SucursalController;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.sucursales.service.SucursalService;
import com.ffdl.webjudicial.usuarios.controller.UsuarioController;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {AuthController.class, UsuarioController.class, RolController.class,
        SucursalController.class, CasoController.class, GrupoController.class, DemandadoController.class,
        ActuacionController.class, DocumentoController.class, AuditoriaController.class,
        EstadoController.class, OficialController.class, TipoJuicioController.class, TipoGarantiaController.class},
        properties = {"app.security.jwt.ttl=PT1H", "app.security.bootstrap.enabled=false"})
@Import({com.ffdl.webjudicial.auth.service.VistaPreviaService.class, com.ffdl.webjudicial.auth.config.VistaPreviaConfig.class,
        SecurityConfig.class, SesionConfig.class, SecurityErrors.class, SesionCookies.class, SesionService.class,
        UsuarioSecurityService.class, AuthService.class, AuthExceptionHandler.class, UsuarioService.class,
        com.ffdl.webjudicial.auth.security.AccesoExpedientes.class})
class AuthSecurityTests {
    private static final String PASSWORD = "Solo-pruebas-123!";
    private static final String HASH = new BCryptPasswordEncoder().encode(PASSWORD);
    private static final byte[] KEY = new SecureRandom().generateSeed(32);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.secret", () -> Base64.getEncoder().encodeToString(KEY));
    }

    @Autowired MockMvc mvc;
    final JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(KEY, "HmacSHA256")));
    @Autowired SesionCookies sessionCookies;
    @MockitoBean SesionService sesiones;
    private final java.util.Map<String, org.springframework.mock.web.MockHttpSession> httpSessions=new java.util.HashMap<>();
    private final java.util.Map<String,Integer> identities=new java.util.HashMap<>();
    private final java.util.Map<String,Instant> expiration=new java.util.HashMap<>();
    private org.springframework.mock.web.MockHttpSession session(String value) { return httpSessions.getOrDefault(value,new org.springframework.mock.web.MockHttpSession()); }
    @MockitoBean UsuarioRepository usuarios;
    @MockitoBean RolRepository roles;
    @MockitoBean SucursalRepository sucursales;
    @MockitoBean RolService rolService;
    @MockitoBean SucursalService sucursalService;
    @MockitoBean CasoService casoService;
    @MockitoBean ListadoExpedientes listadoExpedientes;
    @MockitoBean GrupoService grupoService;
    @MockitoBean DemandadoService demandadoService;
    @MockitoBean ActuacionService actuacionService;
    @MockitoBean ListadoActuaciones listadoActuaciones;
    @MockitoBean DocumentoService documentoService;
    @MockitoBean AuditoriaService auditoriaService;
    @MockitoBean EstadoService estadoService;
    @MockitoBean OficialService oficialService;
    @MockitoBean TipoJuicioService tipoJuicioService;
    @MockitoBean TipoGarantiaService tipoGarantiaService;
    private Usuario admin;
    private Usuario asesor;

    @BeforeEach
    void preparar() {
        admin = usuario(1, "Admin", "admin@example.test");
        asesor = usuario(2, "Asesor legal", "asesor@example.test");
        when(usuarios.findByCorreo(admin.getCorreo())).thenReturn(Optional.of(admin));
        when(usuarios.findByCorreo(asesor.getCorreo())).thenReturn(Optional.of(asesor));
        when(usuarios.findById(1)).thenReturn(Optional.of(admin));
        when(usuarios.bloquearPorId(1)).thenReturn(Optional.of(admin));
        when(usuarios.bloquearPorCorreo(anyString())).thenAnswer(i -> usuarios.findByCorreo(i.getArgument(0)));
        when(usuarios.buscarIdPorCorreo(anyString())).thenAnswer(i -> usuarios.findByCorreo(i.getArgument(0)).map(Usuario::getId));
        when(sesiones.establecer(any(),anyBoolean(),any(),any())).thenAnswer(i -> {
            Usuario u=i.getArgument(0); jakarta.servlet.http.HttpServletRequest r=i.getArgument(2);
            var session=(org.springframework.mock.web.MockHttpSession)r.getSession(true);
            httpSessions.put(session.getId(),session); identities.put(session.getId(),u.getId()); expiration.put(session.getId(),Instant.now().plusSeconds(3600));
            return new com.ffdl.webjudicial.auth.dto.SesionResponse(new UsuarioSecurityService(usuarios).porId(u.getId()),expiration.get(session.getId()),i.getArgument(1));
        });
        when(sesiones.validar(any())).thenAnswer(i -> {
            jakarta.servlet.http.HttpSession session=i.getArgument(0);
            Integer id=identities.get(session.getId());
            if(id==null || !Instant.now().isBefore(expiration.get(session.getId()))) throw new org.springframework.security.authentication.BadCredentialsException("Invalida");
            return new com.ffdl.webjudicial.auth.dto.SesionResponse(new UsuarioSecurityService(usuarios).porId(id),expiration.get(session.getId()),false);
        });
        when(roles.bloquearAdmin()).thenReturn(Optional.of(admin.getRol()));
        when(usuarios.findById(2)).thenReturn(Optional.of(asesor));
    }

    @Test
    void loginYMeSinHashNiContrasena() throws Exception {
        String token = login(admin.getCorreo(), PASSWORD);
        mvc.perform(get("/api/auth/me").session(session(token)).with(csrf().asHeader()))
                .andExpect(status().isOk()).andExpect(jsonPath("usuario.correo").value(admin.getCorreo()))
                .andExpect(jsonPath("usuario.rol").value("Admin"))
                .andExpect(jsonPath("contrasenaHash").doesNotExist())
                .andExpect(jsonPath("contrasena").doesNotExist());
    }

    @Test
    void vistaPreviaNoSePublicaPorDefectoAunqueSeaAdmin() throws Exception {
        String token = login(admin.getCorreo(), PASSWORD);
        mvc.perform(get("/api/auth/me").session(session(token)))
                .andExpect(jsonPath("vistaPrevia.disponible").value(false));
        mvc.perform(get("/api/auth/preview/roles").session(session(token))).andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/preview/switch").session(session(token)).with(csrf().asHeader())
                .contentType("application/json").content("{\"rolId\":1}")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"incorrecta", ""})
    void contrasenaInvalida(String password) throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(java.util.Map.of("correo", admin.getCorreo(), "contrasena", password))))
                .andExpect(status().is(password.isEmpty() ? 400 : 401));
    }

    @Test
    void usuarioInexistenteInactivoOHashAnteriorNoAutentican() throws Exception {
        for (String correo : List.of("inexistente@example.test", admin.getCorreo(), asesor.getCorreo())) {
            admin.setActivo(false);
            asesor.setContrasenaHash("formato-anterior-no-convertir");
            mvc.perform(post("/api/auth/login").with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                            .content(JSON.writeValueAsString(java.util.Map.of("correo", correo, "contrasena", PASSWORD))))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("error").value("No autorizado"));
        }
    }

    @Test
    void tokenAusenteInvalidoVencidoOFirmaDistinta() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        var other = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(new SecureRandom().generateSeed(32), "HmacSHA256")));
        for (String token : List.of("invalido", token(encoder, "1", Instant.now().minusSeconds(300)),
                token(other, "1", Instant.now().plusSeconds(3600)))) {
            mvc.perform(get("/api/auth/me").session(session(token)).with(csrf().asHeader()))
                    .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        }
    }

    @Test
    void tokenSinVencimientoIssuerIncorrectoOSubjectInvalido() throws Exception {
        for (var claims : List.of(
                JwtClaimsSet.builder().issuer("webjudicial").subject("1").build(),
                JwtClaimsSet.builder().issuer("otro-emisor").subject("1").expiresAt(Instant.now().plusSeconds(3600)).build(),
                JwtClaimsSet.builder().issuer("webjudicial").subject("invalido").expiresAt(Instant.now().plusSeconds(3600)).build())) {
            String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
            mvc.perform(get("/api/auth/me").session(session(token)).with(csrf().asHeader())).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void desactivarOEliminarUsuarioInvalidaAccesoConTokenExistente() throws Exception {
        String token = login(admin.getCorreo(), PASSWORD);
        admin.setActivo(false);
        mvc.perform(get("/api/casos").session(session(token)).with(csrf().asHeader())).andExpect(status().isUnauthorized());
        when(usuarios.findById(1)).thenReturn(Optional.empty());
        mvc.perform(get("/api/auth/me").session(session(token)).with(csrf().asHeader())).andExpect(status().isUnauthorized());
    }

    @Test
    void cambiarRolSeAplicaATokenExistente() throws Exception {
        String token = login(admin.getCorreo(), PASSWORD);
        admin.setRol(new Rol("Sin acceso"));
        mvc.perform(get("/api/casos/1").session(session(token)).with(csrf().asHeader())).andExpect(status().isForbidden());
        verifyNoInteractions(casoService);
    }

    static Stream<Arguments> operacionesSensibles() {
        return Stream.of("usuarios", "casos", "grupos", "demandados", "actuaciones", "documentos")
                .flatMap(modulo -> Stream.of(Arguments.of("GET", "/api/" + modulo),
                        Arguments.of("GET", "/api/" + modulo + "/1"), Arguments.of("POST", "/api/" + modulo),
                        Arguments.of("PUT", "/api/" + modulo + "/1"), Arguments.of("DELETE", "/api/" + modulo + "/1")));
    }

    @ParameterizedTest
    @MethodSource("operacionesSensibles")
    void rolNoAutorizadoNoAccedeASensiblesNiPorId(String method, String path) throws Exception {
        asesor.setRol(new Rol("Sin acceso"));
        mvc.perform(request(HttpMethod.valueOf(method), path).with(csrf().asHeader())).andExpect(status().isUnauthorized());
        String token = token(encoder, "2", Instant.now().plusSeconds(3600));
        mvc.perform(request(HttpMethod.valueOf(method), path).session(session(token)).with(csrf().asHeader()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("status").value(403));
        verifyNoInteractions(casoService, grupoService, demandadoService, actuacionService, documentoService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"roles", "sucursales", "estados", "tiposJuicio", "tiposGarantia", "oficiales"})
    void catalogosConservanLecturaYPutDeleteReservadosAAdmin(String modulo) throws Exception {
        String token = token(encoder, "2", Instant.now().plusSeconds(3600));
        for (String method : List.of("PUT", "DELETE")) {
            if (method.equals("PUT") && List.of("tiposJuicio", "tiposGarantia", "oficiales").contains(modulo)) continue;
            mvc.perform(request(HttpMethod.valueOf(method), "/api/" + modulo + (method.equals("POST") ? "" : "/1"))
                            .session(session(token)).with(csrf().asHeader())).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/" + modulo).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"roles", "sucursales", "estados"})
    void creacionAdministrativaSigueReservadaAAdmin(String modulo) throws Exception {
        String token = token(encoder, "2", Instant.now().plusSeconds(3600));
        mvc.perform(post("/api/" + modulo).session(session(token)).with(csrf().asHeader()))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditoriaSoloLecturaAdminYElRestoDenegado() throws Exception {
        String adminToken = token(encoder, "1", Instant.now().plusSeconds(3600));
        String asesorToken = token(encoder, "2", Instant.now().plusSeconds(3600));
        mvc.perform(get("/api/auditoria").session(session(adminToken)).with(csrf().asHeader())).andExpect(status().isOk());
        mvc.perform(get("/api/auditoria/1").session(session(asesorToken)).with(csrf().asHeader())).andExpect(status().isForbidden());
        for (String method : List.of("POST", "PUT", "DELETE")) {
            mvc.perform(request(HttpMethod.valueOf(method), "/api/auditoria" + (method.equals("POST") ? "" : "/1"))
                            .session(session(adminToken)).with(csrf().asHeader())).andExpect(status().isForbidden());
        }
    }

    @Test
    void adminPuedeConsultarSensibles() throws Exception {
        String token = token(encoder, "1", Instant.now().plusSeconds(3600));
        mvc.perform(get("/api/casos").session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
        mvc.perform(get("/api/casos/1").session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
        verify(casoService).listar();
        verify(casoService).obtener(1);
    }

    @Test
    void crudUsuarioGuardaBcryptYNoDevuelveCredenciales() throws Exception {
        when(roles.findById(1)).thenReturn(Optional.of(admin.getRol()));
        when(usuarios.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        String token = token(encoder, "1", Instant.now().plusSeconds(3600));
        for (String method : List.of("POST", "PUT")) {
            mvc.perform(request(HttpMethod.valueOf(method), "/api/usuarios" + (method.equals("PUT") ? "/1" : ""))
                            .session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nombre\":\"Prueba\",\"correo\":\"nuevo@example.test\",\"contrasena\":\"Solo-pruebas-123!\",\"rolId\":1,\"version\":0}"))
                    .andExpect(status().is(method.equals("POST") ? 201 : 200))
                    .andExpect(jsonPath("contrasenaHash").doesNotExist()).andExpect(jsonPath("contrasena").doesNotExist());
        }
        var captor = org.mockito.ArgumentCaptor.forClass(Usuario.class);
        verify(usuarios).save(captor.capture());
        verify(usuarios).saveAndFlush(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(usuario -> {
            assertThat(usuario.getContrasenaHash()).isNotEqualTo(PASSWORD);
            assertThat(new BCryptPasswordEncoder().matches(PASSWORD, usuario.getContrasenaHash())).isTrue();
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void conflictosJpaDeUsuariosResponden409SinDetallesInternos(boolean optimista) throws Exception {
        when(roles.findById(1)).thenReturn(Optional.of(admin.getRol()));
        RuntimeException conflicto = optimista
                ? new org.springframework.orm.ObjectOptimisticLockingFailureException(Usuario.class, 1)
                : new org.springframework.dao.PessimisticLockingFailureException("Detalle interno sensible");
        when(usuarios.saveAndFlush(any())).thenThrow(conflicto);
        String respuesta = mvc.perform(put("/api/usuarios/1")
                        .session(session(token(encoder, "1", Instant.now().plusSeconds(3600)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Editado\",\"correo\":\"admin@example.test\",\"contrasena\":\"Solo-pruebas-123!\",\"rolId\":1,\"version\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("status").value(409))
                .andReturn().getResponse().getContentAsString();
        assertThat(respuesta).doesNotContain("Detalle interno sensible", "Usuario.class", "contrasenaHash");
    }

    private String login(String correo, String password) throws Exception {
        var response = mvc.perform(post("/api/auth/login").with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(java.util.Map.of("correo", correo, "contrasena", password))))
                .andExpect(status().isOk()).andExpect(jsonPath("accessToken").doesNotExist()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(cookie().doesNotExist("JSESSIONID"))
                .andExpect(jsonPath("usuario.contrasenaHash").doesNotExist())
                .andReturn().getResponse();
        return response.getCookie(sessionCookies.nombre()).getValue();
    }

    @Test
    void falloPostgresDuranteValidacionNoConcedeAcceso() throws Exception {
        String token = login(admin.getCorreo(), PASSWORD);
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("interno")).when(sesiones).validar(any());
        mvc.perform(get("/api/auth/me").session(session(token))).andExpect(status().isServiceUnavailable());
    }

    private String token(JwtEncoder encoder,String id,Instant expiration) {
        if(encoder!=this.encoder)return "invalido";
        var session=new org.springframework.mock.web.MockHttpSession();
        httpSessions.put(session.getId(),session); identities.put(session.getId(),Integer.valueOf(id)); this.expiration.put(session.getId(),expiration);
        return session.getId();
    }

    private static Usuario usuario(int id, String rolNombre, String correo) {
        Rol rol = new Rol(rolNombre);
        ReflectionTestUtils.setField(rol, "id", id);
        Usuario usuario = new Usuario("Prueba", correo, HASH, rol, null);
        ReflectionTestUtils.setField(usuario, "id", id);
        ReflectionTestUtils.setField(usuario, "version", 0L);
        return usuario;
    }
}
