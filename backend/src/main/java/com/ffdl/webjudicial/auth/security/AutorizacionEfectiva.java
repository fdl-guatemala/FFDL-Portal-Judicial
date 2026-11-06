package com.ffdl.webjudicial.auth.security;

import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import org.springframework.security.core.context.SecurityContextHolder;

public final class AutorizacionEfectiva {
    private AutorizacionEfectiva() {}
    public static VistaPreviaDto vistaPrevia() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getDetails() instanceof VistaPreviaDto vista && vista.activa() ? vista : null;
    }
    public static UsuarioAutenticadoDto resolver(UsuarioAutenticadoDto original, VistaPreviaDto vista) {
        if (vista == null || !vista.activa()) return original;
        if (!"Admin".equals(original.rol())) throw AccesoExpedientes.denegado();
        return new UsuarioAutenticadoDto(original.id(), original.nombre(), original.correo(),
                vista.rolId(), vista.rol(), vista.sucursalId());
    }
}
