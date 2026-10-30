package com.ffdl.webjudicial.auditoria.controller;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auditoria")
public class AuditoriaController {
    private final AuditoriaService service;

    public AuditoriaController(AuditoriaService service) { this.service = service; }

    @GetMapping
    public List<AuditoriaDto> listar(
            @RequestParam(required = false) String tabla,
            @RequestParam(required = false) Integer registroId) {
        return service.listar(tabla, registroId);
    }

    @GetMapping("/{id}")
    public AuditoriaDto obtener(@PathVariable Long id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<AuditoriaDto> crear(@Valid @RequestBody AuditoriaDto dto) {
        AuditoriaDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/auditoria/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public AuditoriaDto actualizar(@PathVariable Long id, @Valid @RequestBody AuditoriaDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
