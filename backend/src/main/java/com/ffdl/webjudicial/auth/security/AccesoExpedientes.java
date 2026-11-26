package com.ffdl.webjudicial.auth.security;

import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class AccesoExpedientes {
    private static final Set<String> EDITORES = Set.of(
            "Asistente", "Asesor legal");
    private static final Set<String> LECTORES_SUCURSAL = Set.of("Asistente", "Asesor legal", "Gerente de sucursal");
    private static final Set<String> LECTORES_GLOBALES = Set.of("Gerencia general", "Auditoria", "Jefe de operaciones");
    private final UsuarioSecurityService usuarios;

    public AccesoExpedientes(UsuarioSecurityService usuarios) { this.usuarios = usuarios; }

    public static String[] rolesLectura() {
        return Stream.concat(Stream.of("Admin"), Stream.concat(LECTORES_SUCURSAL.stream(), LECTORES_GLOBALES.stream()))
                .toArray(String[]::new);
    }

    public static String[] rolesEscritura() {
        return Stream.concat(Stream.of("Admin"), EDITORES.stream()).toArray(String[]::new);
    }

    public Alcance lectura() { return resolver(false); }
    public Lectura lecturaConRol() { return resolverConRol(false); }
    public Alcance escritura() { return resolver(true); }

    public Alcance administracion() {
        var alcance = lectura();
        alcance.exigirAdmin();
        return alcance;
    }

    public Alcance escrituraAdministrativa() {
        var alcance = escritura();
        alcance.exigirAdmin();
        return alcance;
    }

    public Alcance escrituraCatalogo() {
        var alcance = escritura();
        if (!alcance.admin() && !EDITORES.contains(usuarios.porId(alcance.usuarioId()).rol())) {
            throw denegado();
        }
        return alcance;
    }

    public Alcance eliminacionCatalogo() {
        var alcance = escrituraCatalogo();
        alcance.exigirAdmin();
        return alcance;
    }

    public Alcance creacionGrupo() {
        var alcance = escritura();
        if (!alcance.admin() && !EDITORES.contains(usuarios.porId(alcance.usuarioId()).rol())) throw denegado();
        return alcance;
    }

    private Alcance resolver(boolean escritura) {
        return resolverConRol(escritura).alcance();
    }

    private Lectura resolverConRol(boolean escritura) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) throw denegado();
        var vista = AutorizacionEfectiva.vistaPrevia();
        if (escritura && vista != null) throw denegado();
        var usuario = AutorizacionEfectiva.resolver(usuarios.porId(Integer.valueOf(authentication.getName())), vista);
        boolean admin = "Admin".equals(usuario.rol());
        boolean editor = EDITORES.contains(usuario.rol());
        boolean global = admin || LECTORES_GLOBALES.contains(usuario.rol());
        if ((!global && !LECTORES_SUCURSAL.contains(usuario.rol())) || (escritura && !admin && !editor)
                || (!global && usuario.sucursalId() == null)) throw denegado();
        return new Lectura(new Alcance(usuario.id(), usuario.sucursalId(), global, admin), usuario.rol());
    }

    public static AccessDeniedException denegado() {
        return new AccessDeniedException("Acceso denegado");
    }

    public record Alcance(Integer usuarioId, Integer sucursalId, boolean global, boolean admin) {
        public void exigirAdmin() { if (!admin) throw denegado(); }
    }

    public record Lectura(Alcance alcance, String rol) {}
}
