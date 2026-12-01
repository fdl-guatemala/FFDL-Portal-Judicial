package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.support.SesionFixtures;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import java.time.LocalDate;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SolicitudesPresentacionTests {
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired CasoRepository casos;
    @Autowired SesionService sesiones;
    @Autowired AuditoriaRepository auditoria;
    @Autowired com.ffdl.webjudicial.correlativos.repository.CorrelativoRepository contadores;
    final JsonMapper json = JsonMapper.builder().build();
    Sucursal sede;
    @BeforeEach void preparar() {
        sede = sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0,8), "Presentación"));
    }
    MockHttpSession sesion(String rol) {
        var u = usuarios.saveAndFlush(new Usuario("Prueba", UUID.randomUUID()+"@example.test", "sin-login", roles.findByNombre(rol).orElseThrow(), sede));
        var session = SesionFixtures.crear(sesiones,u); SecurityContextHolder.clearContext(); return session;
    }
    JsonNode crear(MockHttpSession session, String extra) throws Exception {
        var response = mvc.perform(post("/api/casos").session(session).with(csrf().asHeader()).contentType("application/json")
                .content("{\"sucursalId\":"+sede.getId()+",\"fechaTrasladoJuridico\":\"2026-11-01\""+extra+"}"))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }
    @Test void asignacionAutomaticaIndependienteDeQaYDeCadaSucursal() throws Exception {
        var session = sesion("Admin");
        casos.saveAndFlush(new Caso(sede,990001,LocalDate.now()));
        casos.saveAndFlush(new Caso(sede,351,LocalDate.now()));
        assertThat(crear(session,",\"correlativo\":990001").get("correlativo").asInt()).isEqualTo(352);
        assertThat(crear(session,"").get("correlativo").asInt()).isEqualTo(353);
        sede = sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0,8), "Otra"));
        assertThat(crear(session,"").get("correlativo").asInt()).isEqualTo(351);
    }

    @Test void previsionesNoReservanYCoincidenConLaAsignacionSiNoHayCambios() throws Exception {
        var session = sesion("Asistente");
        String path = "/api/sucursales/" + sede.getId() + "/correlativo/siguiente";
        casos.saveAndFlush(new Caso(sede, 351, null));
        mvc.perform(get(path).session(session)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("siguiente").value(352));
        mvc.perform(get(path).session(session)).andExpect(jsonPath("siguiente").value(352));
        assertThat(contadores.existsById(sede.getId())).isFalse();
        var otra = sucursales.saveAndFlush(new Sucursal("N" + sede.getCodigo(), "Fuera de alcance"));
        mvc.perform(get("/api/sucursales/" + otra.getId() + "/correlativo/siguiente").session(session))
                .andExpect(status().isForbidden());
        assertThat(crear(session, ",\"correlativo\":999").get("correlativo").asInt()).isEqualTo(352);
        mvc.perform(get(path).session(session)).andExpect(jsonPath("siguiente").value(353));
    }

    @Test void noReutilizaUnCorrelativoConsumidoAunqueYaNoEsteOcupado() throws Exception {
        var admin = sesion("Admin");
        var registrado = crear(admin, "");
        int numero = registrado.path("correlativo").asInt();
        // Simula una baja física fuera del portal únicamente sobre el dato sintético de la prueba.
        casos.deleteById(registrado.path("id").asInt());
        casos.flush();
        assertThat(casos.existsBySucursalIdAndCorrelativo(sede.getId(), numero)).isFalse();
        mvc.perform(put("/api/sucursales/" + sede.getId() + "/correlativo").session(admin).with(csrf().asHeader())
                        .contentType("application/json").content("{\"siguiente\":" + numero + ",\"anterior\":" + (numero + 1) + "}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("error").value("La numeración solo puede avanzar"));
        assertThat(crear(admin, "").path("correlativo").asInt()).isEqualTo(numero + 1);
    }
    @ParameterizedTest @ValueSource(strings={"Admin","Asistente","Asesor legal","Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones"})
    void configuracionSoloAdminYJuzgadosSegunPermisos(String rol) throws Exception {
        var session = sesion(rol);
        boolean admin=rol.equals("Admin"), editor=admin||rol.equals("Asistente")||rol.equals("Asesor legal");
        String contador="/api/sucursales/"+sede.getId()+"/correlativo";
        mvc.perform(get(contador).session(session)).andExpect(status().is(admin?200:403));
        mvc.perform(get(contador + "/siguiente").session(session)).andExpect(status().is(editor?200:403));
        mvc.perform(put(contador).session(session).with(csrf().asHeader()).contentType("application/json").content("{\"siguiente\":800,\"anterior\":351}"))
                .andExpect(status().is(admin?200:403));
        if(admin) {
            assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("correlativos_sucursal",sede.getId())).hasSize(1);
            assertThat(crear(session,"").get("correlativo").asInt()).isEqualTo(800);
            mvc.perform(put(contador).session(session).with(csrf().asHeader()).contentType("application/json").content("{\"siguiente\":800,\"anterior\":801}"))
                    .andExpect(status().isConflict()).andExpect(jsonPath("error").value("El correlativo ya está ocupado en la sucursal"));
            mvc.perform(put(contador).session(session).with(csrf().asHeader()).contentType("application/json").content("{\"siguiente\":900,\"anterior\":351}"))
                    .andExpect(status().isConflict());
        }
        mvc.perform(get("/api/juzgados").session(session)).andExpect(status().isOk());
        mvc.perform(post("/api/juzgados").session(session).with(csrf().asHeader()).contentType("application/json")
                .content("{\"nombre\":\"Juzgado "+UUID.randomUUID()+"\"}"))
                .andExpect(status().is(editor?201:403));
        if (!editor) {
            mvc.perform(put("/api/juzgados/1").session(session).with(csrf().asHeader()).contentType("application/json").content("{\"nombre\":\"No\"}"))
                    .andExpect(status().isForbidden());
        }
        if (!admin) mvc.perform(delete("/api/juzgados/1").session(session).with(csrf().asHeader())).andExpect(status().isForbidden());
    }
    @Test void nuevoCasoConPresentadaPorDefectoYFalseExplicitoSinInventarFecha() throws Exception {
        var session=sesion("Admin"); var nuevo=crear(session,"");
        assertThat(nuevo.get("demandaPresentada").asBoolean()).isTrue();
        assertThat(nuevo.get("fechaPresentacionDemanda").isNull()).isTrue();
        assertThat(nuevo.get("cancelado").asBoolean()).isFalse(); assertThat(nuevo.get("transaccion").asBoolean()).isFalse();
        assertThat(crear(session,",\"demandaPresentada\":false").get("demandaPresentada").asBoolean()).isFalse();
    }
    @Test void procesoJuzgadoYCondicionesSePersistenSinAlterarEstadoNiCorrelativo() throws Exception {
        var session=sesion("Admin");
        int juzgado=json.readTree(mvc.perform(post("/api/juzgados").session(session).with(csrf().asHeader()).contentType("application/json")
                .content("{\"nombre\":\"Juzgado nuevo\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asInt();
        var nuevo=crear(session,",\"noProceso\":\"PRO-1\",\"noExpediente\":\"EXP-1\",\"juzgadoId\":"+juzgado);
        int id=nuevo.get("id").asInt();
        var body=(tools.jackson.databind.node.ObjectNode)nuevo;
        body.put("noProceso","PRO-2").put("cancelado",true).put("transaccion",true);
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("noProceso").value("PRO-2"))
                .andExpect(jsonPath("noExpediente").value("EXP-1")).andExpect(jsonPath("juzgadoId").value(juzgado))
                .andExpect(jsonPath("estadoId").isEmpty()).andExpect(jsonPath("correlativo").value(351))
                .andExpect(jsonPath("cancelado").value(true)).andExpect(jsonPath("transaccion").value(true));
        assertThat(auditoria.findByTablaAndRegistroIdOrderByFechaDesc("casos",id)).hasSize(2);
        body.put("version",1).putNull("noProceso").put("cancelado",false).put("transaccion",false);
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("noProceso").isEmpty())
                .andExpect(jsonPath("cancelado").value(false)).andExpect(jsonPath("transaccion").value(false));
        var destino=sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0,8),"Destino"));
        body.put("version",2).put("sucursalId",destino.getId()).put("juzgadoId",juzgado+999);
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isConflict());
        body.put("juzgadoId",juzgado);
        mvc.perform(put("/api/casos/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("sucursalId").value(destino.getId()))
                .andExpect(jsonPath("juzgadoId").value(juzgado)).andExpect(jsonPath("correlativo").value(351));
    }
    @ParameterizedTest @ValueSource(strings={"Admin","Asistente","Asesor legal"})
    void seisConceptosCostasEditablesYMontoNoManipulable(String rol) throws Exception {
        var session=sesion(rol); int caso=crear(session,"").get("id").asInt();
        var body=json.createObjectNode().put("casoId",caso).put("nombre","Persona").put("capital",5000).put("gastosAdministrativos",300)
                .put("mora",400).put("gastosCobranza",200).put("edictos",100).put("montoDemanda",1).put("saldoSistema",99999).put("origenDatos","FOXPRO");
        var creado=json.readTree(mvc.perform(post("/api/demandados").session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andExpect(jsonPath("montoDemanda").value(6720))
                .andExpect(jsonPath("costasProcesales").value(570)).andExpect(jsonPath("gastosCobranza").value(350))
                .andExpect(jsonPath("origenDatos").value("MANUAL"))
                .andReturn().getResponse().getContentAsString());
        int id=creado.get("id").asInt();
        body.put("costasProcesales",750).put("version",creado.get("version").asLong());
        mvc.perform(put("/api/demandados/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("montoDemanda").value(6900));
        body.put("costasProcesales",0).put("version",1);
        mvc.perform(put("/api/demandados/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("montoDemanda").value(6150)).andExpect(jsonPath("costasProcesales").value(0));
        body.put("costasProcesales",-1).put("version",2);
        mvc.perform(put("/api/demandados/"+id).session(session).with(csrf().asHeader()).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
    }
    @Test void anonimoNoAdministraContadoresNiConsultaJuzgados() throws Exception {
        mvc.perform(get("/api/juzgados")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/juzgados").with(csrf().asHeader()).contentType("application/json").content("{\"nombre\":\"No\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/sucursales/"+sede.getId()+"/correlativo").with(csrf().asHeader()).contentType("application/json").content("{\"siguiente\":100,\"anterior\":351}"))
                .andExpect(status().isUnauthorized());
    }
}
