package com.ffdl.webjudicial.auth.controller;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.roles.dto.RolDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth/preview")
@ConditionalOnProperty(name = "app.dev.permission-preview.enabled", havingValue = "true")
public class VistaPreviaController {
    private final VistaPreviaService service;
    public VistaPreviaController(VistaPreviaService service) { this.service = service; }
    @GetMapping("/roles")
    public ResponseEntity<List<RolDto>> roles(HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.opciones(sesion(request), request));
    }
    @PostMapping("/switch")
    public ResponseEntity<Void> cambiar(@Valid @RequestBody Cambio cambio, HttpServletRequest request) {
        service.cambiar(sesion(request), request, cambio.rolId(), cambio.sucursalId());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @PostMapping("/exit")
    public ResponseEntity<Void> salir(HttpServletRequest request) {
        service.salir(sesion(request), request);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    private SesionResponse sesion(HttpServletRequest request) { return (SesionResponse) request.getAttribute(SesionFilter.SESION); }
    public record Cambio(@NotNull @Positive Integer rolId, @Positive Integer sucursalId) {}
}
