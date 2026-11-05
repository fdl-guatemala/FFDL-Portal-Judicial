package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class SesionesSegurasTests {
    static final Instant INICIO=Instant.parse("2026-11-05T12:00:00Z");
    static final String PASSWORD="Solo-pruebas-123!";
    static final String HASH=new BCryptPasswordEncoder().encode(PASSWORD);
    @Autowired MockMvc mvc; @Autowired UsuarioRepository usuarios; @Autowired RolRepository roles;
    @Autowired SesionCookies cookies; @Autowired SesionService sesiones; @Autowired UsuarioService administracion;
    @Autowired PlatformTransactionManager manager; @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired com.ffdl.webjudicial.sucursales.repository.SucursalRepository sucursales;
    @MockitoBean Clock clock;
    Usuario usuario,admin;
    final List<MockHttpSession> abiertas=new ArrayList<>();
    final List<Integer> sucursalesCreadas=new ArrayList<>();
    String correoNuevo;
    @BeforeEach void preparar() {
        when(clock.instant()).thenReturn(INICIO);
        usuario=usuarios.saveAndFlush(new Usuario("Sesion",UUID.randomUUID()+"@example.test",HASH,roles.findByNombre("Auditoria").orElseThrow(),null));
        admin=usuarios.saveAndFlush(new Usuario("Admin",UUID.randomUUID()+"@example.test",HASH,roles.findByNombre("Admin").orElseThrow(),null));
    }
    @AfterEach void limpiar() {
        SecurityContextHolder.clearContext(); abiertas.forEach(sesiones::invalidar);
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            jdbc.update("delete from auditoria where usuario_id=?",admin.getId());
            jdbc.update("delete from usuarios where id in (?,?)",usuario.getId(),admin.getId());
            sucursalesCreadas.forEach(id -> jdbc.update("delete from sucursales where id=?",id));
        });
    }
    Cookie csrf() throws Exception {
        return mvc.perform(get("/api/auth/csrf")).andExpect(status().isNoContent()).andReturn().getResponse().getCookie(cookies.csrfNombre());
    }
    MockHttpServletRequestBuilder entrada(boolean persistente,Cookie csrf) {
        return post("/api/auth/login").cookie(csrf).header("X-XSRF-TOKEN",csrf.getValue()).contentType("application/json")
            .content("{\"correo\":\""+usuario.getCorreo()+"\",\"contrasena\":\""+PASSWORD+"\",\"mantenerSesion\":"+persistente+"}");
    }
    MvcResult login(boolean persistente) throws Exception {
        var result=mvc.perform(entrada(persistente,csrf())).andExpect(status().isOk()).andExpect(jsonPath("accessToken").doesNotExist()).andReturn();
        abiertas.add((MockHttpSession)result.getRequest().getSession(false)); return result;
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void limitesAbsolutosYCookiesSinRenovacion(boolean persistente) throws Exception {
        var result=login(persistente); var session=(MockHttpSession)result.getRequest().getSession(false);
        Cookie cookie=result.getResponse().getCookie(cookies.nombre());
        assertThat(cookie.isHttpOnly()).isTrue(); assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/"); assertThat(cookie.getDomain()).isNull();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(cookie.getMaxAge()).isEqualTo(persistente?604800:-1);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(cookie.getValue(),PASSWORD,HASH);
        Instant fin=INICIO.plusSeconds(persistente?604800:3600);
        when(clock.instant()).thenReturn(fin.minusNanos(1));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("expiresAt").value(fin.toString())).andExpect(header().doesNotExist("Set-Cookie"));
        when(clock.instant()).thenReturn(fin);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
    }
    @Test void csrfLogoutYFijacion() throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        var first=login(false); var session=(MockHttpSession)first.getRequest().getSession(false);
        var xsrf=first.getResponse().getCookie(cookies.csrfNombre());
        mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isForbidden());
        var second=mvc.perform(entrada(true,xsrf).session(session)).andExpect(status().isOk()).andReturn();
        var next=(MockHttpSession)second.getRequest().getSession(false);abiertas.add(next);
        assertThat(next.getId()).isNotEqualTo(session.getId()); assertThat(session.isInvalid()).isTrue();
        var token=second.getResponse().getCookie(cookies.csrfNombre()); assertThat(token.getValue()).isNotEqualTo(xsrf.getValue());
        mvc.perform(post("/api/auth/logout").session(next).cookie(token).header("X-XSRF-TOKEN",token.getValue())).andExpect(status().isNoContent());
        assertThat(next.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/me").cookie(second.getResponse().getCookie(cookies.nombre()))).andExpect(status().isUnauthorized());
    }
    void actualizar(String nombre,String password,boolean activo,Integer rol,Integer sucursal,boolean rollback) {
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(admin.getId().toString(),null,List.of()));
        SecurityContextHolder.setContext(context);
        try { new TransactionTemplate(manager).executeWithoutResult(status -> {
            var u=usuarios.findById(usuario.getId()).orElseThrow();
            administracion.actualizar(u.getId(),new UsuarioDto(null,nombre,correoNuevo==null?u.getCorreo():correoNuevo,password,rol,sucursal,activo,null,u.getVersion()));
            if(rollback)status.setRollbackOnly();
        }); } finally { SecurityContextHolder.clearContext(); }
    }
    @Test void desactivacionYReactivacionNoRevivenSesion() throws Exception {
        var session=(MockHttpSession)login(true).getRequest().getSession(false);
        actualizar("Sesion",PASSWORD,false,usuario.getRol().getId(),null,false);
        actualizar("Sesion",PASSWORD,true,usuario.getRol().getId(),null,false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
    @Test void nombreYRollbackConservanSesionPeroContrasenaRevoca() throws Exception {
        var session=(MockHttpSession)login(false).getRequest().getSession(false);
        actualizar("Corregido",PASSWORD,true,usuario.getRol().getId(),null,false);
        assertThat(usuarios.findById(usuario.getId()).orElseThrow().getContrasenaHash()).isEqualTo(HASH);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("usuario.nombre").value("Corregido"));
        actualizar("Corregido","Otra-clave-segura-123!",true,usuario.getRol().getId(),null,true);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());
        actualizar("Corregido","Otra-clave-segura-123!",true,usuario.getRol().getId(),null,false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
    @ParameterizedTest @ValueSource(strings={"Admin","Asistente","Asesor legal","Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones"})
    void sieteRoles(String rol) throws Exception {
        new TransactionTemplate(manager).executeWithoutResult(status -> { var u=usuarios.findById(usuario.getId()).orElseThrow();u.setRol(roles.findByNombre(rol).orElseThrow());usuarios.saveAndFlush(u); });
        var session=(MockHttpSession)login(false).getRequest().getSession(false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("usuario.rol").value(rol));
        mvc.perform(get("/api/usuarios").session(session)).andExpect(status().is(rol.equals("Admin")?200:403));
    }
    @Test void cambioRolRevoca() throws Exception {
        var session=(MockHttpSession)login(false).getRequest().getSession(false);
        actualizar("Sesion",PASSWORD,true,roles.findByNombre("Asistente").orElseThrow().getId(),null,false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
    @Test void cookieDesconocidaYBearerNoAutentican() throws Exception {
        mvc.perform(get("/api/auth/me").cookie(new Cookie(cookies.nombre(),"desconocida"))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer antiguo")).andExpect(status().isUnauthorized());
    }
    @Test void cambioSucursalRevoca() throws Exception {
        var session=(MockHttpSession)login(false).getRequest().getSession(false);
        var sede=sucursales.saveAndFlush(new com.ffdl.webjudicial.sucursales.entity.Sucursal(UUID.randomUUID().toString().substring(0,8),"Prueba de sesion"));
        sucursalesCreadas.add(sede.getId());
        actualizar("Sesion",PASSWORD,true,usuario.getRol().getId(),sede.getId(),false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
    @Test void cambioCorreoRevoca() throws Exception {
        var session=(MockHttpSession)login(false).getRequest().getSession(false);
        correoNuevo=UUID.randomUUID()+"@example.test";
        actualizar("Sesion",PASSWORD,true,usuario.getRol().getId(),null,false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
}
