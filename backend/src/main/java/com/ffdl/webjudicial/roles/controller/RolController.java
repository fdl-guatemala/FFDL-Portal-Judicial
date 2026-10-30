package com.ffdl.webjudicial.roles.controller;

import com.ffdl.webjudicial.roles.dto.RolDto;
import com.ffdl.webjudicial.roles.service.RolService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/roles")
public class RolController {
    private final RolService service;

    public RolController(RolService service) { this.service = service; }

    @GetMapping
    public List<RolDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public RolDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<RolDto> crear(@Valid @RequestBody RolDto dto) {
        RolDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/roles/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public RolDto actualizar(@PathVariable Integer id, @Valid @RequestBody RolDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
