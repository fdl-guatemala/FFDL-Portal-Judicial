package com.ffdl.webjudicial.auth.service;

import com.ffdl.webjudicial.auth.dto.*;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final UsuarioRepository usuarios;
    private final SesionService sesiones;
    public AuthService(AuthenticationManager authenticationManager,UsuarioRepository usuarios,SesionService sesiones) {
        this.authenticationManager=authenticationManager; this.usuarios=usuarios; this.sesiones=sesiones;
    }
    @Transactional
    public SesionResponse login(LoginRequest request,HttpServletRequest http,HttpServletResponse response) {
        Contrasenas.validar(request.contrasena());
        // Proyeccion escalar: no cargar credenciales en el contexto JPA antes de esperar el bloqueo.
        usuarios.buscarIdPorCorreo(request.correo()).ifPresent(sesiones::coordinar);
        var usuario=usuarios.bloquearPorCorreo(request.correo());
        authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(request.correo(),request.contrasena()));
        return sesiones.establecer(usuario.orElseThrow(() -> new BadCredentialsException("Credenciales invalidas")),
                Boolean.TRUE.equals(request.mantenerSesion()),http,response);
    }
}
