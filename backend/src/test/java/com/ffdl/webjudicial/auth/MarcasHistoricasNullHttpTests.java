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
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @Transactional
class MarcasHistoricasNullHttpTests {
    @Autowired MockMvc mvc;@Autowired SucursalRepository sucursales;@Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;@Autowired SesionService sesiones;@Autowired AuditoriaRepository auditoria;
    @Autowired CasoRepository casos;@Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    final JsonMapper json=JsonMapper.builder().build();Sucursal sede;MockHttpSession session;Integer actor;
    @BeforeEach void setup(){assertThat(jdbc.queryForObject("select current_database()",String.class)).isEqualTo("webjudicial_test");sede=sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0,8),"Sede sintetica"));session=sesion("Admin",sede);}
    MockHttpSession sesion(String rol,Sucursal branch){var u=usuarios.saveAndFlush(new Usuario("Sintetico",UUID.randomUUID()+"@example.test","sin-login",roles.findByNombre(rol).orElseThrow(),branch));actor=u.getId();var session=SesionFixtures.crear(sesiones,u);SecurityContextHolder.clearContext();return session;}
    ObjectNode response(org.springframework.test.web.servlet.ResultActions result)throws Exception{return (ObjectNode)json.readTree(result.andReturn().getResponse().getContentAsString());}
    ObjectNode create(String value)throws Exception{
        var node=json.createObjectNode().put("sucursalId",sede.getId());
        if(value.equals("NULL")){node.putNull("cancelado");node.putNull("transaccion");}
        else if(!value.equals("OMITTED")){node.put("cancelado",Boolean.parseBoolean(value));node.put("transaccion",Boolean.parseBoolean(value));}
        return response(mvc.perform(post("/api/casos").session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(node))).andExpect(status().isCreated()));
    }
    ObjectNode update(ObjectNode body)throws Exception{return response(mvc.perform(put("/api/casos/"+body.get("id").asInt()).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().isOk()));}
    @ParameterizedTest @ValueSource(strings={"true","false","NULL","OMITTED"})
    void creaLeeYListaSinPerderLosTresValores(String value)throws Exception{
        var b=create(value);int id=b.get("id").asInt();assertThat(b.has("cancelado")).isTrue();assertThat(b.has("transaccion")).isTrue();
        boolean unknown=value.equals("NULL");assertThat(b.get("cancelado").isNull()).isEqualTo(unknown);assertThat(b.get("transaccion").isNull()).isEqualTo(unknown);
        if(!unknown)assertThat(b.get("cancelado").asBoolean()).isEqualTo(value.equals("true"));
        assertThat(b.get("demandaPresentada").asBoolean()).isTrue();assertThat(b.get("estadoId").isNull()).isTrue();
        var read=response(mvc.perform(get("/api/casos/"+id).session(session)).andExpect(status().isOk()));assertThat(read.get("cancelado")).isEqualTo(b.get("cancelado"));
        mvc.perform(get("/api/casos").session(session)).andExpect(status().isOk());
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id).getFirst().getValorNuevo()).containsEntry("cancelado",unknown?null:value.equals("true"));
    }
    @Test void actualizarPreservaNullOmitidoYAuditaTodasLasTransiciones()throws Exception{
        var b=create("NULL");int id=b.get("id").asInt();b.remove("cancelado");b.remove("transaccion");b.put("noAsistenciaFinanciera","SINTETICO");b=update(b);
        assertThat(b.get("cancelado").isNull()).isTrue();assertThat(b.get("transaccion").isNull()).isTrue();
        Boolean previous=null;for(Boolean value:java.util.Arrays.asList(true,null,false,null)){
            if(value==null){b.putNull("cancelado");b.putNull("transaccion");}else{b.put("cancelado",value);b.put("transaccion",value);}b=update(b);
            var event=auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id).getFirst();assertThat(event.getUsuario().getId()).isEqualTo(actor);
            assertThat(event.getValorAnterior()).containsEntry("cancelado",previous).containsEntry("transaccion",previous);
            assertThat(event.getValorNuevo()).containsEntry("cancelado",value).containsEntry("transaccion",value);previous=value;
        }
    }
    @Test void omitirNoBorraTrueYFalsePeroNullExplicitoSi()throws Exception{
        var b=create("true");b.remove("cancelado");b.remove("transaccion");b=update(b);assertThat(b.get("cancelado").asBoolean()).isTrue();
        b.putNull("cancelado");b.putNull("transaccion");b=update(b);assertThat(b.get("cancelado").isNull()).isTrue();
    }
    @Test void noPermiteIdsInvalidosNiVersionObsoleta()throws Exception{
        var b=create("NULL");int id=b.get("id").asInt(),version=b.get("version").asInt();b.put("cancelado",true);b=update(b);b.put("version",version);b.putNull("cancelado");
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(b))).andExpect(status().isConflict());
        b= response(mvc.perform(get("/api/casos/"+id).session(session)).andExpect(status().isOk()));b.put("estadoId",-1);
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(b))).andExpect(status().isBadRequest());
        assertThat(casos.findById(id).orElseThrow().isCancelado()).isTrue();
    }
    @Test void nullNoEludeRolSucursalNiCsrf()throws Exception{
        var b=create("NULL");int id=b.get("id").asInt();var reader=sesion("Gerente de sucursal",sede);
        mvc.perform(put("/api/casos/"+id).session(reader).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(b))).andExpect(status().isForbidden());
        var other=sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0,8),"Otra sintetica"));var foreign=sesion("Asistente",other);
        mvc.perform(get("/api/casos/"+id).session(foreign)).andExpect(status().isNotFound());
        mvc.perform(put("/api/casos/"+id).session(foreign).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(b))).andExpect(status().isNotFound());
        mvc.perform(put("/api/casos/"+id).session(session).contentType("application/json").content(json.writeValueAsString(b))).andExpect(status().isForbidden());
    }
    @Test void registroCompletoConservaNullYCatalogoAusente()throws Exception{
        var body=json.createObjectNode();body.set("caso",json.createObjectNode().put("sucursalId",sede.getId()).putNull("cancelado").putNull("transaccion"));
        body.putArray("demandados").addObject().put("nombre","Sintetico").put("capital",10).put("gastosAdministrativos",0).put("mora",0).put("gastosCobranza",0).put("edictos",0).put("costasProcesales",0);
        var response=mvc.perform(post("/api/casos/registro-completo").session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().isCreated()).andReturn().getResponse();
        var result=json.readTree(response.getContentAsString()).get("caso");assertThat(result.get("cancelado").isNull()).isTrue();assertThat(result.get("transaccion").isNull()).isTrue();assertThat(result.get("estadoId").isNull()).isTrue();
    }
}
