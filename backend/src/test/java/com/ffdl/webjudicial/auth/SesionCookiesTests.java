package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.security.SesionCookies;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;

class SesionCookiesTests {
    @Test void logoutNoNecesitaPostgres() {
        var usuarios=org.mockito.Mockito.mock(com.ffdl.webjudicial.usuarios.repository.UsuarioRepository.class);
        var identidad=org.mockito.Mockito.mock(com.ffdl.webjudicial.auth.service.UsuarioSecurityService.class);
        var registry=new org.springframework.security.core.session.SessionRegistryImpl();
        var cookies=new SesionCookies(new MockEnvironment());
        var servicio=new com.ffdl.webjudicial.auth.service.SesionService(usuarios,identidad,java.time.Clock.systemUTC(),registry,
                new org.springframework.security.web.context.HttpSessionSecurityContextRepository(),cookies);
        var request=new org.springframework.mock.web.MockHttpServletRequest();
        var session=(org.springframework.mock.web.MockHttpSession)request.getSession(true);
        registry.registerNewSession(session.getId(),"1");
        var response=new MockHttpServletResponse();
        servicio.logout(request,response);
        assertThat(session.isInvalid()).isTrue();
        assertThat(registry.getAllSessions("1",false)).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(usuarios,identidad);
    }
    @Test void produccionSeguraYExcepcionSoloDev() {
        var environment = new MockEnvironment();
        var response = new MockHttpServletResponse();
        new SesionCookies(environment).escribir(response, "protegido", false);
        assertThat(response.getHeader("Set-Cookie")).startsWith("__Host-FFDL-SESSION=").contains("Secure", "HttpOnly", "SameSite=Lax", "Path=/").doesNotContain("Domain", "Max-Age", "Expires");
        environment.setProperty("app.security.session.local-http", "true");
        assertThatIllegalStateException().isThrownBy(() -> new SesionCookies(environment));
        environment.setActiveProfiles("prod");
        assertThatIllegalStateException().isThrownBy(() -> new SesionCookies(environment));
        environment.setActiveProfiles("dev", "prod");
        assertThatIllegalStateException().isThrownBy(() -> new SesionCookies(environment));
        environment.setActiveProfiles("dev");
        var local = new SesionCookies(environment);
        var devResponse = new MockHttpServletResponse();
        local.escribir(devResponse, "protegido", true);
        assertThat(devResponse.getHeader("Set-Cookie")).startsWith("FFDL-SESSION=").contains("Max-Age=604800", "HttpOnly", "SameSite=Lax").doesNotContain("Secure");
        environment.setProperty("server.servlet.session.persistent","true");
        assertThatIllegalStateException().isThrownBy(() -> new SesionCookies(environment));
    }
}
