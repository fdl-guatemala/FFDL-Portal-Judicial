package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.actuaciones.entity.Actuacion;
import com.ffdl.webjudicial.actuaciones.repository.ActuacionRepository;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.casos.service.CasoService;
import com.ffdl.webjudicial.categoriasdocumentos.repository.CategoriaDocumentoRepository;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import com.ffdl.webjudicial.documentos.entity.Documento;
import com.ffdl.webjudicial.documentos.dto.DocumentoActualizacionDto;
import com.ffdl.webjudicial.documentos.repository.DocumentoRepository;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.grupos.repository.GrupoRepository;
import com.ffdl.webjudicial.grupos.service.GrupoService;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static com.ffdl.webjudicial.support.DocumentoFixtures.CATEGORIA_OTRO;
import static com.ffdl.webjudicial.support.DocumentoFixtures.pdf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.security.bootstrap.enabled=false")
@AutoConfigureMockMvc
@Transactional
class AutorizacionSucursalTests {
    private static final String HASH = new BCryptPasswordEncoder().encode(UUID.randomUUID().toString());
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired JdbcTemplate jdbc;

    @Autowired MockMvc mvc;
    @Autowired com.ffdl.webjudicial.auth.service.SesionService sesiones;
    @Autowired com.ffdl.webjudicial.auth.security.SesionCookies sessionCookies;
    @Autowired org.springframework.transaction.PlatformTransactionManager sessionManager;
    private final java.util.Map<String,org.springframework.mock.web.MockHttpSession> httpSessions=new java.util.HashMap<>();
    private org.springframework.mock.web.MockHttpSession session(String value) { return httpSessions.get(value); }
    private String registrar(Usuario usuario) {
        var session=com.ffdl.webjudicial.support.SesionFixtures.crear(sesiones,usuario);
        httpSessions.put(session.getId(),session); return session.getId();
    }
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired CasoRepository casos;
    @Autowired GrupoRepository grupos;
    @Autowired DemandadoRepository demandados;
    @Autowired ActuacionRepository actuaciones;
    @Autowired DocumentoRepository documentos;
    @Autowired CategoriaDocumentoRepository categoriasDocumentos;
    @Autowired CasoService casoService;
    @Autowired GrupoService grupoService;
    @Autowired DemandadoService demandadoService;
    @Autowired ActuacionService actuacionService;
    @Autowired DocumentoService documentoService;
    @Autowired com.ffdl.webjudicial.casos.service.RegistroExpedienteService registroService;
    @Autowired com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository auditoria;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.ffdl.webjudicial.auditoria.service.AuditoriaService auditoriaService;
    private Sucursal sucursalA;
    private Sucursal sucursalB;
    private Usuario admin;
    private Datos a;
    private Datos b;
    private Grupo huerfano;

    @BeforeEach
    void preparar() {
        sucursalA = sucursal();
        sucursalB = sucursal();
        admin = usuario("Admin", null);
        a = datos(sucursalA);
        b = datos(sucursalB);
        huerfano = grupos.save(new Grupo("T-" + UUID.randomUUID().toString().substring(0, 20), "Sin caso"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal"})
    void editoresSoloListanConsultanYModificanSuSucursal(String rol) throws Exception {
        Usuario editor = usuario(rol, sucursalA);
        String token = token(editor);
        for (String modulo : modulos()) {
            mvc.perform(get("/api/" + modulo).session(session(token)).with(csrf().asHeader()).param("sucursalId", sucursalB.getId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(a.id(modulo)));
            mvc.perform(get("/api/" + modulo + "/" + a.id(modulo)).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
            mvc.perform(get("/api/" + modulo + "/" + b.id(modulo)).session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
            mvc.perform(put("/api/" + modulo + "/" + b.id(modulo)).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body(modulo, b)))
                    .andExpect(status().isNotFound());
            mvc.perform(put("/api/" + modulo + "/" + a.id(modulo)).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body(modulo, a)))
                    .andExpect(status().isOk());
        }
        // El autor original se conserva cuando otra persona edita.
        assertThat(actuaciones.findById(a.actuacion().getId()).orElseThrow().getUsuarioId()).isEqualTo(admin.getId());
        assertThat(documentos.findById(a.documento().getId()).orElseThrow().getSubidoPor()).isEqualTo(admin.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal"})
    void creacionUsaSucursalYAutorAutenticados(String rol) throws Exception {
        Usuario editor = usuario(rol, sucursalA);
        String token = token(editor);
        mvc.perform(post("/api/casos").session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(casoBody(null, null, 2)))
                .andExpect(status().isCreated()).andExpect(jsonPath("sucursalId").value(sucursalA.getId()));
        mvc.perform(post("/api/casos").session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(casoBody(sucursalB.getId(), null, 3)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/grupos").session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"no-permitido\"}"))
                .andExpect(status().isForbidden());
        for (String modulo : List.of("demandados", "actuaciones", "documentos")) {
            mvc.perform(crearModulo(modulo, a).session(session(token)).with(csrf().asHeader()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("casoId").value(a.caso().getId()));
            mvc.perform(crearModulo(modulo, b).session(session(token)).with(csrf().asHeader()))
                    .andExpect(status().isNotFound());
        }
        assertThat(jdbc.queryForList("select usuario_id from actuaciones where caso_id=? and id<>?",
                Integer.class, a.caso().getId(), a.actuacion().getId())).containsExactly(editor.getId());
        assertThat(jdbc.queryForList("select subido_por from documentos where caso_id=? and id<>?",
                Integer.class, a.caso().getId(), a.documento().getId())).containsExactly(editor.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Gerencia general", "Auditoria", "Jefe de operaciones"})
    void lectoresGlobalesVenAmbasSucursalesSinEscribirNiVerHuerfanos(String rol) throws Exception {
        String token = token(usuario(rol, null));
        for (String modulo : modulos()) {
            mvc.perform(get("/api/" + modulo).session(session(token)).with(csrf().asHeader()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(a.id(modulo))))
                    .andExpect(jsonPath("$[*].id", hasItem(b.id(modulo))));
            mvc.perform(get("/api/" + modulo + "/" + b.id(modulo)).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
            mvc.perform(post("/api/" + modulo).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body(modulo, a))).andExpect(status().isForbidden());
            mvc.perform(put("/api/" + modulo + "/" + a.id(modulo)).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body(modulo, a))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/grupos").session(session(token)).with(csrf().asHeader()))
                .andExpect(jsonPath("$[*].id", not(hasItem(huerfano.getId()))));
        mvc.perform(get("/api/grupos/" + huerfano.getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
    }

    @Test
    void adminAccedeGlobalmenteYCreaGruposIndependientes() throws Exception {
        String token = token(admin);
        for (String modulo : modulos()) {
            mvc.perform(get("/api/" + modulo + "/" + b.id(modulo)).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
            mvc.perform(put("/api/" + modulo + "/" + b.id(modulo)).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body(modulo, b))).andExpect(status().isOk());
        }
        mvc.perform(get("/api/grupos/" + huerfano.getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
        mvc.perform(post("/api/grupos").session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("codigo", "T-" + UUID.randomUUID().toString().substring(0, 20)))))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void nadiePuedeEliminarFisicamente(String rol) throws Exception {
        String token = token(usuario(rol, sucursalA));
        for (String modulo : modulos()) {
            mvc.perform(delete("/api/" + modulo + "/" + a.id(modulo)).session(session(token)).with(csrf().asHeader())).andExpect(status().isForbidden());
        }
        assertThat(casos.existsById(a.caso().getId())).isTrue();
        assertThat(grupos.existsById(a.grupo().getId())).isTrue();
        assertThat(demandados.existsById(a.demandado().getId())).isTrue();
        assertThat(actuaciones.existsById(a.actuacion().getId())).isTrue();
        assertThat(documentos.existsById(a.documento().getId())).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void tampocoSePuedeEliminarDesdeServicios(String rol) {
        autenticarDirecto(usuario(rol, sucursalA));
        try {
        assertThatThrownBy(() -> casoService.eliminar(a.caso().getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> grupoService.eliminar(a.grupo().getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> demandadoService.eliminar(a.demandado().getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> actuacionService.eliminar(a.actuacion().getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> documentoService.eliminar(a.documento().getId())).isInstanceOf(AccessDeniedException.class);
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    private void autenticarDirecto(Usuario actor) {
        var auth = org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                actor.getId().toString(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_Admin")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void lectoresNoEscribenPorHttpNiInvocandoServicios(String rol) throws Exception {
        var lector = usuario(rol, sucursalA);
        var sesion = session(token(lector));
        for (String modulo : modulos()) {
            for (var solicitud : List.of(post("/api/" + modulo), put("/api/" + modulo + "/" + a.id(modulo)))) {
                mvc.perform(solicitud.session(sesion).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(modulo, a))).andExpect(status().isForbidden());
            }
        }
        autenticarDirecto(lector);
        try {
            assertThat(casoService.obtener(a.caso().getId()).id()).isEqualTo(a.caso().getId());
            assertThat(demandadoService.obtener(a.demandado().getId()).id()).isEqualTo(a.demandado().getId());
            exigirDenegacionEscrituras();
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void vistaPreviaNoEscribeExpedientesDesdeServiciosConTransaccionExistente(String rol) {
        autenticarDirecto(admin);
        var auth = (org.springframework.security.authentication.UsernamePasswordAuthenticationToken)
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        auth.setDetails(new com.ffdl.webjudicial.auth.dto.VistaPreviaDto(true, true,
                roles.findByNombre(rol).orElseThrow().getId(), rol,
                List.of("Asistente", "Asesor legal", "Gerente de sucursal").contains(rol) ? sucursalA.getId() : null, "test"));
        try { exigirDenegacionEscrituras(); }
        finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    private void exigirDenegacionEscrituras() {
            assertThatThrownBy(() -> casoService.crear(null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> casoService.actualizar(a.caso().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> casoService.crearConGrupoNuevo(null, null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> casoService.vincularGrupoNuevo(a.caso().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> registroService.registrar(null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> registroService.vincular(a.caso().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> demandadoService.crear(null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> demandadoService.actualizar(a.demandado().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> grupoService.crear(null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> grupoService.actualizar(a.grupo().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> actuacionService.crear(null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> actuacionService.actualizar(a.actuacion().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> documentoService.crear(null, null, null, null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> documentoService.actualizar(a.documento().getId(), null)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> auditoriaService.crear(null)).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal"})
    void editoresNoEscribenOtraSucursalDesdeServicios(String rol) throws Exception {
        autenticarDirecto(usuario(rol, sucursalA));
        try {
            assertThatThrownBy(() -> casoService.crear(JSON.readValue(casoBody(sucursalB.getId(), null, 99), com.ffdl.webjudicial.casos.dto.CasoDto.class)))
                    .isInstanceOf(AccessDeniedException.class);
            exigirNoEncontrado(() -> casoService.actualizar(b.caso().getId(), JSON.readValue(body("casos", b), com.ffdl.webjudicial.casos.dto.CasoDto.class)));
            exigirNoEncontrado(() -> demandadoService.crear(JSON.readValue(body("demandados", b), com.ffdl.webjudicial.demandados.dto.DemandadoDto.class)));
            exigirNoEncontrado(() -> demandadoService.actualizar(b.demandado().getId(), JSON.readValue(body("demandados", b), com.ffdl.webjudicial.demandados.dto.DemandadoDto.class)));
            exigirNoEncontrado(() -> grupoService.actualizar(b.grupo().getId(), JSON.readValue(body("grupos", b), com.ffdl.webjudicial.grupos.dto.GrupoDto.class)));
            exigirNoEncontrado(() -> actuacionService.crear(JSON.readValue(body("actuaciones", b), com.ffdl.webjudicial.actuaciones.dto.ActuacionDto.class)));
            exigirNoEncontrado(() -> actuacionService.actualizar(b.actuacion().getId(), JSON.readValue(body("actuaciones", b), com.ffdl.webjudicial.actuaciones.dto.ActuacionDto.class)));
            exigirNoEncontrado(() -> documentoService.crear(pdf("Prueba.pdf"), b.caso().getId(),
                    b.demandado().getId(), CATEGORIA_OTRO));
            exigirNoEncontrado(() -> documentoService.actualizar(b.documento().getId(),
                    JSON.readValue(body("documentos", b), DocumentoActualizacionDto.class)));
            exigirNoEncontrado(() -> registroService.vincular(b.caso().getId(), new com.ffdl.webjudicial.casos.dto.VincularGrupoDto(0L,
                    new com.ffdl.webjudicial.casos.dto.GrupoNuevoDto(null, "NUEVO", "Nuevo"))));
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    private void exigirNoEncontrado(org.assertj.core.api.ThrowableAssert.ThrowingCallable operacion) {
        assertThatThrownBy(operacion).isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(404));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void editoresCreanYModificanDesdeServiciosConSucursalValidada(String rol) throws Exception {
        autenticarDirecto(usuario(rol, sucursalA));
        try {
            casoService.actualizar(a.caso().getId(), JSON.readValue(body("casos", a), com.ffdl.webjudicial.casos.dto.CasoDto.class));
            demandadoService.actualizar(a.demandado().getId(), JSON.readValue(body("demandados", a), com.ffdl.webjudicial.demandados.dto.DemandadoDto.class));
            grupoService.actualizar(a.grupo().getId(), JSON.readValue(body("grupos", a), com.ffdl.webjudicial.grupos.dto.GrupoDto.class));
            actuacionService.actualizar(a.actuacion().getId(), JSON.readValue(body("actuaciones", a), com.ffdl.webjudicial.actuaciones.dto.ActuacionDto.class));
            documentoService.actualizar(a.documento().getId(),
                    JSON.readValue(body("documentos", a), DocumentoActualizacionDto.class));
            var entrada = registro(true, 2);
            ((tools.jackson.databind.node.ObjectNode) entrada.get("caso")).put("sucursalId", sucursalA.getId());
            var nuevo = registroService.registrar(JSON.treeToValue(entrada, com.ffdl.webjudicial.casos.dto.RegistroCompletoDto.class));
            assertThat(nuevo.caso().sucursalId()).isEqualTo(sucursalA.getId());
            assertThat(nuevo.grupo()).isNotNull();
            assertThat(nuevo.demandados()).hasSize(2);
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    @Test
    void editorSinSucursalNoTieneAccesoYCambiarSucursalRevocaSesion() throws Exception {
        Usuario editor = usuario("Asesor legal", null);
        String token = token(editor);
        for (String modulo : modulos()) {
            mvc.perform(get("/api/" + modulo).session(session(token)).with(csrf().asHeader())).andExpect(status().isForbidden());
        }
        editor.setSucursal(sucursalA);
        usuarios.saveAndFlush(editor);
        mvc.perform(get("/api/casos/" + a.caso().getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isUnauthorized());
        token = token(editor);
        mvc.perform(get("/api/casos/" + a.caso().getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
        editor.setSucursal(sucursalB);
        usuarios.saveAndFlush(editor);
        mvc.perform(get("/api/casos/" + a.caso().getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isUnauthorized());
        token = token(editor);
        mvc.perform(get("/api/casos/" + a.caso().getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
        mvc.perform(get("/api/casos/" + b.caso().getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk());
    }

    @Test
    void filtrosYReasignacionesNoPermitenAccesoEntreSucursales() throws Exception {
        String token = token(usuario("Asistente", sucursalA));
        for (String modulo : List.of("demandados", "actuaciones", "documentos")) {
            mvc.perform(get("/api/" + modulo).param("casoId", b.caso().getId().toString()).session(session(token)).with(csrf().asHeader()))
                    .andExpect(status().isNotFound());
            mvc.perform(put("/api/" + modulo + "/" + a.id(modulo)).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body(modulo, b))).andExpect(status().isNotFound());
        }
        mvc.perform(put("/api/casos/" + a.caso().getId()).session(session(token)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body("casos", b)))
                .andExpect(status().isForbidden());
        assertThat(demandados.findById(a.demandado().getId()).orElseThrow().getCasoId()).isEqualTo(a.caso().getId());
    }

    @Test
    void edicionDocumentoConservaElArchivoYNoPermiteAccederAlDeOtraSucursal() throws Exception {
        var archivoPropio = pdf("Propio.pdf");
        var propio = mvc.perform(multipart("/api/documentos").file(archivoPropio)
                        .param("casoId", a.caso().getId().toString()).param("categoriaId", String.valueOf(CATEGORIA_OTRO))
                        .session(session(token(admin))).with(csrf().asHeader()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var ajeno = mvc.perform(subirDocumento(b.caso().getId(), b.demandado().getId())
                        .session(session(token(admin))).with(csrf().asHeader()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var original = JSON.readTree(propio);
        var otro = JSON.readTree(ajeno);
        var entrada = JSON.createObjectNode().put("casoId", a.caso().getId()).put("nombre", "Renombrado.pdf")
                .put("categoriaId", CATEGORIA_OTRO).put("version", original.get("version").asLong())
                .put("ruta", otro.get("ruta").asText()).put("tipo", "text/plain").put("tamanoBytes", 1)
                .put("subidoPor", -1).put("subidoEn", "2000-01-01T00:00:00");
        var sesion = session(token(usuario("Asistente", sucursalA)));
        var pathPropio = "/api/documentos/" + original.get("id").asInt();
        mvc.perform(put(pathPropio).session(sesion).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value("Renombrado.pdf"))
                .andExpect(jsonPath("$.ruta").value(original.get("ruta").asText()))
                .andExpect(jsonPath("$.tipo").value(MediaType.APPLICATION_PDF_VALUE))
                .andExpect(jsonPath("$.tamanoBytes").value(archivoPropio.getSize()))
                .andExpect(jsonPath("$.subidoPor").value(admin.getId()))
                .andExpect(jsonPath("$.subidoEn").value(original.get("subidoEn").asText()));
        mvc.perform(get(pathPropio + "/descargar").session(sesion))
                .andExpect(status().isOk()).andExpect(content().bytes(archivoPropio.getBytes()));
        for (String operacion : List.of("/ver", "/descargar")) {
            mvc.perform(get("/api/documentos/" + otro.get("id").asInt() + operacion).session(sesion))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void grupoAjenoOHuerfanoNoSePuedeVincularNiModificar() throws Exception {
        String token = token(usuario("Asistente", sucursalA));
        for (Grupo grupo : List.of(b.grupo(), huerfano)) {
            mvc.perform(get("/api/grupos/" + grupo.getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
            mvc.perform(put("/api/grupos/" + grupo.getId()).session(session(token)).with(csrf().asHeader())
                            .contentType(MediaType.APPLICATION_JSON).content(body("grupos", a))).andExpect(status().isNotFound());
            mvc.perform(post("/api/casos").session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                            .content(casoBody(null, grupo.getId(), 5))).andExpect(status().isNotFound());
        }
        mvc.perform(put("/api/casos/" + a.caso().getId()).session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(casoBody(null, huerfano.getId(), 1))).andExpect(status().isForbidden());
    }

    @Test
    void editorConservaElGrupoOmitidoYNoPuedeDesvincularlo() throws Exception {
        var sesion = session(token(usuario("Asistente", sucursalA)));
        String path = "/api/casos/" + a.caso().getId();
        var entrada = (tools.jackson.databind.node.ObjectNode) JSON.readTree(casoBody(null, null, a.caso().getCorrelativo()));
        entrada.put("version", a.caso().getVersion());
        mvc.perform(put(path).session(sesion).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(entrada.putNull("grupoId"))))
                .andExpect(status().isForbidden());
        entrada.remove("grupoId");
        mvc.perform(put(path).session(sesion).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.grupoId").value(a.grupo().getId()));
    }

    @Test
    void demandadoDebePertenecerAlCasoInclusoDentroDeLaMismaSucursal() throws Exception {
        String token = token(usuario("Asesor legal", sucursalA));
        Caso otroCaso = casos.save(new Caso(sucursalA, 2, LocalDate.now()));
        otroCaso.setDemandaPresentada(false);
        mvc.perform(subirDocumento(otroCaso.getId(), a.demandado().getId())
                .session(session(token)).with(csrf().asHeader())).andExpect(status().isForbidden());
        mvc.perform(subirDocumento(a.caso().getId(), b.demandado().getId())
                .session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
    }

    @Test
    void noTrasladaDemandadoConReferenciasNiMuestraRelacionesAnterioresInconsistentes() throws Exception {
        String token = token(usuario("Asesor legal", sucursalA));
        Caso otroCaso = casos.save(new Caso(sucursalA, 2, LocalDate.now()));
        otroCaso.setDemandaPresentada(false);
        mvc.perform(put("/api/demandados/" + a.demandado().getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                                Map.of("casoId", otroCaso.getId(), "nombre", "Prueba")))).andExpect(status().isConflict());
        Actuacion invalida = actuaciones.save(new Actuacion(a.caso().getId(), b.demandado().getId(), LocalDate.now(), "Prueba", admin.getId()));
        Documento invalido = documentoHistorico(a.caso().getId(), b.demandado().getId());
        mvc.perform(get("/api/actuaciones").session(session(token)).with(csrf().asHeader())).andExpect(jsonPath("$[*].id", not(hasItem(invalida.getId()))));
        mvc.perform(get("/api/documentos").session(session(token)).with(csrf().asHeader())).andExpect(jsonPath("$[*].id", not(hasItem(invalido.getId()))));
        mvc.perform(get("/api/actuaciones/" + invalida.getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
        mvc.perform(get("/api/documentos/" + invalido.getId()).session(session(token)).with(csrf().asHeader())).andExpect(status().isNotFound());
    }

    private List<String> modulos() { return List.of("casos", "grupos", "demandados", "actuaciones", "documentos"); }

    @ParameterizedTest
    @ValueSource(strings = {"casos", "demandados", "grupos"})
    void httpRechazaVersionAntiguaYOmitidaSinModificacionesParciales(String modulo) throws Exception {
        String contenido = body(modulo, a);
        String autorizacion = token(admin);
        mvc.perform(put("/api/" + modulo + "/" + a.id(modulo)).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(contenido))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        long registros = auditoria.count();
        mvc.perform(put("/api/" + modulo + "/" + a.id(modulo)).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(contenido))
                .andExpect(status().isConflict());
        var sinVersion = (tools.jackson.databind.node.ObjectNode) JSON.readTree(contenido);
        sinVersion.remove("version");
        mvc.perform(put("/api/" + modulo + "/" + a.id(modulo)).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(sinVersion)))
                .andExpect(status().isBadRequest());
        assertThat(auditoria.count()).isEqualTo(registros);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void casosAuditanCreacionYModificacionConActorDeSesionYTimestampDelServidor(String rol) throws Exception {
        Usuario actor = usuario(rol, sucursalA);
        var contenido = (tools.jackson.databind.node.ObjectNode) JSON.readTree(casoBody(sucursalA.getId(), null, 3));
        contenido.put("usuarioId", admin.getId()).put("actualizadoEn", "2000-01-01T00:00:00");
        String respuesta = mvc.perform(post("/api/casos").session(session(token(actor))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JSON.readTree(respuesta).get("id").asInt();
        casos.flush();
        Caso caso = casos.findById(id).orElseThrow();
        assertThat(caso.getActualizadoEn()).isNotNull().isAfter(java.time.LocalDateTime.of(2000, 1, 1, 0, 0));
        var creaciones = auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", id);
        assertThat(creaciones).hasSize(1);
        assertThat(creaciones.getFirst().getUsuario().getId()).isEqualTo(actor.getId());
        assertThat(creaciones.getFirst().getAccion()).isEqualTo("CREAR");
        assertThat(creaciones.getFirst().getValorAnterior()).isNull();
        assertThat(creaciones.getFirst().getValorNuevo()).containsEntry("estadoId", null);
        contenido.put("correlativo", caso.getCorrelativo()).put("demandaPresentada", true).put("fechaPresentacionDemanda", "2026-01-01")
                .put("conLugar", true).put("cancelado", true).put("desistido", true).put("archivado", true);
        mvc.perform(put("/api/casos/" + id).session(session(token(actor))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isOk());
        casos.flush();
        var registros = auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", id);
        assertThat(registros).hasSize(2);
        var cambio = registros.stream().filter(r -> r.getAccion().equals("MODIFICAR")).findFirst().orElseThrow();
        assertThat(cambio.getUsuario().getId()).isEqualTo(actor.getId());
        for (String campo : List.of("demandaPresentada", "conLugar", "cancelado", "desistido", "archivado")) {
            assertThat(cambio.getValorAnterior()).containsEntry(campo, false);
            assertThat(cambio.getValorNuevo()).containsEntry(campo, true);
        }
        assertThat(cambio.getValorAnterior()).containsEntry("fechaPresentacionDemanda", null);
        assertThat(cambio.getValorNuevo()).containsEntry("fechaPresentacionDemanda", "2026-01-01");
        assertThat(caso.getEstado()).isNull();
        contenido.put("version", caso.getVersion());
        mvc.perform(put("/api/casos/" + id).session(session(token(actor))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isOk());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", id)).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Gerencia general", "Auditoria", "Jefe de operaciones"})
    void lectoresGlobalesNoEscribenCasosNiAuditoria(String rol) throws Exception {
        String autorizacion = token(usuario(rol, null));
        long registros = auditoria.count();
        mvc.perform(post("/api/casos").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(casoBody(sucursalA.getId(), null, 3)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/casos/" + a.caso().getId()).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body("casos", a)))
                .andExpect(status().isForbidden());
        assertThat(auditoria.count()).isEqualTo(registros);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREAR", "MODIFICAR"})
    void auditoriaDeCasoObligatoriaRevierteCreacionOEdicion(String accion) throws Exception {
        var registroId = new java.util.concurrent.atomic.AtomicReference<Integer>();
        org.mockito.Mockito.doAnswer(invocacion -> {
            registroId.set(((com.ffdl.webjudicial.auditoria.dto.AuditoriaDto) invocacion.getArgument(0)).registroId());
            invocacion.callRealMethod();
            throw new IllegalStateException("Fallo de auditoria de caso simulado");
        }).when(auditoriaService).crear(org.mockito.ArgumentMatchers.any());
        var solicitud = accion.equals("CREAR") ? post("/api/casos") : put("/api/casos/" + a.caso().getId());
        var contenido = (tools.jackson.databind.node.ObjectNode) JSON.readTree(casoBody(sucursalA.getId(),
                accion.equals("CREAR") ? null : a.grupo().getId(), accion.equals("CREAR") ? 3 : 1));
        contenido.put("archivado", true);
        assertThatThrownBy(() -> mvc.perform(solicitud.session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido))))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        org.springframework.test.context.transaction.TestTransaction.flagForRollback();
        org.springframework.test.context.transaction.TestTransaction.end();
        assertThat(registroId.get()).isNotNull();
        assertThat(casos.existsById(registroId.get())).isFalse();
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", registroId.get())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void historialIndividualIncluyeGeneralesPeroNoOtrosDemandados(String rol) throws Exception {
        a.actuacion().setFecha(LocalDate.of(2026, 1, 1));
        Actuacion general = actuaciones.save(new Actuacion(a.caso().getId(), null, LocalDate.of(2026, 1, 2), "General", admin.getId()));
        Demandado otro = demandados.save(new Demandado(a.caso().getId(), "Otro demandado"));
        Actuacion individualOtro = actuaciones.save(new Actuacion(a.caso().getId(), otro.getId(), general.getFecha(), "De otro", admin.getId()));
        Actuacion individual = actuaciones.save(new Actuacion(a.caso().getId(), a.demandado().getId(), general.getFecha(), "Individual", admin.getId()));
        String autorizacion = token(usuario(rol, sucursalA));
        mvc.perform(get("/api/actuaciones").param("demandadoId", a.demandado().getId().toString())
                        .session(session(autorizacion)).with(csrf().asHeader()))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(individual.getId()))
                .andExpect(jsonPath("$[1].id").value(general.getId()))
                .andExpect(jsonPath("$[*].id", not(hasItem(individualOtro.getId()))));
        mvc.perform(get("/api/actuaciones").param("casoId", a.caso().getId().toString())
                        .session(session(autorizacion)).with(csrf().asHeader()))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(4)));
        boolean global = List.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones").contains(rol);
        mvc.perform(get("/api/actuaciones").param("demandadoId", b.demandado().getId().toString())
                        .session(session(autorizacion)).with(csrf().asHeader())).andExpect(status().is(global ? 200 : 404));
    }

    @Test
    void historialNoAceptaDemandadoDeOtroCasoNiIdsInexistentes() throws Exception {
        String autorizacion = token(admin);
        mvc.perform(get("/api/actuaciones").param("casoId", a.caso().getId().toString())
                        .param("demandadoId", b.demandado().getId().toString()).session(session(autorizacion)).with(csrf().asHeader()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/actuaciones").param("demandadoId", "2147483647")
                        .session(session(autorizacion)).with(csrf().asHeader())).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SIN_DEMANDADO", "CON_DEMANDADO"})
    void registraYModificaActuacionesConAuditoriaSinAceptarAutorDelCliente(String tipo) throws Exception {
        Usuario editor = usuario("Asistente", sucursalA);
        var contenido = JSON.createObjectNode().put("casoId", a.caso().getId()).put("fecha", "2026-01-02")
                .put("descripcion", "Creada").put("usuarioId", admin.getId());
        if (tipo.equals("CON_DEMANDADO")) contenido.put("demandadoId", b.demandado().getId());
        String respuesta = mvc.perform(post("/api/actuaciones").session(session(token(editor))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.usuarioId").value(editor.getId()))
                .andReturn().getResponse().getContentAsString();
        int id = JSON.readTree(respuesta).get("id").asInt();
        assertThat(JSON.readTree(respuesta).get("demandadoId").isNull()).isTrue();
        contenido.put("descripcion", "Editada").put("version", JSON.readTree(respuesta).get("version").asLong());
        mvc.perform(put("/api/actuaciones/" + id).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.usuarioId").value(editor.getId()));
        var registros = auditoria.findByTablaAndRegistroIdOrderByFechaDesc("actuaciones", id);
        assertThat(registros).hasSize(2);
        var creacion = registros.stream().filter(r -> r.getAccion().equals("CREAR")).findFirst().orElseThrow();
        var edicion = registros.stream().filter(r -> r.getAccion().equals("MODIFICAR")).findFirst().orElseThrow();
        assertThat(creacion.getUsuario().getId()).isEqualTo(editor.getId());
        assertThat(creacion.getValorAnterior()).isNull();
        assertThat(edicion.getUsuario().getId()).isEqualTo(admin.getId());
        assertThat(edicion.getValorAnterior()).containsEntry("descripcion", "Creada");
        assertThat(edicion.getValorNuevo()).containsEntry("descripcion", "Editada");
        assertThat(edicion.getValorNuevo().get("demandadoId")).isNull();
    }

    @Test
    void putDeActuacionSinCambiosConservaVersionAutorYAuditoria() throws Exception {
        var original = a.actuacion();
        var entrada = JSON.createObjectNode().put("casoId", original.getCasoId())
                .putNull("demandadoId").put("fecha", original.getFecha().toString())
                .put("descripcion", original.getDescripcion()).put("version", original.getVersion());
        var sesion = session(token(usuario("Asistente", sucursalA)));
        String ruta = "/api/actuaciones/" + original.getId();
        mvc.perform(put(ruta).session(sesion).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(original.getVersion()))
                .andExpect(jsonPath("$.demandadoId").value(original.getDemandadoId()))
                .andExpect(jsonPath("$.usuarioId").value(original.getUsuarioId()))
                .andExpect(jsonPath("$.fecha").value(original.getFecha().toString()))
                .andExpect(jsonPath("$.descripcion").value(original.getDescripcion()));
        entrada.put("version", original.getVersion() + 1L);
        mvc.perform(put(ruta).session(sesion).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isConflict());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("actuaciones", original.getId())).isEmpty();
    }

    @Test
    void edicionHttpPreservaVinculoHistoricoYAutor() throws Exception {
        var original = a.actuacion();
        var entrada = JSON.createObjectNode().put("casoId", original.getCasoId())
                .putNull("demandadoId").put("fecha", "2026-01-02")
                .put("descripcion", "Edición histórica").put("version", original.getVersion());
        mvc.perform(put("/api/actuaciones/" + original.getId())
                        .session(session(token(usuario("Asistente", sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("demandadoId").value(a.demandado().getId()))
                .andExpect(jsonPath("usuarioId").value(original.getUsuarioId()))
                .andExpect(jsonPath("fecha").value("2026-01-02"));
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("actuaciones", original.getId()))
                .singleElement().satisfies(evento -> {
                    assertThat(evento.getValorAnterior()).containsEntry("demandadoId", a.demandado().getId());
                    assertThat(evento.getValorNuevo()).containsEntry("demandadoId", a.demandado().getId());
                });
    }

    @Test
    void actuacionInvalidaNoGeneraRegistroNiAuditoria() throws Exception {
        long cantidad = actuaciones.count(), registros = auditoria.count();
        var contenido = Map.of("casoId", a.caso().getId(), "fecha", "2026-01-01", "descripcion", "  ");
        mvc.perform(post("/api/actuaciones").session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isBadRequest());
        assertThat(actuaciones.count()).isEqualTo(cantidad);
        assertThat(auditoria.count()).isEqualTo(registros);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREAR", "MODIFICAR"})
    void falloAuditoriaDeActuacionRevierteLaOperacion(String accion) throws Exception {
        Integer originalId = a.actuacion().getId();
        var registroId = new java.util.concurrent.atomic.AtomicReference<Integer>();
        org.mockito.Mockito.doAnswer(invocacion -> {
            registroId.set(((com.ffdl.webjudicial.auditoria.dto.AuditoriaDto) invocacion.getArgument(0)).registroId());
            invocacion.callRealMethod();
            throw new IllegalStateException("Fallo simulado de auditoria de actuacion");
        }).when(auditoriaService).crear(org.mockito.ArgumentMatchers.any());
        var solicitud = accion.equals("CREAR") ? post("/api/actuaciones") : put("/api/actuaciones/" + originalId);
        assertThatThrownBy(() -> mvc.perform(solicitud.session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body("actuaciones", a))))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        org.springframework.test.context.transaction.TestTransaction.flagForRollback();
        org.springframework.test.context.transaction.TestTransaction.end();
        assertThat(actuaciones.existsById(originalId)).isFalse();
        assertThat(registroId.get()).isNotNull();
        assertThat(actuaciones.existsById(registroId.get())).isFalse();
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("actuaciones", registroId.get())).isEmpty();
    }

    @Test
    void trasladoAdminConservaRelacionesYAjustaAccesoConAuditoria() throws Exception {
        b.caso().setCorrelativo(2);
        a.caso().setNoExpediente("EXP-ORIGINAL");
        casos.flush();
        var contenido = (tools.jackson.databind.node.ObjectNode) JSON.readTree(body("casos", a));
        contenido.put("sucursalId", sucursalB.getId()).put("noExpediente", "EXP-ORIGINAL");
        mvc.perform(put("/api/casos/" + a.caso().getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isOk());
        casos.flush();
        assertThat(a.caso().getSucursal().getId()).isEqualTo(sucursalB.getId());
        assertThat(a.caso().getCorrelativo()).isEqualTo(1);
        assertThat(a.caso().getNoExpediente()).isEqualTo("EXP-ORIGINAL");
        assertThat(a.caso().getGrupo()).isEqualTo(a.grupo());
        assertThat(a.demandado().getCasoId()).isEqualTo(a.caso().getId());
        for (String modulo : modulos()) {
            mvc.perform(get("/api/" + modulo + "/" + a.id(modulo))
                            .session(session(token(usuario("Asistente", sucursalA)))).with(csrf().asHeader()))
                    .andExpect(status().isNotFound());
            mvc.perform(get("/api/" + modulo + "/" + a.id(modulo))
                            .session(session(token(usuario("Asistente", sucursalB)))).with(csrf().asHeader()))
                    .andExpect(status().isOk());
        }
        var registros = auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", a.caso().getId());
        assertThat(registros).hasSize(1);
        assertThat(registros.getFirst().getUsuario().getId()).isEqualTo(admin.getId());
        assertThat(registros.getFirst().getValorAnterior()).containsEntry("sucursalId", sucursalA.getId());
        assertThat(registros.getFirst().getValorNuevo()).containsEntry("sucursalId", sucursalB.getId());
    }

    @Test
    void correlativoDuplicadoEnDestinoNoTrasladaNiAudita() throws Exception {
        var contenido = (tools.jackson.databind.node.ObjectNode) JSON.readTree(body("casos", a));
        contenido.put("sucursalId", sucursalB.getId());
        mvc.perform(put("/api/casos/" + a.caso().getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido)))
                .andExpect(status().isConflict());
        assertThat(a.caso().getSucursal().getId()).isEqualTo(sucursalA.getId());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", a.caso().getId())).isEmpty();
    }

    @Test
    void falloDeAuditoriaRevierteLaTransaccionCompleta() throws Exception {
        b.caso().setCorrelativo(2);
        casos.flush();
        Integer casoId = a.caso().getId();
        org.mockito.Mockito.doAnswer(invocacion -> {
            invocacion.callRealMethod();
            throw new IllegalStateException("Fallo simulado despues de registrar auditoria");
        }).when(auditoriaService).crear(org.mockito.ArgumentMatchers.any());
        var contenido = (tools.jackson.databind.node.ObjectNode) JSON.readTree(body("casos", a));
        contenido.put("sucursalId", sucursalB.getId());
        assertThatThrownBy(() -> mvc.perform(put("/api/casos/" + casoId).session(session(token(admin))).with(csrf().asHeader())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(contenido))))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        org.springframework.test.context.transaction.TestTransaction.flagForRollback();
        org.springframework.test.context.transaction.TestTransaction.end();
        // Tambien las fixtures pertenecen a la transaccion revertida.
        assertThat(casos.existsById(casoId)).isFalse();
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", casoId)).isEmpty();
    }

    @Test
    void adminCambiaDemandadoSinReferenciasDentroDeSucursalYAudita() throws Exception {
        Caso destino = casos.save(new Caso(sucursalA, 2, LocalDate.now()));
        destino.setDemandaPresentada(false);
        assertThat(a.caso().isDemandaPresentada()).isFalse();
        assertThat(a.caso().getFechaPresentacionDemanda()).isNull();
        assertThat(destino.isDemandaPresentada()).isFalse();
        assertThat(destino.getFechaPresentacionDemanda()).isNull();
        Demandado libre = demandados.save(new Demandado(a.caso().getId(), "Sin referencias"));
        mvc.perform(put("/api/demandados/" + libre.getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                                Map.of("casoId", destino.getId(), "nombre", "Sin referencias", "version", 0))))
                .andExpect(status().isOk());
        demandados.flush();
        assertThat(libre.getCasoId()).isEqualTo(destino.getId());
        var registros = auditoria.findByTablaAndRegistroIdOrderByFechaDesc("demandados", libre.getId());
        assertThat(registros).hasSize(1);
        assertThat(registros.getFirst().getUsuario().getId()).isEqualTo(admin.getId());
        assertThat(registros.getFirst().getAccion()).isEqualTo("CAMBIO_CASO");
        assertThat(registros.getFirst().getValorAnterior()).containsEntry("casoId", a.caso().getId());
        assertThat(registros.getFirst().getValorNuevo()).containsEntry("casoId", destino.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuacion", "documento", "otraSucursal"})
    void adminNoPuedeReasignarDemandadoConReferenciasOEntreSucursales(String condicion) throws Exception {
        Caso destino = casos.save(new Caso(condicion.equals("otraSucursal") ? sucursalB : sucursalA,
                2, LocalDate.now()));
        destino.setDemandaPresentada(false);
        Demandado libre = demandados.save(new Demandado(a.caso().getId(), "Prueba de integridad"));
        if (condicion.equals("actuacion")) {
            actuaciones.save(new Actuacion(a.caso().getId(), libre.getId(), LocalDate.now(), "Prueba", admin.getId()));
        }
        if (condicion.equals("documento")) {
            documentoHistorico(a.caso().getId(), libre.getId());
        }
        mvc.perform(put("/api/demandados/" + libre.getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                                Map.of("casoId", destino.getId(), "nombre", "Prueba de integridad"))))
                .andExpect(status().isConflict());
        assertThat(libre.getCasoId()).isEqualTo(a.caso().getId());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("demandados", libre.getId())).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"origen,true,false", "destino,true,false",
            "origen,false,true", "destino,false,true"})
    void rechazaReasignacionSiHayPresentacionOFechaSinCambiosParciales(
            String caso, boolean presentada, boolean conFecha) throws Exception {
        Caso destino = casos.save(new Caso(sucursalA, 2, LocalDate.now()));
        destino.setDemandaPresentada(false);
        Caso afectado = caso.equals("origen") ? a.caso() : destino;
        afectado.setDemandaPresentada(presentada);
        afectado.setFechaPresentacionDemanda(conFecha ? LocalDate.of(2026, 1, 1) : null);
        Demandado libre = demandados.save(new Demandado(a.caso().getId(), "Nombre original"));
        casos.flush();
        mvc.perform(put("/api/demandados/" + libre.getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                                Map.of("casoId", destino.getId(), "nombre", "No debe guardarse", "capital", 999))))
                .andExpect(status().isConflict());
        demandados.flush();
        Demandado conservado = demandados.findById(libre.getId()).orElseThrow();
        assertThat(conservado.getCasoId()).isEqualTo(a.caso().getId());
        assertThat(conservado.getNombre()).isEqualTo("Nombre original");
        assertThat(conservado.getCapital()).isEqualByComparingTo(java.math.BigDecimal.ZERO);
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("demandados", libre.getId())).isEmpty();
    }

    @Test
    void falloDeAuditoriaAlReasignarDemandadoRevierteDatosYRegistro() throws Exception {
        Caso destino = casos.save(new Caso(sucursalA, 2, LocalDate.now()));
        destino.setDemandaPresentada(false);
        Demandado libre = demandados.save(new Demandado(a.caso().getId(), "Sin referencias"));
        Integer id = libre.getId();
        org.mockito.Mockito.doAnswer(invocacion -> {
            invocacion.callRealMethod();
            throw new IllegalStateException("Fallo de auditoria simulado");
        }).when(auditoriaService).crear(org.mockito.ArgumentMatchers.any());
        assertThatThrownBy(() -> mvc.perform(put("/api/demandados/" + id).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                                Map.of("casoId", destino.getId(), "nombre", "Cambio", "version", 0)))))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        org.springframework.test.context.transaction.TestTransaction.flagForRollback();
        org.springframework.test.context.transaction.TestTransaction.end();
        // Las fixtures se revierten junto con la reasignacion y el registro de auditoria.
        assertThat(demandados.existsById(id)).isFalse();
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("demandados", id)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void soloAdminPuedeCambiarCasoDeDemandado(String rol) throws Exception {
        Caso destino = casos.save(new Caso(sucursalA, 2, LocalDate.now()));
        destino.setDemandaPresentada(false);
        Demandado libre = demandados.save(new Demandado(a.caso().getId(), "Sin referencias"));
        mvc.perform(put("/api/demandados/" + libre.getId()).session(session(token(usuario(rol, sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                                Map.of("casoId", destino.getId(), "nombre", "Sin referencias"))))
                .andExpect(status().isForbidden());
        assertThat(libre.getCasoId()).isEqualTo(a.caso().getId());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("demandados", libre.getId())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String rol) throws Exception {
        boolean global = List.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones").contains(rol);
        for (Sucursal sede : List.of(sucursalA, sucursalB)) {
            String autorizacion = token(usuario(rol, global ? null : sede));
            Datos propios = sede == sucursalA ? a : b;
            Datos ajenos = sede == sucursalA ? b : a;
            for (String modulo : modulos()) {
                mvc.perform(get("/api/" + modulo + "/" + propios.id(modulo)).session(session(autorizacion)).with(csrf().asHeader()))
                        .andExpect(status().isOk());
                mvc.perform(get("/api/" + modulo + "/" + ajenos.id(modulo)).session(session(autorizacion)).with(csrf().asHeader()))
                        .andExpect(status().is(global ? 200 : 404));
            }
        }
    }

    @Test
    void finanzasHttpCalculaIgnoraManipulacionYSeparaDemandados() throws Exception {
        String autorizacion = token(usuario("Asistente", sucursalA));
        var entrada = JSON.createObjectNode().put("casoId", a.caso().getId()).put("nombre", "Finanzas")
                .put("capital", 10.05).put("gastosAdministrativos", 0).put("mora", 0)
                .put("gastosCobranza", 0).put("edictos", 2).put("montoDemanda", 999)
                .put("saldoSistema", -999).put("costasProcesales", 500).put("totalCobrar", -999);
        String respuesta = mvc.perform(post("/api/demandados").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isCreated()).andExpect(jsonPath("saldoSistema").value(10.05))
                .andExpect(jsonPath("gastosCobranza").value(350))
                .andExpect(jsonPath("costasProcesales").value(500)).andExpect(jsonPath("totalCobrar").value(862.05))
                .andExpect(jsonPath("montoDemanda").value(862.05)).andReturn().getResponse().getContentAsString();
        int id = JSON.readTree(respuesta).get("id").asInt();
        entrada.put("capital", 100).put("version", 0).put("gastosCobranza", "valor no monetario");
        mvc.perform(put("/api/demandados/" + id).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("saldoSistema").value(100))
                .andExpect(jsonPath("gastosCobranza").value(350))
                .andExpect(jsonPath("costasProcesales").value(500)).andExpect(jsonPath("totalCobrar").value(952));
        mvc.perform(get("/api/demandados/" + id).session(session(autorizacion)).with(csrf().asHeader()))
                .andExpect(status().isOk()).andExpect(jsonPath("totalCobrar").value(952));
        assertThat(demandados.findById(a.demandado().getId()).orElseThrow().getCapital()).isEqualByComparingTo("0");
        assertThat(demandados.findById(b.demandado().getId()).orElseThrow().getCapital()).isEqualByComparingTo("0");
    }

    @Test
    void historicoConservaDerivadosEnConsultaYEdicionNoFinanciera() throws Exception {
        a.demandado().setCapital(new java.math.BigDecimal("100.00"));
        a.demandado().setSaldoSistema(new java.math.BigDecimal("777.00"));
        a.demandado().setCostasProcesales(new java.math.BigDecimal("33.00"));
        a.demandado().setOrigenDatos("LEGACY");
        demandados.flush();
        Long version = a.demandado().getVersion();
        String autorizacion = token(admin);
        mvc.perform(get("/api/demandados/" + a.demandado().getId()).session(session(autorizacion)).with(csrf().asHeader()))
                .andExpect(status().isOk()).andExpect(jsonPath("saldoSistema").value(777))
                .andExpect(jsonPath("totalCobrar").value(810));
        mvc.perform(get("/api/demandados").param("casoId", a.caso().getId().toString()).session(session(autorizacion)).with(csrf().asHeader()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].totalCobrar").value(810));
        assertThat(a.demandado().getVersion()).isEqualTo(version);
        var entrada = JSON.createObjectNode().put("casoId", a.caso().getId()).put("nombre", "Solo nombre")
                .put("capital", 100).put("version", version).put("saldoSistema", 1)
                .put("origenDatos", "OTRO").put("gastosCobranza", 350);
        mvc.perform(put("/api/demandados/" + a.demandado().getId()).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("saldoSistema").value(777))
                .andExpect(jsonPath("gastosCobranza").value(0))
                .andExpect(jsonPath("costasProcesales").value(33)).andExpect(jsonPath("totalCobrar").value(810));
        entrada.put("capital", 200).put("version", a.demandado().getVersion());
        mvc.perform(put("/api/demandados/" + a.demandado().getId()).session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("saldoSistema").value(200))
                .andExpect(jsonPath("costasProcesales").value(33)).andExpect(jsonPath("totalCobrar").value(233));
    }

    @Test
    void desbordamientoHttpNoInsertaNiModificaParcialmente() throws Exception {
        long cantidad = demandados.count();
        var entrada = JSON.createObjectNode().put("casoId", a.caso().getId()).put("nombre", "No guardar")
                .put("capital", new java.math.BigDecimal("9999999999.99"))
                .put("gastosAdministrativos", 1).put("version", a.demandado().getVersion());
        for (var solicitud : List.of(post("/api/demandados"), put("/api/demandados/" + a.demandado().getId()))) {
            mvc.perform(solicitud.session(session(token(admin))).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON)
                            .content(JSON.writeValueAsString(entrada))).andExpect(status().isBadRequest());
        }
        assertThat(demandados.count()).isEqualTo(cantidad);
        assertThat(a.demandado().getNombre()).isEqualTo("Prueba aislada");
        assertThat(a.demandado().getCapital()).isEqualByComparingTo("0");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void edicionConservaCapitalOmitidoONuloSinConvertirloEnCero(boolean nuloExplicito) throws Exception {
        a.demandado().setCapital(new java.math.BigDecimal("100.00"));
        a.demandado().setGastosAdministrativos(new java.math.BigDecimal("20.00"));
        a.demandado().setMora(new java.math.BigDecimal("5.00"));
        a.demandado().setGastosCobranza(new java.math.BigDecimal("10.00"));
        a.demandado().setEdictos(new java.math.BigDecimal("3.00"));
        a.demandado().setSaldoSistema(new java.math.BigDecimal("777.00"));
        a.demandado().setCostasProcesales(new java.math.BigDecimal("33.00"));
        demandados.flush();
        // Ausencia o null no sustituyen silenciosamente la base histórica por cero.
        var entrada = JSON.createObjectNode().put("casoId", a.caso().getId()).put("nombre", "Editado")
                .put("version", a.demandado().getVersion()).put("gastosAdministrativos", 20)
                .put("mora", 5).put("gastosCobranza", 350).put("edictos", 3);
        if (nuloExplicito) entrada.putNull("capital");
        mvc.perform(put("/api/demandados/" + a.demandado().getId()).session(session(token(admin))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isOk()).andExpect(jsonPath("capital").value(100))
                .andExpect(jsonPath("saldoSistema").value(777)).andExpect(jsonPath("costasProcesales").value(33))
                .andExpect(jsonPath("totalCobrar").value(823));
        demandados.flush();
        var guardado = demandados.findById(a.demandado().getId()).orElseThrow();
        assertThat(guardado.getCapital()).isEqualByComparingTo("100");
        assertThat(guardado.getGastosCobranza()).isEqualByComparingTo("10");
        assertThat(guardado.getSaldoSistema()).isEqualByComparingTo("777");
        assertThat(guardado.getCostasProcesales()).isEqualByComparingTo("33");
    }

    @Test
    void historicoConSaldoNuloExponeTotalNullSinCambiarImportesNiVersion() throws Exception {
        a.demandado().setCapital(new java.math.BigDecimal("100.00"));
        a.demandado().setSaldoSistema(null);
        a.demandado().setCostasProcesales(new java.math.BigDecimal("33.00"));
        a.demandado().setOrigenDatos("LEGACY");
        demandados.flush();
        Long version = a.demandado().getVersion();
        String autorizacion = token(admin);
        for (var solicitud : List.of(get("/api/demandados/" + a.demandado().getId()),
                get("/api/demandados").param("casoId", a.caso().getId().toString()))) {
            String respuesta = mvc.perform(solicitud.session(session(autorizacion)).with(csrf().asHeader()))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            var nodo = JSON.readTree(respuesta);
            if (nodo.isArray()) nodo = nodo.get(0);
            // Distinguir una propiedad null de una propiedad ausente.
            assertThat(nodo.has("totalCobrar")).isTrue();
            assertThat(nodo.get("totalCobrar").isNull()).isTrue();
        }
        demandados.flush();
        assertThat(a.demandado().getVersion()).isEqualTo(version);
        assertThat(a.demandado().getSaldoSistema()).isNull();
        assertThat(a.demandado().getCapital()).isEqualByComparingTo("100");
        assertThat(a.demandado().getCostasProcesales()).isEqualByComparingTo("33");
    }

    private tools.jackson.databind.node.ObjectNode registro(boolean grupal, int cantidad) throws Exception {
        var nodo = JSON.createObjectNode();
        nodo.set("caso", JSON.readTree(casoBody(null, null, 20)));
        if (grupal) nodo.set("grupo", JSON.createObjectNode().put("codigo", "R-" + UUID.randomUUID()).put("nombre", "Grupo nuevo"));
        // Codigo maximo 30 caracteres.
        if (grupal) ((tools.jackson.databind.node.ObjectNode) nodo.get("grupo")).put("codigo", "R" + UUID.randomUUID().toString().substring(0, 20));
        var lista = nodo.putArray("demandados");
        for (int i = 0; i < cantidad; i++) lista.addObject().put("nombre", "Demandado " + i)
                .put("capital", 100 + i).put("gastosAdministrativos", 20).put("mora", 5)
                .put("gastosCobranza", 10).put("edictos", 3).put("montoDemanda", 999)
                .put("saldoSistema", 1).put("costasProcesales", 1).put("totalCobrar", 1);
        return nodo;
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void registroIndividualConservaPermisosDeCreacion(String rol) throws Exception {
        var entrada = registro(false, 1);
        if (rol.equals("Admin")) ((tools.jackson.databind.node.ObjectNode) entrada.get("caso")).put("sucursalId", sucursalB.getId());
        mvc.perform(post("/api/casos/registro-completo").session(session(token(usuario(rol, sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isCreated()).andExpect(jsonPath("caso.sucursalId").value(rol.equals("Admin") ? sucursalB.getId() : sucursalA.getId()))
                .andExpect(jsonPath("caso.version").isNumber()).andExpect(jsonPath("grupo").isEmpty())
                .andExpect(jsonPath("demandados.length()").value(1)).andExpect(jsonPath("demandados[0].saldoSistema").value(125))
                .andExpect(jsonPath("demandados[0].gastosCobranza").value(350))
                .andExpect(jsonPath("demandados[0].costasProcesales").value(1)).andExpect(jsonPath("demandados[0].totalCobrar").value(479))
                .andExpect(jsonPath("demandados[0].montoDemanda").value(479)).andExpect(jsonPath("demandados[0].version").isNumber());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void registroGrupalAuditaResultadoFinalSinDuplicarEventos(String rol) throws Exception {
        var actor = usuario(rol, sucursalA);
        var entrada = registro(true, 2);
        ((tools.jackson.databind.node.ObjectNode) entrada.get("demandados").get(1)).remove("gastosCobranza");
        ((tools.jackson.databind.node.ObjectNode) entrada.get("caso")).put("sucursalId", sucursalA.getId());
        String respuesta = mvc.perform(post("/api/casos/registro-completo").session(session(token(actor))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isCreated()).andExpect(jsonPath("demandados.length()").value(2))
                .andExpect(jsonPath("demandados[0].gastosCobranza").value(350))
                .andExpect(jsonPath("demandados[1].gastosCobranza").value(350))
                .andExpect(jsonPath("demandados[0].totalCobrar").value(479))
                .andExpect(jsonPath("demandados[1].totalCobrar").value(480))
                .andExpect(jsonPath("grupo.version").isNumber()).andReturn().getResponse().getContentAsString();
        var resultado = JSON.readTree(respuesta);
        int casoId = resultado.get("caso").get("id").asInt(), grupoId = resultado.get("grupo").get("id").asInt();
        assertThat(resultado.get("caso").get("grupoId").asInt()).isEqualTo(grupoId);
        assertThat(casos.resumenVisibles(false, sucursalA.getId()))
                .filteredOn(resumen -> resumen.getCasoId().equals(casoId)).singleElement()
                .satisfies(resumen -> assertThat(resumen.getTotalACobrar()).isEqualByComparingTo("959.00"));
        var eventosCaso = auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", casoId);
        assertThat(eventosCaso).hasSize(2).allSatisfy(e -> assertThat(e.getUsuario().getId()).isEqualTo(actor.getId()));
        assertThat(eventosCaso.stream().filter(e -> e.getAccion().equals("CREAR")).findFirst().orElseThrow().getValorNuevo())
                .containsEntry("grupoId", grupoId);
        assertThat(eventosCaso.stream().filter(e -> e.getAccion().equals("VINCULAR_GRUPO")).count()).isEqualTo(1);
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("grupos", grupoId)).singleElement()
                .satisfies(e -> assertThat(e.getUsuario().getId()).isEqualTo(actor.getId()));
        for (var persona : resultado.get("demandados")) {
            assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("demandados", persona.get("id").asInt())).singleElement()
                    .satisfies(e -> assertThat(e.getAccion()).isEqualTo("CREAR"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void otrosRolesNoCreanGruposMedianteRutasNuevas(String rol) throws Exception {
        mvc.perform(post("/api/casos/registro-completo").session(session(token(usuario(rol, sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(registro(true, 1))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/casos/" + a.caso().getId() + "/grupo").session(session(token(usuario(rol, sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"versionCaso\":0,\"grupo\":{\"codigo\":\"X\",\"nombre\":\"X\"}}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void registroCompletoAplicaCostasAutomaticasYRespetaCostasIndicadasPorPersona() throws Exception {
        var entrada = registro(true, 2);
        var personas = (tools.jackson.databind.node.ArrayNode) entrada.get("demandados");
        for (var persona : personas) {
            ((tools.jackson.databind.node.ObjectNode) persona)
                    .put("capital", new java.math.BigDecimal("4800.05"))
                    .put("gastosAdministrativos", 100).put("mora", 100).put("edictos", 0);
        }
        ((tools.jackson.databind.node.ObjectNode) personas.get(0)).remove("costasProcesales");
        ((tools.jackson.databind.node.ObjectNode) personas.get(1)).put("costasProcesales", 0);
        mvc.perform(post("/api/casos/registro-completo")
                        .session(session(token(usuario("Asistente", sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.demandados[0].saldoSistema").value(5000.05))
                .andExpect(jsonPath("$.demandados[0].costasProcesales").value(500.01))
                .andExpect(jsonPath("$.demandados[0].gastosCobranza").value(350))
                .andExpect(jsonPath("$.demandados[0].totalCobrar").value(5850.06))
                .andExpect(jsonPath("$.demandados[1].costasProcesales").value(0))
                .andExpect(jsonPath("$.demandados[1].gastosCobranza").value(350))
                .andExpect(jsonPath("$.demandados[1].totalCobrar").value(5350.05));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sinDemandados", "variosSinGrupo", "grupoExistente", "casoDemandado", "idGrupo", "codigoDuplicado", "sucursalAjena", "nombreGrupo"})
    void registroRechazaEntradasInconsistentesSinCrearFilas(String condicion) throws Exception {
        var entrada = registro(true, 2);
        int esperado = 400;
        switch (condicion) {
            case "sinDemandados" -> entrada.putArray("demandados");
            case "variosSinGrupo" -> entrada.remove("grupo");
            case "grupoExistente" -> ((tools.jackson.databind.node.ObjectNode) entrada.get("caso")).put("grupoId", huerfano.getId());
            case "casoDemandado" -> ((tools.jackson.databind.node.ObjectNode) entrada.get("demandados").get(0)).put("casoId", b.caso().getId());
            case "idGrupo" -> ((tools.jackson.databind.node.ObjectNode) entrada.get("grupo")).put("id", huerfano.getId());
            case "codigoDuplicado" -> { ((tools.jackson.databind.node.ObjectNode) entrada.get("grupo")).put("codigo", a.grupo().getCodigo()); esperado = 409; }
            case "sucursalAjena" -> { ((tools.jackson.databind.node.ObjectNode) entrada.get("caso")).put("sucursalId", sucursalB.getId()); esperado = 403; }
            case "nombreGrupo" -> ((tools.jackson.databind.node.ObjectNode) entrada.get("grupo")).put("nombre", " ");
        }
        long casosAntes = casos.count(), gruposAntes = grupos.count(), personasAntes = demandados.count(), eventosAntes = auditoria.count();
        mvc.perform(post("/api/casos/registro-completo").session(session(token(usuario("Asistente", sucursalA)))).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada))).andExpect(status().is(esperado));
        assertThat(casos.count()).isEqualTo(casosAntes);
        assertThat(grupos.count()).isEqualTo(gruposAntes);
        assertThat(demandados.count()).isEqualTo(personasAntes);
        assertThat(auditoria.count()).isEqualTo(eventosAntes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void agregaGrupoNuevoACasoSinGrupoSinAdoptarNiReemplazar(String rol) throws Exception {
        var libre = casos.saveAndFlush(new Caso(sucursalA, 25, LocalDate.now()));
        var entrada = JSON.createObjectNode().put("versionCaso", libre.getVersion());
        entrada.set("grupo", JSON.createObjectNode().put("codigo", "N" + UUID.randomUUID().toString().substring(0, 20)).put("nombre", "Nuevo"));
        String autorizacion = token(usuario(rol, sucursalA));
        mvc.perform(post("/api/casos/" + libre.getId() + "/grupo").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada)))
                .andExpect(status().isCreated()).andExpect(jsonPath("caso.version").value(1)).andExpect(jsonPath("grupo.id").isNumber());
        entrada.put("versionCaso", libre.getVersion());
        mvc.perform(post("/api/casos/" + libre.getId() + "/grupo").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada))).andExpect(status().isConflict());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos", libre.getId())).singleElement()
                .satisfies(e -> assertThat(e.getAccion()).isEqualTo("VINCULAR_GRUPO"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal"})
    void vinculacionRechazaCasoAjenoAdopcionYVersionObsoleta(String rol) throws Exception {
        var libre = casos.saveAndFlush(new Caso(sucursalA, 25, LocalDate.now()));
        String autorizacion = token(usuario(rol, sucursalA));
        var entrada = JSON.createObjectNode().put("versionCaso", 0);
        entrada.set("grupo", JSON.createObjectNode().put("codigo", "N" + UUID.randomUUID().toString().substring(0, 20)).put("nombre", "Nuevo"));
        mvc.perform(post("/api/casos/" + b.caso().getId() + "/grupo").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada))).andExpect(status().isNotFound());
        entrada.put("versionCaso", 9);
        mvc.perform(post("/api/casos/" + libre.getId() + "/grupo").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada))).andExpect(status().isConflict());
        entrada.put("versionCaso", 0);
        ((tools.jackson.databind.node.ObjectNode) entrada.get("grupo")).put("id", huerfano.getId());
        mvc.perform(post("/api/casos/" + libre.getId() + "/grupo").session(session(autorizacion)).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(entrada))).andExpect(status().isBadRequest());
        assertThat(libre.getGrupo()).isNull();
    }

    private Sucursal sucursal() {
        return sucursales.save(new Sucursal("T" + UUID.randomUUID().toString().substring(0, 8), "Prueba aislada"));
    }

    private Usuario usuario(String nombreRol, Sucursal sucursal) {
        Rol rol = roles.findByNombre(nombreRol).orElseGet(() -> roles.save(new Rol(nombreRol)));
        return usuarios.save(new Usuario("Prueba aislada", UUID.randomUUID() + "@example.test", HASH, rol, sucursal));
    }

    private Datos datos(Sucursal sucursal) {
        Grupo grupo = grupos.save(new Grupo("T-" + UUID.randomUUID().toString().substring(0, 20), "Prueba aislada"));
        Caso caso = new Caso(sucursal, 1, LocalDate.now());
        caso.setDemandaPresentada(false);
        caso.setGrupo(grupo);
        casos.save(caso);
        Demandado demandado = demandados.save(new Demandado(caso.getId(), "Prueba aislada"));
        Actuacion actuacion = actuaciones.save(new Actuacion(caso.getId(), demandado.getId(), LocalDate.now(), "Prueba", admin.getId()));
        Documento documento = documentoHistorico(caso.getId(), demandado.getId());
        return new Datos(caso, grupo, demandado, actuacion, documento);
    }

    private String token(Usuario usuario) {
        return new org.springframework.transaction.support.TransactionTemplate(sessionManager).execute(status -> registrar(usuario));
    }

    private String body(String modulo, Datos datos) throws Exception {
        return JSON.writeValueAsString(switch (modulo) {
            case "casos" -> ((tools.jackson.databind.node.ObjectNode) JSON.readTree(casoBody(datos.caso().getSucursal().getId(), datos.grupo().getId(), 1)))
                    .put("version", datos.caso().getVersion());
            case "grupos" -> Map.of("codigo", datos.grupo().getCodigo(), "nombre", "Actualizado", "version", datos.grupo().getVersion());
            case "demandados" -> Map.of("casoId", datos.caso().getId(), "nombre", "Actualizado", "version", datos.demandado().getVersion());
            case "actuaciones" -> Map.of("casoId", datos.caso().getId(), "demandadoId", datos.demandado().getId(),
                    "fecha", "2026-01-01", "descripcion", "Actualizado", "usuarioId", admin.getId(), "version", datos.actuacion().getVersion());
            case "documentos" -> Map.of("casoId", datos.caso().getId(), "demandadoId", datos.demandado().getId(),
                    "nombre", "Actualizado", "categoriaId", CATEGORIA_OTRO, "subidoPor", admin.getId(),
                    "version", datos.documento().getVersion());
            default -> throw new IllegalArgumentException(modulo);
        });
    }

    private AbstractMockHttpServletRequestBuilder<?> crearModulo(String modulo, Datos datos) throws Exception {
        if (modulo.equals("documentos")) {
            return subirDocumento(datos.caso().getId(), datos.demandado().getId());
        }
        return post("/api/" + modulo).contentType(MediaType.APPLICATION_JSON).content(body(modulo, datos));
    }

    private MockMultipartHttpServletRequestBuilder subirDocumento(int casoId, int demandadoId) {
        return multipart("/api/documentos").file(pdf("Prueba.pdf"))
                .param("casoId", String.valueOf(casoId)).param("demandadoId", String.valueOf(demandadoId))
                .param("categoriaId", String.valueOf(CATEGORIA_OTRO));
    }

    private Documento documentoHistorico(int casoId, int demandadoId) {
        var categoria = categoriasDocumentos.getReferenceById(CATEGORIA_OTRO);
        var documento = new Documento(casoId, demandadoId, "Prueba", "/prueba", "application/pdf",
                categoria.getId(), 1, admin.getId());
        documento.setCategoria(categoria);
        return documentos.save(documento);
    }

    private String casoBody(Integer sucursalId, Integer grupoId, int correlativo) throws Exception {
        var node = JSON.createObjectNode().put("correlativo", correlativo).put("fechaTrasladoJuridico", "2026-01-01").put("version", 0);
        if (sucursalId != null) node.put("sucursalId", sucursalId);
        if (grupoId != null) node.put("grupoId", grupoId);
        for (String campo : List.of("demandaPresentada", "conLugar", "oficiosEntregadosJuzgado", "oficiosBancosPresentados",
                "oficioSalarioPresentado", "cancelado", "desistido", "archivado")) node.put(campo, false);
        return JSON.writeValueAsString(node);
    }

    private record Datos(Caso caso, Grupo grupo, Demandado demandado, Actuacion actuacion, Documento documento) {
        Integer id(String modulo) {
            return switch (modulo) {
                case "casos" -> caso.getId();
                case "grupos" -> grupo.getId();
                case "demandados" -> demandado.getId();
                case "actuaciones" -> actuacion.getId();
                case "documentos" -> documento.getId();
                default -> throw new IllegalArgumentException(modulo);
            };
        }
    }
}
