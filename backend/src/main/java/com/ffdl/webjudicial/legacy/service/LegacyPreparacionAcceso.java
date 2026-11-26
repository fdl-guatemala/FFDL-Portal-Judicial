package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AutorizacionEfectiva;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

public class LegacyPreparacionAcceso {
    private final SesionService sesiones;
    private final VistaPreviaService contextos;

    public LegacyPreparacionAcceso(SesionService sesiones, VistaPreviaService contextos) {
        this.sesiones = sesiones;
        this.contextos = contextos;
    }

    // Una transacción nueva evita reutilizar la identidad leída antes de esperar un bloqueo.
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public int exigirAdminReal() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken
                || AutorizacionEfectiva.vistaPrevia() != null
                || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos))
            throw AccesoExpedientes.denegado();

        var request = atributos.getRequest();
        var session = request.getSession(false);
        if (session == null || !(request.getAttribute(SesionFilter.SESION) instanceof SesionResponse original)
                || original.vistaPrevia().activa())
            throw AccesoExpedientes.denegado();

        var usuario = sesiones.validar(session).usuario();
        if (!"Admin".equals(usuario.rol()) || !usuario.id().equals(original.usuario().id())
                || !usuario.id().toString().equals(auth.getName()))
            throw AccesoExpedientes.denegado();

        var vista = contextos.estado(session);
        if (vista.activa()) throw AccesoExpedientes.denegado();
        contextos.exigirRevision(request, vista);
        if (!vista.revision().equals(original.vistaPrevia().revision()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Contexto cambiado; recupere la sesion");
        return usuario.id();
    }
}
