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

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public int exigirActorReal() { return identidadReal().id(); }

    public record Cartera(int actor, String rol, Integer sucursalCuenta, int sucursal) {}

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Cartera exigirCartera(Integer destino) {
        return carteraReal(destino);
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void exigirCarteraParaConfirmar(Cartera esperado) {
        var cuentas = principal.queryForList("""
                SELECT u.activo AND r.nombre=? AND u.sucursal_id IS NOT DISTINCT FROM ? AS autorizada
                FROM public.usuarios u JOIN public.roles r ON r.id=u.rol_id WHERE u.id=? FOR SHARE OF u
                """, Boolean.class, esperado.rol(), esperado.sucursalCuenta(), esperado.actor());
        if (cuentas.isEmpty() || !esperado.equals(carteraReal(esperado.sucursal()))
                || !Boolean.TRUE.equals(cuentas.getFirst()))
            throw AccesoExpedientes.denegado();
    }

    private Cartera carteraReal(Integer destino) {
        if (principal == null) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Cartera no disponible");
        var usuario = identidadReal();
        if (!java.util.Set.of("Admin", "Asistente", "Asesor legal").contains(usuario.rol()))
            throw AccesoExpedientes.denegado();
        Integer sucursal = "Admin".equals(usuario.rol()) ? destino : usuario.sucursalId();
        if (sucursal == null || sucursal <= 0 || (!"Admin".equals(usuario.rol())
                && destino != null && !destino.equals(sucursal))) throw AccesoExpedientes.denegado();
        if (principal.queryForList("select id from public.sucursales where id=?", Integer.class, sucursal).isEmpty())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Sucursal no disponible");
        return new Cartera(usuario.id(), usuario.rol(), usuario.sucursalId(), sucursal);
    }

    String sesionId() {
        var sesion = peticion().getSession(false);
        if (sesion == null) throw AccesoExpedientes.denegado();
        return sesion.getId();
    }

    String revisionContexto() {
        if (!(peticion().getAttribute(SesionFilter.SESION) instanceof SesionResponse original))
            throw AccesoExpedientes.denegado();
        return original.vistaPrevia().revision();
    }

    private int adminReal() {
        var usuario = identidadReal();
        if (!"Admin".equals(usuario.rol())) throw AccesoExpedientes.denegado();
        return usuario.id();
    }

    private com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto identidadReal() {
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
        if (!usuario.id().equals(original.usuario().id())
                || !usuario.id().toString().equals(auth.getName()))
            throw AccesoExpedientes.denegado();

        contextos.exigirContextoRealVigente(request, actual);
        return usuario;
    }
}
