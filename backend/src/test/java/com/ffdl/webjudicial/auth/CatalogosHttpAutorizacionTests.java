package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.oficiales.entity.Oficial;
import com.ffdl.webjudicial.oficiales.repository.OficialRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.support.SesionFixtures;
import com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia;
import com.ffdl.webjudicial.tiposgarantia.repository.TipoGarantiaRepository;
import com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio;
import com.ffdl.webjudicial.tiposjuicio.repository.TipoJuicioRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Seguridad HTTP, sesiones, servicios y auditoría reales; PostgreSQL temporal de Testcontainers. */
// Libera el pool de este contexto adicional al finalizar sus pruebas.
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CatalogosHttpAutorizacionTests {
    private static final List<String> CATALOGOS = List.of("tiposJuicio", "tiposGarantia", "oficiales", "juzgados");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired SesionService sesiones;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired TipoJuicioRepository juicios;
    @Autowired TipoGarantiaRepository garantias;
    @Autowired OficialRepository oficiales;
    @Autowired com.ffdl.webjudicial.juzgados.repository.JuzgadoRepository juzgados;
    @Autowired AuditoriaRepository auditoria;

    private Usuario usuario(String rol) {
        var sucursal = sucursales.saveAndFlush(new Sucursal(
                UUID.randomUUID().toString().substring(0, 8), "Prueba HTTP"));
        return usuarios.saveAndFlush(new Usuario("Prueba HTTP", UUID.randomUUID() + "@example.test",
                "sin-login", roles.findByNombre(rol).orElseThrow(), sucursal));
    }

    private MockHttpSession sesion(Usuario usuario) {
        var sesion = SesionFixtures.crear(sesiones, usuario);
        SecurityContextHolder.clearContext();
        return sesion;
    }

    private int registro(String catalogo) {
        String nombre = "Existente " + UUID.randomUUID();
        return switch (catalogo) {
            case "tiposJuicio" -> juicios.saveAndFlush(new TipoJuicio(nombre)).getId();
            case "tiposGarantia" -> garantias.saveAndFlush(new TipoGarantia(nombre)).getId();
            case "juzgados" -> juzgados.saveAndFlush(new com.ffdl.webjudicial.juzgados.entity.Juzgado(nombre)).getId();
            default -> oficiales.saveAndFlush(new Oficial(nombre)).getId();
        };
    }

    private String tabla(String catalogo) {
        return switch (catalogo) {
            case "tiposJuicio" -> "tipos_juicio";
            case "tiposGarantia" -> "tipos_garantia";
            case "juzgados" -> "juzgados";
            default -> "oficiales";
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
            "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void matrizPostGetYPutDeleteSinAmpliarOtrosPermisos(String rol) throws Exception {
        var usuario = usuario(rol);
        var sesion = sesion(usuario);
        boolean creador = List.of("Admin", "Asistente", "Asesor legal").contains(rol);
        for (String catalogo : CATALOGOS) {
            String path = "/api/" + catalogo;
            int existente = registro(catalogo);
            mvc.perform(get(path).session(sesion)).andExpect(status().isOk());
            String condicion = mvc.perform(get(path + "/" + existente).session(sesion))
                    .andExpect(status().isOk()).andExpect(jsonPath("id").value(existente))
                    .andReturn().getResponse().getHeader("ETag");

            String nombre = "Nuevo " + UUID.randomUUID();
            long eventosAntes = auditoria.count();
            var respuesta = mvc.perform(post(path).session(sesion).with(csrf().asHeader())
                            .contentType("application/json").content("{\"nombre\":\"" + nombre + "\"}"))
                    .andExpect(status().is(creador ? 201 : 403)).andReturn().getResponse();
            if (creador) {
                int id = JSON.readTree(respuesta.getContentAsString()).get("id").asInt();
                mvc.perform(get(path + "/" + id).session(sesion))
                        .andExpect(status().isOk()).andExpect(jsonPath("nombre").value(nombre));
                var eventos = auditoria.findByTablaAndRegistroIdOrderByFechaDesc(tabla(catalogo), id);
                assertThat(eventos).hasSize(1);
                var evento = eventos.getFirst();
                assertThat(evento.getAccion()).isEqualTo("CREAR");
                assertThat(evento.getUsuario().getId()).isEqualTo(usuario.getId());
                assertThat(evento.getValorAnterior()).isNull();
                assertThat(evento.getValorNuevo()).containsEntry("nombre", nombre);
                assertThat(evento.getFecha()).isNotNull();
                assertThat(auditoria.count()).isEqualTo(eventosAntes + 1);
            } else {
                assertThat(auditoria.count()).isEqualTo(eventosAntes);
            }

            String nuevo = "Editado " + UUID.randomUUID();
            mvc.perform(put(path + "/" + existente).session(sesion).with(csrf().asHeader()).header("If-Match", condicion)
                            .contentType("application/json").content("{\"nombre\":\"" + nuevo + "\"}"))
                    .andExpect(status().is(creador ? 200 : 403));
            if (creador) {
                var cambios = auditoria.findByTablaAndRegistroIdOrderByFechaDesc(tabla(catalogo), existente);
                assertThat(cambios).hasSize(1);
                assertThat(cambios.getFirst().getAccion()).isEqualTo("ACTUALIZAR");
                assertThat(cambios.getFirst().getUsuario().getId()).isEqualTo(usuario.getId());
                assertThat(cambios.getFirst().getValorAnterior()).containsKey("nombre");
                assertThat(cambios.getFirst().getValorNuevo()).containsEntry("nombre", nuevo);
                mvc.perform(put(path + "/" + existente).session(sesion).with(csrf().asHeader()).header("If-Match", condicion)
                                .contentType("application/json").content("{\"nombre\":\"Obsoleto\"}"))
                        .andExpect(status().isPreconditionFailed());
                mvc.perform(get(path + "/" + existente).session(sesion)).andExpect(jsonPath("nombre").value(nuevo));
            }
            mvc.perform(delete(path + "/" + existente).session(sesion).with(csrf().asHeader()))
                    .andExpect(status().is(rol.equals("Admin") ? 204 : 403));
            if (rol.equals("Admin")) {
                var eliminado = auditoria.findByTablaAndRegistroIdOrderByFechaDesc(tabla(catalogo), existente).getFirst();
                assertThat(eliminado.getAccion()).isEqualTo("ELIMINAR");
                assertThat(eliminado.getValorAnterior()).containsKey("nombre");
                assertThat(eliminado.getValorNuevo()).isNull();
            }
        }

        if (!rol.equals("Admin")) {
            for (String modulo : List.of("estados", "roles", "sucursales", "usuarios")) {
                for (String metodo : List.of("POST", "PUT", "DELETE")) {
                    mvc.perform(request(HttpMethod.valueOf(metodo), "/api/" + modulo
                                    + (metodo.equals("POST") ? "" : "/1"))
                                    .session(sesion).with(csrf().asHeader())
                                    .contentType("application/json").content("{}"))
                            .andExpect(status().isForbidden());
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tiposJuicio", "tiposGarantia", "oficiales", "juzgados"})
    void anonimoNoAccedeACatalogosNiConCsrfValido(String catalogo) throws Exception {
        for (String metodo : List.of("GET", "POST", "PUT", "DELETE")) {
            mvc.perform(request(HttpMethod.valueOf(metodo), "/api/" + catalogo
                            + (List.of("PUT", "DELETE").contains(metodo) ? "/1" : ""))
                            .with(csrf().asHeader()).contentType("application/json")
                            .content("{\"nombre\":\"Anonimo\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void creadoresNecesitanCsrfYUsuarioActivo(String rol) throws Exception {
        var usuario = usuario(rol);
        for (String catalogo : CATALOGOS) {
            var sesion = sesion(usuario);
            mvc.perform(post("/api/" + catalogo).session(sesion)
                            .contentType("application/json").content("{\"nombre\":\"Sin CSRF\"}"))
                    .andExpect(status().isForbidden());
            usuario.setActivo(false);
            usuarios.saveAndFlush(usuario);
            mvc.perform(post("/api/" + catalogo).session(sesion).with(csrf().asHeader())
                            .contentType("application/json").content("{\"nombre\":\"Inactivo\"}"))
                    .andExpect(status().isUnauthorized());
            usuario.setActivo(true);
            usuarios.saveAndFlush(usuario);
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"tiposJuicio", "tiposGarantia", "oficiales", "juzgados"})
    void editarValidaPrecondicionNombreYDuplicados(String catalogo) throws Exception {
        var sesion = sesion(usuario("Admin"));
        int id = registro(catalogo);
        String path = "/api/" + catalogo + "/" + id;
        String condicion = mvc.perform(get(path).session(sesion)).andReturn().getResponse().getHeader("ETag");
        mvc.perform(put(path).session(sesion).with(csrf().asHeader()).contentType("application/json")
                        .content("{\"nombre\":\"Nuevo\"}"))
                .andExpect(status().is(428));
        for (String nombre : List.of("", "x".repeat(catalogo.equals("juzgados") ? 151 : catalogo.equals("oficiales") ? 101 : 81))) {
            mvc.perform(put(path).session(sesion).with(csrf().asHeader()).header("If-Match", condicion)
                            .contentType("application/json").content("{\"nombre\":\"" + nombre + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        int otro = registro(catalogo);
        String nombre = JSON.readTree(mvc.perform(get("/api/" + catalogo + "/" + otro).session(sesion))
                .andReturn().getResponse().getContentAsString()).get("nombre").asText();
        mvc.perform(put(path).session(sesion).with(csrf().asHeader()).header("If-Match", condicion)
                        .contentType("application/json").content("{\"nombre\":\"" + nombre + "\"}"))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
            "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void estadosSoloConsultaInclusoAdmin(String rol) throws Exception {
        var session = sesion(usuario(rol));
        mvc.perform(get("/api/estados").session(session)).andExpect(status().isOk());
        for (String metodo : List.of("POST", "PUT", "DELETE"))
            mvc.perform(request(HttpMethod.valueOf(metodo), "/api/estados" + (metodo.equals("POST") ? "" : "/1"))
                    .session(session).with(csrf().asHeader()).contentType("application/json")
                    .content("{\"nombre\":\"No permitido\",\"esFinal\":true}"))
                    .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"tiposJuicio", "tiposGarantia", "oficiales", "juzgados"})
    void inactivoNoEditaNiEliminaYNoEncontradoEsControlado(String catalogo) throws Exception {
        var actor = usuario("Admin");
        int id = registro(catalogo);
        var session = sesion(actor);
        actor.setActivo(false); usuarios.saveAndFlush(actor);
        for (String metodo : List.of("PUT", "DELETE"))
            mvc.perform(request(HttpMethod.valueOf(metodo), "/api/" + catalogo + "/" + id)
                    .session(session).with(csrf().asHeader()).contentType("application/json")
                    .content("{\"nombre\":\"Inactivo\"}"))
                    .andExpect(status().isUnauthorized());
        actor.setActivo(true); usuarios.saveAndFlush(actor); session = sesion(actor);
        mvc.perform(delete("/api/"+catalogo+"/2147483647").session(session).with(csrf().asHeader()))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/"+catalogo+"/2147483647").session(session).with(csrf().asHeader())
                .header("If-Match", "\"no-existe\"").contentType("application/json").content("{\"nombre\":\"Valido\"}"))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"tiposJuicio", "tiposGarantia", "oficiales", "juzgados"})
    void referenciaProduce409SinExponerPostgres(String catalogo) throws Exception {
        var actor = usuario("Admin");
        var session = sesion(actor);
        int id = registro(catalogo);
        String columna = switch(catalogo) {
            case "tiposJuicio" -> "tipo_juicio_id";
            case "tiposGarantia" -> "tipo_garantia_id";
            case "oficiales" -> "oficial_id";
            default -> "juzgado_id";
        };
        jdbc.update("insert into casos(sucursal_id,correlativo,fecha_traslado_juridico,"+columna+") values (?,123,current_date,?)",
                actor.getSucursal().getId(),id);
        long antes=auditoria.count();
        var respuesta=mvc.perform(delete("/api/"+catalogo+"/"+id).session(session).with(csrf().asHeader()))
                .andExpect(status().isConflict()).andReturn();
        assertThat(respuesta.getResponse().getContentAsString()).doesNotContain("PSQLException", "violates foreign key");
        assertThat(jdbc.queryForObject("select count(*) from casos where "+columna+"=?",Long.class,id)).isEqualTo(1L);
        assertThat(auditoria.count()).isEqualTo(antes);
        for (String metodo : List.of("PUT","DELETE"))
            mvc.perform(request(HttpMethod.valueOf(metodo),"/api/"+catalogo+"/"+id).session(session)
                    .contentType("application/json").content("{\"nombre\":\"Sin CSRF\"}"))
                    .andExpect(status().isForbidden());
    }

}
