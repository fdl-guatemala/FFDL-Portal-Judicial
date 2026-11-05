package com.ffdl.webjudicial.auth.security;

import jakarta.servlet.http.*;
import java.time.Duration;
import java.util.Arrays;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.stereotype.Component;

@Component
public class SesionCookies {
    private final boolean secure;
    public SesionCookies(Environment environment) {
        if (environment.getProperty("server.servlet.session.persistent", Boolean.class, false)) {
            throw new IllegalStateException("La persistencia de HttpSession debe permanecer desactivada");
        }
        boolean local = environment.getProperty("app.security.session.local-http", Boolean.class, false);
        if (local && !Arrays.equals(environment.getActiveProfiles(), new String[]{"dev"})) {
            throw new IllegalStateException("Cookies HTTP solo se permiten con dev como unico perfil");
        }
        secure = !local;
    }
    public String nombre() { return secure ? "__Host-FFDL-SESSION" : "FFDL-SESSION"; }
    public String csrfNombre() { return secure ? "__Host-XSRF-TOKEN" : "XSRF-TOKEN"; }
    public String leer(HttpServletRequest request) {
        String value = null;
        if (request.getCookies() != null) for (Cookie cookie : request.getCookies()) {
            if (nombre().equals(cookie.getName())) {
                if (value != null) throw new BadCredentialsException("Cookie de sesion ambigua");
                value = cookie.getValue();
            }
        }
        return value;
    }
    public void escribir(HttpServletResponse response, String secreto, boolean persistente) {
        var cookie = base(secreto);
        if (persistente) cookie.maxAge(Duration.ofDays(7));
        // Sustituir la cookie del contenedor sin duplicarla ni modificar otras cookies.
        var otras = response.getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(value -> !value.startsWith(nombre()+"=")).toList();
        response.setHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
        otras.forEach(value -> response.addHeader(HttpHeaders.SET_COOKIE,value));
    }
    public void borrar(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, base("").maxAge(Duration.ZERO).build().toString());
    }
    private ResponseCookie.ResponseCookieBuilder base(String valor) {
        return ResponseCookie.from(nombre(), valor).httpOnly(true).secure(secure).sameSite("Lax").path("/");
    }
    public CookieCsrfTokenRepository csrfRepository() {
        var repository = new CookieCsrfTokenRepository();
        repository.setCookieName(csrfNombre());
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie.httpOnly(false).secure(secure).sameSite("Lax"));
        return repository;
    }
}
