package com.ffdl.webjudicial.auth.controller;

import com.ffdl.webjudicial.auth.dto.LoginRequest;
import com.ffdl.webjudicial.auth.dto.LoginResponse;
import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.service.AuthService;
import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    private final UsuarioSecurityService usuarios;

    public AuthController(AuthService service, UsuarioSecurityService usuarios) {
        this.service = service;
        this.usuarios = usuarios;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UsuarioAutenticadoDto> me(Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(usuarios.porId(Integer.valueOf(authentication.getName())));
    }
}
