package com.ffdl.webjudicial.auth.security;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.service.SesionService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class SesionFilter extends OncePerRequestFilter {
    public static final String SESION = SesionFilter.class.getName();
    private final SesionService sesiones;
    private final SesionCookies cookies;
    private final SecurityErrors errors;
    public SesionFilter(SesionService sesiones, SesionCookies cookies, SecurityErrors errors) {
        this.sesiones = sesiones; this.cookies = cookies; this.errors = errors;
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals("/api/auth/login") || path.equals("/api/auth/logout") || path.equals("/api/auth/csrf");
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            cookies.leer(request); // Rechaza cookies ambiguas.
            var httpSession = request.getSession(false);
            if (httpSession != null) {
                SesionResponse sesion = sesiones.validar(httpSession);
                var authentication = UsernamePasswordAuthenticationToken.authenticated(sesion.usuario().id().toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + sesion.usuario().rol())));
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
                request.setAttribute(SESION, sesion);
            }
        } catch (AuthenticationException e) {
            var session = request.getSession(false);
            if (session != null) sesiones.invalidar(session);
            SecurityContextHolder.clearContext();
            cookies.borrar(response);
            errors.commence(request, response, e); return;
        } catch (DataAccessException | org.springframework.transaction.TransactionException e) {
            errors.unavailable(response); return;
        }
        chain.doFilter(request, response);
    }
}
