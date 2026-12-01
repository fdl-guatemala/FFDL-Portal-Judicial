package com.ffdl.webjudicial.auth.service;

import com.ffdl.webjudicial.auth.config.VistaPreviaConfig;
import com.ffdl.webjudicial.auth.dto.*;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.roles.dto.RolDto;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import jakarta.servlet.http.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class VistaPreviaService {
    public static final String REVISION = "X-FFDL-Context";
    private static final String ESTADO = VistaPreviaService.class.getName();
    private static final List<String> ROLES = List.of("Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
            "Gerencia general", "Auditoria", "Jefe de operaciones");
    private static final Set<String> GLOBALES = Set.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones");
    private final VistaPreviaConfig config;
    private final RolRepository roles;
    private final SucursalRepository sucursales;
    private final ApplicationEventPublisher events;
    public VistaPreviaService(VistaPreviaConfig config, RolRepository roles, SucursalRepository sucursales,
                              ApplicationEventPublisher events) {
        this.config = config; this.roles = roles; this.sucursales = sucursales;
        this.events = events;
    }
    public record ContextoCambiado(String sessionId) {}
    public boolean habilitada() { return config.enabled(); }
    public VistaPreviaDto estado(HttpSession session) {
        if (session == null) return VistaPreviaDto.inactiva(false, "0");
        var estado = (Estado) session.getAttribute(ESTADO);
        if (estado != null && estado.vista().activa() && !habilitada()) throw AccesoExpedientes.denegado();
        return estado == null ? VistaPreviaDto.inactiva(false, "0") : estado.vista();
    }
    @Transactional(readOnly = true)
    public SesionResponse describir(SesionResponse original, HttpServletRequest request) {
        VistaPreviaDto vista = estado(request.getSession(false));
        boolean disponible = habilitada() && local(request) && "Admin".equals(original.usuario().rol());
        if (vista.activa() && !disponible) throw AccesoExpedientes.denegado();
        if (vista.activa() && (!Objects.equals(roles.findById(vista.rolId()).map(r -> r.getNombre()).orElse(null), vista.rol())
                || (vista.sucursalId() != null && !sucursales.existsById(vista.sucursalId())))) throw AccesoExpedientes.denegado();
        vista = new VistaPreviaDto(disponible, vista.activa(), vista.rolId(), vista.rol(), vista.sucursalId(), vista.revision());
        return new SesionResponse(original.usuario(), original.expiresAt(), original.persistente(), vista);
    }
    public void exigirRevision(HttpServletRequest request, VistaPreviaDto vista) {
        String supplied = request.getHeader(REVISION);
        if ((vista.activa() || supplied != null || !"0".equals(vista.revision())) && !vista.revision().equals(supplied))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Contexto cambiado; recupere la sesion");
    }
    public void exigirContextoRealVigente(HttpServletRequest request, SesionResponse actual) {
        if (!(request.getAttribute(SesionFilter.SESION) instanceof SesionResponse original)
                || original.vistaPrevia().activa() || !original.usuario().id().equals(actual.usuario().id()))
            throw AccesoExpedientes.denegado();
        var vista = estado(request.getSession(false));
        if (vista.activa()) throw AccesoExpedientes.denegado();
        exigirRevision(request, vista);
        if (!vista.revision().equals(original.vistaPrevia().revision()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Contexto cambiado; recupere la sesion");
    }
    private void exigirAdmin(SesionResponse sesion, HttpServletRequest request) {
        if (!habilitada() || !local(request)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!"Admin".equals(sesion.usuario().rol())) throw AccesoExpedientes.denegado();
    }
    @Transactional(readOnly = true)
    public List<RolDto> opciones(SesionResponse sesion, HttpServletRequest request) {
        exigirAdmin(sesion, request);
        return ROLES.stream().map(nombre -> roles.findByNombre(nombre).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Catalogo de roles incompleto")))
                .map(rol -> new RolDto(rol.getId(), rol.getNombre())).toList();
    }
    @Transactional(readOnly = true)
    public void cambiar(SesionResponse sesion, HttpServletRequest request, Integer rolId, Integer sucursalId) {
        exigirAdmin(sesion, request);
        exigirRevision(request, estado(request.getSession(false)));
        var rol = roles.findById(rolId).filter(r -> ROLES.contains(r.getNombre())).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rol de vista previa invalido"));
        if (GLOBALES.contains(rol.getNombre()) ? sucursalId != null : sucursalId == null || !sucursales.existsById(sucursalId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sucursal de vista previa invalida");
        var vista = new VistaPreviaDto(true, true, rol.getId(), rol.getNombre(), sucursalId, UUID.randomUUID().toString());
        request.getSession(false).setAttribute(ESTADO, new Estado(sesion.usuario().id(), vista));
        events.publishEvent(new ContextoCambiado(request.getSession(false).getId()));
        registrar("CAMBIAR", sesion.usuario().id(), vista);
    }
    public void salir(SesionResponse sesion, HttpServletRequest request) {
        exigirAdmin(sesion, request);
        var vista = estado(request.getSession(false));
        exigirRevision(request, vista);
        request.getSession(false).setAttribute(ESTADO, new Estado(sesion.usuario().id(),
                VistaPreviaDto.inactiva(true, UUID.randomUUID().toString())));
        events.publishEvent(new ContextoCambiado(request.getSession(false).getId()));
        registrar("VOLVER", sesion.usuario().id(), vista);
    }
    public void logout(HttpSession session) {
        if (session != null && session.getAttribute(ESTADO) instanceof Estado estado && estado.vista().activa())
            registrar("LOGOUT", estado.adminId(), estado.vista());
    }
    private void registrar(String accion, Integer adminId, VistaPreviaDto vista) {
        LoggerFactory.getLogger(VistaPreviaService.class).info(
                "evento=VISTA_PREVIA accion={} adminId={} rolId={} sucursalId={} soloLectura=true",
                accion, adminId, vista.rolId(), vista.sucursalId());
    }
    private static boolean local(HttpServletRequest request) {
        return Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1").contains(request.getRemoteAddr());
    }
    private record Estado(Integer adminId, VistaPreviaDto vista) {}
}
