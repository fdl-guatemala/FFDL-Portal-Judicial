package com.ffdl.webjudicial.legacy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ffdl.webjudicial.auth.dto.*;
import com.ffdl.webjudicial.auth.security.*;
import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionHttpConfig.DestinoVerificado;
import com.ffdl.webjudicial.legacy.repository.LegacyEventoRepository.Publicado;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionService;
import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Cadena HTTP real; servicio simulado. El laboratorio PostgreSQL prueba el servicio y sus ACL. */
@SpringJUnitWebConfig(LegacyPreviewTests.MvcConfig.class)
@ActiveProfiles("legacy-preparacion-lab")
@TestPropertySource(properties={"legacy.preview.enabled=true","legacy.preparacion.enabled=true","legacy.preparacion.api.enabled=true"})
class LegacyPublicacionHttpTests {
    static final String RUTA="/api/legacy/preparaciones/cartera/publicaciones";
    static final String CUERPO="{\"sucursalId\":7,\"solicitudId\":\"00000000-0000-0000-0000-000000000001\",\"loteId\":\"00000000-0000-0000-0000-000000000002\",\"analisisId\":11,\"versionEsperada\":0}";
    @Autowired WebApplicationContext contexto;
    @Autowired SesionCookies cookies;
    @MockitoBean SesionService sesiones;
    @MockitoBean VistaPreviaService vistas;
    @MockitoBean UsuarioSecurityService usuarios;
    @MockitoBean Clock clock;
    @MockitoBean LegacyPreparacionService servicio;
    @MockitoBean DestinoVerificado destino;
    MockMvc mvc;

    @BeforeEach void preparar() {
        when(sesiones.monitorContexto(any())).thenAnswer(call -> call.getArgument(0));
        when(clock.instant()).thenReturn(Instant.now());
        when(vistas.describir(any(),any())).thenAnswer(c -> c.getArgument(0));
        when(servicio.publicar(any())).thenAnswer(c -> {
            var p=(LegacyPreparacionService.Publicar)c.getArgument(0);
            return new Publicado(7,p.solicitudId(),p.loteId(),p.analisisId(),1);
        });
        mvc=MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }
    MockHttpSession sesion(String rol,boolean previa) {
        var sesion=new MockHttpSession();
        var v=previa?new VistaPreviaDto(true,true,1,"Admin",null,"simulada"):VistaPreviaDto.inactiva(false,"0");
        when(sesiones.validar(sesion)).thenReturn(new SesionResponse(new UsuarioAutenticadoDto(1,"Sintético","s@example.test",1,rol,7),
                Instant.now().plusSeconds(3600),false,v));
        return sesion;
    }
    @Test void rolesDeEscrituraCsrfYVistaPrevia() throws Exception {
        for(var rol:List.of("Admin","Asistente","Asesor legal")) {
            var session=sesion(rol,false);
            mvc.perform(post(RUTA).session(session).contentType("application/json").content(CUERPO)).andExpect(status().isForbidden());
            mvc.perform(post(RUTA).session(session).cookie(new Cookie(cookies.csrfNombre(),"test"))
                    .header("X-XSRF-TOKEN","test").contentType("application/json").content(CUERPO))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.version").value(1));
        }
        for(var rol:List.of("Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones"))
            mvc.perform(post(RUTA).session(sesion(rol,false)).cookie(new Cookie(cookies.csrfNombre(),"test"))
                    .header("X-XSRF-TOKEN","test").contentType("application/json").content(CUERPO)).andExpect(status().isForbidden());
        mvc.perform(post(RUTA).session(sesion("Admin",true)).cookie(new Cookie(cookies.csrfNombre(),"test"))
                .header("X-XSRF-TOKEN","test").contentType("application/json").content(CUERPO)).andExpect(status().isForbidden());
        verify(servicio,times(3)).publicar(any());
    }
    @Test void cuerpoLimitadoEstrictoSinCamposDeIdentidad() throws Exception {
        var session=sesion("Admin",false);
        for(var cuerpo:List.of(CUERPO.replace("{","{\"actorId\":99,"), CUERPO.replace("{","{\"sucursalId\":8,"),"{} basura"))
            mvc.perform(post(RUTA).session(session).cookie(new Cookie(cookies.csrfNombre(),"test"))
                    .header("X-XSRF-TOKEN","test").contentType("application/json").content(cuerpo)).andExpect(status().isBadRequest());
        mvc.perform(post(RUTA).session(session).cookie(new Cookie(cookies.csrfNombre(),"test"))
                .header("X-XSRF-TOKEN","test").contentType("application/json").content(" ".repeat(1025)))
                .andExpect(status().isPayloadTooLarge());
        verifyNoInteractions(servicio);
    }
    @Test void busquedaExactaUsaPostCsrfPermisosYNoStore() throws Exception {
        when(servicio.buscarCartera(any())).thenReturn(new com.ffdl.webjudicial.legacy.dto.LegacyCartera.Sugerencia(
                UUID.randomUUID(),Instant.now().plusSeconds(600),"0001","Persona sintética","1.001","2.002","0","4.004",
                new com.ffdl.webjudicial.legacy.dto.LegacyCartera.ImportesSugeridos("CARTERA-1","1.001","2.002","4.004")));
        String ruta="/api/legacy/preparaciones/cartera/buscar";
        for(String rol:List.of("Admin","Asistente","Asesor legal")) {
            var session=sesion(rol,false);
            mvc.perform(post(ruta).session(session).contentType("application/json").content("{\"sucursalId\":7,\"codOpera\":\"0001\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post(ruta).session(session).cookie(new Cookie(cookies.csrfNombre(),"test"))
                    .header("X-XSRF-TOKEN","test").contentType("application/json").content("{\"sucursalId\":7,\"codOpera\":\"0001\"}"))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.codOpera").value("0001"))
                    .andExpect(jsonPath("$.gaEnmora").value("2.002"));
        }
        for(String rol:List.of("Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones"))
            mvc.perform(post(ruta).session(sesion(rol,false)).cookie(new Cookie(cookies.csrfNombre(),"test"))
                    .header("X-XSRF-TOKEN","test").contentType("application/json").content("{\"sucursalId\":7,\"codOpera\":\"0001\"}"))
                    .andExpect(status().isForbidden());
        mvc.perform(post(ruta).session(sesion("Admin",true)).cookie(new Cookie(cookies.csrfNombre(),"test"))
                .header("X-XSRF-TOKEN","test").contentType("application/json").content("{\"sucursalId\":7,\"codOpera\":\"0001\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(ruta).session(sesion("Admin",false)).param("codOpera","0001")).andExpect(status().isForbidden());
        verify(servicio,times(3)).buscarCartera(any());
    }

    @Test void busquedaRechazaParametrosAjenosYDuplicados() throws Exception {
        for(String cuerpo:List.of("{\"actorId\":99,\"codOpera\":\"A\"}","{\"codOpera\":\"A\",\"codOpera\":\"B\"}"))
            mvc.perform(post("/api/legacy/preparaciones/cartera/buscar").session(sesion("Admin",false))
                    .cookie(new Cookie(cookies.csrfNombre(),"test")).header("X-XSRF-TOKEN","test")
                    .contentType("application/json").content(cuerpo)).andExpect(status().isBadRequest());
        verify(servicio,never()).buscarCartera(any());
    }

}
