package com.ffdl.webjudicial.auth.security;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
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
    private final VistaPreviaService vistaPrevia;
    private final boolean coordinarContexto;

    public SesionFilter(SesionService sesiones, SesionCookies cookies, SecurityErrors errors, VistaPreviaService vistaPrevia) {
        this(sesiones, cookies, errors, vistaPrevia, false);
    }

    public SesionFilter(SesionService sesiones, SesionCookies cookies, SecurityErrors errors,
                        VistaPreviaService vistaPrevia, boolean coordinarContexto) {
        this.sesiones = sesiones; this.cookies = cookies; this.errors = errors; this.vistaPrevia = vistaPrevia;
        this.coordinarContexto = coordinarContexto;
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return ruta(request).equals("/api/auth/csrf");
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var session = request.getSession(false);
        // Una transicion espera a las peticiones anteriores de esta sesion, incluso escrituras.
        // El contexto no puede cambiar mientras una consulta se esta autorizando/ejecutando.
        if (session != null && (vistaPrevia.habilitada() || coordinarContexto || ruta(request).equals("/api/auth/login"))) {
            synchronized (sesiones.monitorContexto(session)) { procesar(request, response, chain); }
        } else procesar(request, response, chain);
    }
    private static String ruta(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
    private void procesar(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = ruta(request);
        try {
            cookies.leer(request); // Rechaza cookies ambiguas.
            var httpSession = request.getSession(false);
            if (path.equals("/api/auth/logout")) {
                vistaPrevia.logout(httpSession);
            } else if (path.equals("/api/auth/login")) {
                if (httpSession != null && vistaPrevia.estado(httpSession).activa()) throw AccesoExpedientes.denegado();
            } else if (httpSession != null) {
                SesionResponse sesion = vistaPrevia.describir(sesiones.validar(httpSession), request);
                var vista = sesion.vistaPrevia();
                if (!path.equals("/api/auth/me")) vistaPrevia.exigirRevision(request, vista);
                if (vista.activa() && !request.getMethod().equals("GET")
                        && !(request.getMethod().equals("POST") && (path.equals("/api/auth/preview/switch") || path.equals("/api/auth/preview/exit"))))
                    throw AccesoExpedientes.denegado();
                var efectiva = AutorizacionEfectiva.resolver(sesion.usuario(), vista);
                var authentication = UsernamePasswordAuthenticationToken.authenticated(sesion.usuario().id().toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + efectiva.rol())));
                authentication.setDetails(vista);
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
                request.setAttribute(SESION, sesion);
                response.setHeader(VistaPreviaService.REVISION, vista.revision());
                if (vista.activa()) response.setHeader("Cache-Control", "no-store");
            }
        } catch (org.springframework.security.access.AccessDeniedException e) {
            errors.handle(request, response, e); return;
        } catch (org.springframework.web.server.ResponseStatusException e) {
            response.setStatus(e.getStatusCode().value());
            response.setHeader("Cache-Control", "no-store");
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":" + e.getStatusCode().value() + ",\"error\":\"Contexto cambiado; recupere la sesion\",\"code\":\"PREVIEW_CONTEXT_CHANGED\"}");
            return;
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
