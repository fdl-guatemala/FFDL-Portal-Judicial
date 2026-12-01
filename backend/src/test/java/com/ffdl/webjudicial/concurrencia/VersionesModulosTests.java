package com.ffdl.webjudicial.concurrencia;

import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.actuaciones.entity.Actuacion;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.categoriasdocumentos.entity.CategoriaDocumento;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.documentos.dto.DocumentoActualizacionDto;
import com.ffdl.webjudicial.documentos.entity.Documento;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static com.ffdl.webjudicial.support.DocumentoFixtures.CATEGORIA_OTRO;
import static com.ffdl.webjudicial.support.DocumentoFixtures.pdf;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Cada carrera utiliza conexiones independientes en el PostgreSQL temporal. */
@SpringBootTest
@AutoConfigureMockMvc
class VersionesModulosTests {
    @TempDir static Path almacenamientoDocumentos;

    @DynamicPropertySource
    static void almacenamiento(DynamicPropertyRegistry propiedades) {
        propiedades.add("app.documentos.storage-path", () -> almacenamientoDocumentos.toString());
    }

    @Autowired ActuacionService actuaciones;
    @Autowired DocumentoService documentos;
    @Autowired UsuarioService usuarios;
    @Autowired PlatformTransactionManager manager;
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
    @MockitoSpyBean AuditoriaService auditoria;
    @PersistenceContext EntityManager em;
    private TransactionTemplate tx;
    private ExecutorService workers;
    private int admin, usuario, sucursal, otraSucursal, caso, demandado, actuacion, documento, rol;
    private String correo;
    private final LocalDate fecha = LocalDate.of(2026, 1, 1);
    private static final String PASSWORD = "Solo-pruebas-123!";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeEach
    void preparar() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        tx = new TransactionTemplate(manager);
        workers = Executors.newFixedThreadPool(2);
        tx.executeWithoutResult(status -> {
            String marca = UUID.randomUUID().toString().substring(0, 8);
            var sede = new Sucursal("V" + marca, "Versiones"); em.persist(sede); sucursal = sede.getId();
            var otra = new Sucursal("W" + marca, "Destino"); em.persist(otra); otraSucursal = otra.getId();
            var adminRol = em.createQuery("from Rol where nombre='Admin'", Rol.class).getSingleResult();
            var asistente = em.createQuery("from Rol where nombre='Asistente'", Rol.class).getSingleResult(); rol = asistente.getId();
            var actor = new Usuario("Actor", marca + "@example.test", "sin-login", adminRol, null); em.persist(actor); admin = actor.getId();
            correo = "u" + marca + "@example.test";
            var destino = new Usuario("Original", correo, "sin-login", asistente, sede); em.persist(destino); usuario = destino.getId();
            var expediente = new Caso(sede, 1, fecha); em.persist(expediente); caso = expediente.getId();
            var persona = new Demandado(caso, "Persona"); em.persist(persona); demandado = persona.getId();
            var a = new Actuacion(caso, demandado, fecha, "Original", admin); em.persist(a); actuacion = a.getId();
            var d = new Documento(caso, demandado, "Original", "/original", "application/pdf",
                    CATEGORIA_OTRO, 5, admin);
            d.setCategoria(em.getReference(CategoriaDocumento.class, CATEGORIA_OTRO));
            em.persist(d);
            documento = d.getId();
        });
        autenticar();
    }

    @AfterEach
    void limpiar() throws Exception {
        workers.shutdownNow();
        assertThat(workers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        SecurityContextHolder.clearContext();
        tx.executeWithoutResult(status -> {
            jdbc.update("delete from auditoria where usuario_id in (?,?)", admin, usuario);
            jdbc.update("delete from actuaciones where caso_id=?", caso);
            jdbc.update("delete from documentos where caso_id=?", caso);
            jdbc.update("delete from demandados where caso_id=?", caso);
            jdbc.update("delete from casos where id=?", caso);
            jdbc.update("delete from usuarios where id in (?,?)", admin, usuario);
            jdbc.update("delete from sucursales where id in (?,?)", sucursal, otraSucursal);
        });
    }

    private void autenticar() {
        var contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("" + admin, null,
                List.of(new SimpleGrantedAuthority("ROLE_Admin"))));
        SecurityContextHolder.setContext(contexto);
    }

    private int id(String modulo) { return switch (modulo) { case "actuaciones" -> actuacion; case "documentos" -> documento; default -> usuario; }; }
    private long version(String modulo) { return jdbc.queryForObject("select version from " + modulo + " where id=?", Long.class, id(modulo)); }
    private long eventos(String modulo) { return jdbc.queryForObject("select count(*) from auditoria where tabla=? and registro_id=?", Long.class, modulo, id(modulo)); }
    private String estado(String modulo) { return jdbc.queryForObject("select to_jsonb(t)::text from " + modulo + " t where id=?", String.class, id(modulo)); }
    private void exigirError(Runnable trabajo, int status) {
        assertThatThrownBy(trabajo::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(status));
    }

    private long editar(String modulo, Long version, String texto) {
        return switch (modulo) {
            case "actuaciones" -> actuaciones.actualizar(actuacion, new ActuacionDto(null, caso, demandado, fecha, texto, null, version)).version();
            case "documentos" -> documentos.actualizar(documento,
                    new DocumentoActualizacionDto(caso, demandado, texto, CATEGORIA_OTRO, version)).version();
            default -> usuarios.actualizar(usuario, new UsuarioDto(null, texto, correo, PASSWORD, rol, sucursal, true, null, version)).version();
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void versionActualSeDevuelveTrasFlushYFormularioAntiguoSecuencialSeRechaza(String modulo) {
        assertThat(version(modulo)).isZero();
        assertThat(editar(modulo, 0L, "Primero")).isEqualTo(1L);
        String confirmado = estado(modulo);
        exigirError(() -> editar(modulo, 0L, "Antiguo"), 409);
        assertThat(estado(modulo)).isEqualTo(confirmado);
        assertThat(eventos(modulo)).isEqualTo(1);
        if (!modulo.equals("usuarios")) {
            assertThat(jdbc.queryForObject("select caso_id from " + modulo + " where id=?", Integer.class, id(modulo))).isEqualTo(caso);
            assertThat(jdbc.queryForObject("select demandado_id from " + modulo + " where id=?", Integer.class, id(modulo))).isEqualTo(demandado);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void servicioExigeVersionAntesDeModificarOAuditar(String modulo) {
        String antes = estado(modulo);
        exigirError(() -> editar(modulo, null, "Sin version"), 400);
        exigirError(() -> editar(modulo, -1L, "Negativa"), 400);
        assertThat(estado(modulo)).isEqualTo(antes);
        assertThat(eventos(modulo)).isZero();
    }

    private static void esperar(CountDownLatch latch) {
        try { assertThat(latch.await(15, TimeUnit.SECONDS)).isTrue(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
    }

    private int ejecutar(Runnable trabajo) {
        autenticar();
        try { tx.executeWithoutResult(status -> trabajo.run()); return 200; }
        catch (ResponseStatusException e) { return e.getStatusCode().value(); }
        catch (OptimisticLockingFailureException e) { return 409; }
        finally { SecurityContextHolder.clearContext(); }
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void dosEdicionesSimultaneasNoPierdenCambios(String modulo) throws Exception {
        var listas = new CountDownLatch(2); var inicio = new CountDownLatch(1);
        var a = workers.submit(() -> ejecutar(() -> { listas.countDown(); esperar(inicio); editar(modulo, 0L, "A"); }));
        var b = workers.submit(() -> ejecutar(() -> { listas.countDown(); esperar(inicio); editar(modulo, 0L, "B"); }));
        esperar(listas); inicio.countDown();
        assertThat(List.of(a.get(25, TimeUnit.SECONDS), b.get(25, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        assertThat(version(modulo)).isEqualTo(1L);
        assertThat(eventos(modulo)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void jpaDetectaConflictoAunqueSeEludanBloqueosDelServicio(String modulo) throws Exception {
        var leidas = new CountDownLatch(2);
        Runnable trabajo = () -> {
            Object entidad = switch (modulo) { case "actuaciones" -> em.find(Actuacion.class, actuacion); case "documentos" -> em.find(Documento.class, documento); default -> em.find(Usuario.class, usuario); };
            leidas.countDown(); esperar(leidas);
            String texto = Thread.currentThread().getName();
            if (entidad instanceof Actuacion a) a.setDescripcion(texto);
            if (entidad instanceof Documento d) d.setNombre(texto);
            if (entidad instanceof Usuario u) u.setNombre(texto);
        };
        var a = workers.submit(() -> ejecutar(trabajo)); var b = workers.submit(() -> ejecutar(trabajo));
        assertThat(List.of(a.get(25, TimeUnit.SECONDS), b.get(25, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        assertThat(version(modulo)).isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void errorPosteriorAlFlushRevierteDatosVersionYAuditoria(String modulo) {
        String antes = estado(modulo);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            editar(modulo, 0L, "Revertir");
            assertThat(version(modulo)).isEqualTo(1L);
            assertThat(eventos(modulo)).isEqualTo(1);
            throw new IllegalStateException("Fallo posterior");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(estado(modulo)).isEqualTo(antes);
        assertThat(eventos(modulo)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void falloDeAuditoriaRevierteOperacion(String modulo) {
        String antes = estado(modulo);
        AuditoriaService spy = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoria);
        doAnswer(invocacion -> { invocacion.callRealMethod(); em.flush(); throw new IllegalStateException("Auditoria fallida"); }).when(spy).crear(any());
        assertThatThrownBy(() -> editar(modulo, 0L, "Revertir")).isInstanceOf(IllegalStateException.class);
        assertThat(estado(modulo)).isEqualTo(antes);
        assertThat(eventos(modulo)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"correo", "sucursal", "rol", "estado", "credencial"})
    void cambiosAdministrativosVersionanSinExponerCredenciales(String campo) {
        var original = usuarios.obtener(usuario);
        int nuevoRol = tx.execute(status -> em.createQuery("from Rol where nombre='Auditoria'", Rol.class).getSingleResult().getId());
        var dto = new UsuarioDto(null, original.nombre(), campo.equals("correo") ? "nuevo" + correo : correo,
                campo.equals("credencial") ? "Otra-clave-segura-123!" : PASSWORD,
                campo.equals("rol") ? nuevoRol : rol, campo.equals("sucursal") ? otraSucursal : sucursal,
                !campo.equals("estado"), null, original.version());
        var actualizado = usuarios.actualizar(usuario, dto);
        assertThat(actualizado.version()).isEqualTo(1L);
        exigirError(() -> usuarios.actualizar(usuario, dto), 409);
        if (campo.equals("estado")) {
            var reactivado = usuarios.actualizar(usuario, new UsuarioDto(null, original.nombre(), correo, PASSWORD, rol, sucursal, true, null, actualizado.version()));
            assertThat(reactivado.version()).isEqualTo(2L);
        }
        assertThat(actualizado.contrasena()).isNull();
        var registros = jdbc.queryForList("select usuario_id,valor_anterior::text anterior,valor_nuevo::text nuevo from auditoria where tabla='usuarios' and registro_id=?", usuario);
        assertThat(registros).allSatisfy(evento -> {
            assertThat(evento.get("usuario_id")).isEqualTo(admin);
            assertThat(evento.toString()).doesNotContain(PASSWORD, "Otra-clave-segura-123!", "sin-login", "contrasenaHash", "$2");
        });
    }

    private String token() {
        return tx.execute(status -> registrar(em.find(Usuario.class, admin)));
    }

    private String body(String modulo, Long version) throws Exception {
        var nodo = JSON.createObjectNode();
        if (modulo.equals("usuarios")) nodo.put("nombre", "HTTP").put("correo", correo).put("contrasena", PASSWORD).put("rolId", rol).put("sucursalId", sucursal).put("activo", true);
        else {
            nodo.put("casoId", caso).put("demandadoId", demandado);
            if (modulo.equals("actuaciones")) nodo.put("fecha", "2026-01-01").put("descripcion", "HTTP");
            else nodo.put("nombre", "HTTP").put("categoriaId", CATEGORIA_OTRO);
        }
        if (version != null) nodo.put("version", version);
        return JSON.writeValueAsString(nodo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void contratoHttpVersionYRespuestas(String modulo) throws Exception {
        String path = "/api/" + modulo + "/" + id(modulo), token = token();
        mvc.perform(get(path).session(session(token)).with(csrf().asHeader())).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        for (Long invalida : new Long[]{null, -1L}) {
            mvc.perform(put(path).session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON).content(body(modulo, invalida))).andExpect(status().isBadRequest());
        }
        mvc.perform(put(path).session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON).content(body(modulo, 0L))).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(put(path).session(session(token)).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON).content(body(modulo, 0L))).andExpect(status().isConflict());
        assertThat(eventos(modulo)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"actuaciones", "documentos", "usuarios"})
    void postNoExigeNiCopiaVersionDelCliente(String modulo) throws Exception {
        for (Long enviada : new Long[]{null, 900L}) {
            var nodo = (tools.jackson.databind.node.ObjectNode) JSON.readTree(body(modulo, enviada));
            if (modulo.equals("usuarios")) nodo.put("correo", UUID.randomUUID() + "@example.test");
            var solicitud = modulo.equals("documentos")
                    ? multipart("/api/documentos").file(pdf("HTTP.pdf")).param("casoId", String.valueOf(caso))
                            .param("demandadoId", String.valueOf(demandado)).param("categoriaId", String.valueOf(CATEGORIA_OTRO))
                    : post("/api/" + modulo).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(nodo));
            if (modulo.equals("documentos") && enviada != null) {
                solicitud.param("version", enviada.toString());
            }
            String respuesta = mvc.perform(solicitud.session(session(token())).with(csrf().asHeader()))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(0)).andReturn().getResponse().getContentAsString();
            if (modulo.equals("usuarios")) {
                int creado = JSON.readTree(respuesta).get("id").asInt();
                autenticar(); usuarios.eliminar(creado, 0L);
            }
        }
    }

    @Test
    void revierteArchivoFilaYAuditoriaSiPostgresqlRechazaElCommit() {
        var creado = new java.util.concurrent.atomic.AtomicReference<com.ffdl.webjudicial.documentos.dto.DocumentoDto>();
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            jdbc.execute("create temporary table at1_padre (id integer primary key) on commit drop");
            jdbc.execute("""
                    create temporary table at1_hijo (
                        id integer,
                        constraint at1_fk_diferida foreign key (id) references at1_padre
                            deferrable initially deferred
                    ) on commit drop
                    """);
            jdbc.update("insert into at1_hijo values (1)");
            var carga = documentos.crear(pdf("Rollback.pdf"), caso, demandado, CATEGORIA_OTRO);
            creado.set(carga);
            assertThat(almacenamientoDocumentos.resolve(carga.ruta())).exists();
            assertThat(jdbc.queryForObject("select count(*) from documentos where id=?", Integer.class, carga.id())).isOne();
            assertThat(jdbc.queryForObject("select count(*) from auditoria where tabla='documentos' and registro_id=?",
                    Integer.class, carga.id())).isOne();
        })).hasStackTraceContaining("at1_fk_diferida");

        var carga = creado.get();
        assertThat(almacenamientoDocumentos.resolve(carga.ruta())).doesNotExist();
        assertThat(jdbc.queryForObject("select count(*) from documentos where id=?", Integer.class, carga.id())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from auditoria where tabla='documentos' and registro_id=?",
                Integer.class, carga.id())).isZero();
    }

    @Test
    void documentoConfirmadoSirveTipoDetectadoYProtegeHistoricosDesconocidos() throws Exception {
        var pdf = pdf("Original.pdf");
        var carga = documentos.crear(pdf, caso, demandado, CATEGORIA_OTRO);
        Path archivo = almacenamientoDocumentos.resolve(carga.ruta());
        assertThat(archivo).exists();
        jdbc.update("update documentos set tipo='text/plain' where id=?", carga.id());
        var sesion = session(token());
        String path = "/api/documentos/" + carga.id();
        mvc.perform(get(path + "/ver").session(sesion))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.startsWith("inline")))
                .andExpect(content().bytes(pdf.getBytes()));

        // Archivo histórico con formato fuera de los admitidos para previsualización.
        byte[] historico = {1, 2, 3};
        Files.write(archivo, historico);
        for (String operacion : List.of("/ver", "/descargar")) {
            mvc.perform(get(path + operacion).session(sesion))
                    .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.startsWith("attachment")))
                    .andExpect(content().bytes(historico));
        }
    }

    @Test
    void deleteUsuarioExigeVersionConservaAutoeliminacionYDetectaCambios() throws Exception {
        String path = "/api/usuarios/" + usuario, token = token();
        for (String invalida : new String[]{"", "-1", "abc", "9223372036854775808"}) {
            mvc.perform(delete(path).session(session(token)).with(csrf().asHeader()).param("version", invalida)).andExpect(status().isBadRequest());
        }
        mvc.perform(delete(path).session(session(token)).with(csrf().asHeader())).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/usuarios/" + admin).session(session(token)).with(csrf().asHeader())).andExpect(status().isForbidden());
        autenticar(); editar("usuarios", 0L, "Modificado");
        mvc.perform(delete(path).session(session(token)).with(csrf().asHeader()).param("version", "0")).andExpect(status().isConflict());
        assertThat(version("usuarios")).isEqualTo(1L);
        mvc.perform(delete(path).session(session(token)).with(csrf().asHeader()).param("version", "1")).andExpect(status().isNoContent());
        assertThat(eventos("usuarios")).isEqualTo(2);
        mvc.perform(delete(path).session(session(token)).with(csrf().asHeader()).param("version", "1")).andExpect(status().isNotFound());
    }
}
