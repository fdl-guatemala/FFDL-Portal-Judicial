package com.ffdl.webjudicial.correlativos.controller;
import com.ffdl.webjudicial.correlativos.service.CorrelativoService;
import com.ffdl.webjudicial.correlativos.dto.CorrelativoDto;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/sucursales/{id}/correlativo")
public class CorrelativoController {
    private final CorrelativoService service;
    public CorrelativoController(CorrelativoService service) { this.service=service; }
    @GetMapping public CorrelativoDto obtener(@PathVariable Integer id) { return service.obtener(id); }
    @GetMapping("/siguiente")
    public ResponseEntity<Map<String, Integer>> prever(@PathVariable Integer id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("siguiente", service.prever(id)));
    }
    @PutMapping public CorrelativoDto configurar(@PathVariable Integer id,@Valid @RequestBody CorrelativoDto dto) {
        return service.configurar(id,dto);
    }
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public org.springframework.http.ResponseEntity<java.util.Map<String,Object>> error(org.springframework.web.server.ResponseStatusException error) {
        return org.springframework.http.ResponseEntity.status(error.getStatusCode()).body(java.util.Map.of(
                "status", error.getStatusCode().value(), "error", error.getReason() == null ? "Configuración inválida" : error.getReason()));
    }
}

