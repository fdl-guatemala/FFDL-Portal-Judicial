package com.ffdl.webjudicial.auth.controller;

import com.ffdl.webjudicial.auth.dto.*;
import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.auth.security.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.web.csrf.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    private final SesionService sesiones;
    private final SesionCookies cookies;
    private final CookieCsrfTokenRepository csrf;
    public AuthController(AuthService service, SesionService sesiones, SesionCookies cookies, CookieCsrfTokenRepository csrf) {
        this.service = service; this.sesiones = sesiones; this.cookies = cookies; this.csrf = csrf;
    }
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken(); // Materializa el token diferido antes del primer POST.
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @PostMapping("/login")
    public ResponseEntity<SesionResponse> login(@Valid @RequestBody LoginRequest body,
                                               HttpServletRequest request, HttpServletResponse response) {
        var sesion = service.login(body, request, response);
        cookies.escribir(response, request.getSession(false).getId(), sesion.persistente());
        renovarCsrf(request, response);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(sesion);
    }
    @GetMapping("/me")
    public ResponseEntity<SesionResponse> me(HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body((SesionResponse) request.getAttribute(SesionFilter.SESION));
    }
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        sesiones.logout(request, response);
        renovarCsrf(request, response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    private void renovarCsrf(HttpServletRequest request, HttpServletResponse response) {
        csrf.saveToken(csrf.generateToken(request), request, response);
    }
}
