package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AutorizacionEfectiva;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class LegacyPreparacionAcceso {
    private final SesionService sesiones;
    private final VistaPreviaService contextos;
    private final JdbcTemplate principal;

    public LegacyPreparacionAcceso(SesionService sesiones, VistaPreviaService contextos, JdbcTemplate principal) {
        this.sesiones = sesiones;
        this.contextos = contextos;
        this.principal = principal;
    }

    // Una transacción nueva evita reutilizar la identidad leída antes de esperar un bloqueo.
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public int exigirAdminReal() {
        return adminReal();
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void exigirAdminParaConfirmar(int actor) {
        // FOR SHARE permite los KEY SHARE de las claves foráneas, pero serializa actualizaciones de la cuenta.
        if (principal.queryForList("select id from public.usuarios where id=? for share", Integer.class, actor).isEmpty()
                || adminReal() != actor) throw AccesoExpedientes.denegado();
    }

    <T> T coordinarSesion(Supplier<T> operacion) {
        var session = peticion().getSession(false);
        if (session == null) throw AccesoExpedientes.denegado();
        synchronized (sesiones.monitorContexto(session)) {
            return operacion.get();
        }
    }

    private static HttpServletRequest peticion() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos))
            throw AccesoExpedientes.denegado();
        return atributos.getRequest();
    }

    private int adminReal() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken
                || AutorizacionEfectiva.vistaPrevia() != null)
            throw AccesoExpedientes.denegado();

        var request = peticion();
        var session = request.getSession(false);
        if (session == null || !(request.getAttribute(SesionFilter.SESION) instanceof SesionResponse original)
                || original.vistaPrevia().activa())
            throw AccesoExpedientes.denegado();

        var actual = sesiones.validar(session);
        var usuario = actual.usuario();
        if (!"Admin".equals(usuario.rol()) || !usuario.id().equals(original.usuario().id())
                || !usuario.id().toString().equals(auth.getName()))
            throw AccesoExpedientes.denegado();

        contextos.exigirContextoRealVigente(request, actual);
        return usuario.id();
    }
}
