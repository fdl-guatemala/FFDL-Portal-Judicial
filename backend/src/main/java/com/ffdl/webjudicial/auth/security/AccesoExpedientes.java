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
            "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones");
    private static final Set<String> LECTORES_GLOBALES = Set.of("Gerencia general", "Auditoria");
    private final UsuarioSecurityService usuarios;

    public AccesoExpedientes(UsuarioSecurityService usuarios) { this.usuarios = usuarios; }

    public static String[] rolesLectura() {
        return Stream.concat(Stream.of("Admin"), Stream.concat(EDITORES.stream(), LECTORES_GLOBALES.stream()))
                .toArray(String[]::new);
    }

    public static String[] rolesEscritura() {
        return Stream.concat(Stream.of("Admin"), EDITORES.stream()).toArray(String[]::new);
    }

    public Alcance lectura() { return resolver(false); }
    public Alcance escritura() { return resolver(true); }

    public Alcance administracion() {
        var alcance = lectura();
        alcance.exigirAdmin();
        return alcance;
    }

    public Alcance creacionGrupo() {
        var alcance = escritura();
        if (!alcance.admin() && !"Asistente".equals(usuarios.porId(alcance.usuarioId()).rol())) throw denegado();
        return alcance;
    }

    private Alcance resolver(boolean escritura) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) throw denegado();
        var usuario = usuarios.porId(Integer.valueOf(authentication.getName()));
        boolean admin = "Admin".equals(usuario.rol());
        boolean editor = EDITORES.contains(usuario.rol());
        boolean global = admin || LECTORES_GLOBALES.contains(usuario.rol());
        if ((!global && !editor) || (escritura && !admin && !editor)
                || (!global && usuario.sucursalId() == null)) throw denegado();
        return new Alcance(usuario.id(), usuario.sucursalId(), global, admin);
    }

    public static AccessDeniedException denegado() {
        return new AccessDeniedException("Acceso denegado");
    }

    public record Alcance(Integer usuarioId, Integer sucursalId, boolean global, boolean admin) {
        public void exigirAdmin() { if (!admin) throw denegado(); }
    }
}
