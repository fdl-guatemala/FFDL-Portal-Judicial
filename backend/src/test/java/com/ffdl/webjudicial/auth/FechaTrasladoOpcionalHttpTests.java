package com.ffdl.webjudicial.auth;

import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.support.SesionFixtures;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @Transactional
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class FechaTrasladoOpcionalHttpTests {
    @Autowired MockMvc mvc;
    @Autowired SucursalRepository sucursales;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SesionService sesiones;
    @Autowired AuditoriaRepository auditoria;
    final JsonMapper json=JsonMapper.builder().build();
    Sucursal sede;MockHttpSession session;
    @BeforeEach void setup() {
        sede=sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0,8),"Fecha sintetica"));
        session=sesion("Admin");
    }
    MockHttpSession sesion(String role) {
        var u=usuarios.saveAndFlush(new Usuario("Sintetico",UUID.randomUUID()+"@example.test","sin-login",roles.findByNombre(role).orElseThrow(),sede));
        var s=SesionFixtures.crear(sesiones,u);SecurityContextHolder.clearContext();return s;
    }
    ObjectNode create(String value)throws Exception {
        ObjectNode body=json.createObjectNode().put("sucursalId",sede.getId()).put("fechaPresentacionDemanda","2026-11-10");
        if(value.equals("NULL"))body.putNull("fechaTrasladoJuridico");else if(!value.equals("OMITTED"))body.put("fechaTrasladoJuridico",value);
        var response=mvc.perform(post("/api/casos").session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return (ObjectNode)json.readTree(response.getContentAsString());
    }
    @ParameterizedTest @ValueSource(strings={"OMITTED","NULL","2025-12-13"})
    void creacionYLecturaConservanFechaONullSinFallbackYAudiTan(String value)throws Exception {
        var body=create(value);int id=body.get("id").asInt();
        boolean absent=!value.equals("2025-12-13");
        assertThat(body.get("fechaTrasladoJuridico").isNull()).isEqualTo(absent);
        if(!absent)assertThat(body.get("fechaTrasladoJuridico").asString()).isEqualTo(value);
        assertThat(body.get("fechaPresentacionDemanda").asString()).isEqualTo("2026-11-10");
        var event=auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id).getFirst();
        assertThat(event.getValorNuevo()).containsEntry("fechaTrasladoJuridico",absent?null:value);
        mvc.perform(get("/api/casos/"+id).session(session)).andExpect(status().isOk());
    }
    @Test void edicionCompletaFechaYPermiteVolverANullConAuditoria()throws Exception {
        var body=create("NULL");int id=body.get("id").asInt();int correlativo=body.get("correlativo").asInt();
        body.put("fechaTrasladoJuridico","2026-11-17");
        var response=mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn().getResponse();
        body=(ObjectNode)json.readTree(response.getContentAsString());
        assertThat(body.get("correlativo").asInt()).isEqualTo(correlativo);
        var events=auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id);
        assertThat(events).hasSize(2);
        assertThat(events.getFirst().getValorAnterior()).containsEntry("fechaTrasladoJuridico",null);
        assertThat(events.getFirst().getValorNuevo()).containsEntry("fechaTrasladoJuridico","2026-11-17");
        body.putNull("fechaTrasladoJuridico");
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("fechaTrasladoJuridico").isEmpty());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id).getFirst().getValorNuevo()).containsEntry("fechaTrasladoJuridico",null);
    }
    @Test void fechaPresenteInvalidaSeRechaza()throws Exception {
        mvc.perform(post("/api/casos").session(session).with(csrf().asHeader()).contentType("application/json")
                .content("{\"sucursalId\":"+sede.getId()+",\"fechaTrasladoJuridico\":\"2026-02-30\"}"))
                .andExpect(status().isBadRequest());
    }
    @Test void registroCompletoDelFrontendAdmiteTrasladoNullSinFallback()throws Exception {
        String body="{\"caso\":{\"sucursalId\":"+sede.getId()+",\"fechaTrasladoJuridico\":null,\"fechaPresentacionDemanda\":\"2026-11-10\"},"+
                "\"demandados\":[{\"nombre\":\"Persona sintetica\",\"capital\":10,\"gastosAdministrativos\":0,\"mora\":0,\"gastosCobranza\":0,\"edictos\":0,\"costasProcesales\":0}]}";
        var response=mvc.perform(post("/api/casos/registro-completo").session(session).with(csrf().asHeader()).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("caso.fechaTrasladoJuridico").isEmpty())
                .andExpect(jsonPath("caso.fechaPresentacionDemanda").value("2026-11-10"))
                .andExpect(jsonPath("demandados.length()").value(1)).andReturn().getResponse();
        int id=json.readTree(response.getContentAsString()).get("caso").get("id").asInt();
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id).getFirst().getValorNuevo())
                .containsEntry("fechaTrasladoJuridico",null);
    }
    @Test void fechaOpcionalNoPermiteEditarConVersionObsoleta()throws Exception {
        var body=create("NULL");int id=body.get("id").asInt();String old=json.writeValueAsString(body);
        body.put("fechaTrasladoJuridico","2026-11-17");
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk());
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(old))
                .andExpect(status().isConflict());
    }
    @Test void lectorNoPuedeCrearAunqueLaFechaSeaOpcional()throws Exception {
        mvc.perform(post("/api/casos").session(sesion("Gerente de sucursal")).with(csrf().asHeader()).contentType("application/json")
                .content("{\"sucursalId\":"+sede.getId()+"}"))
                .andExpect(status().isForbidden());
    }
}
