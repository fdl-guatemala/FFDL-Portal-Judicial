package com.ffdl.webjudicial.grupos.controller;

import com.ffdl.webjudicial.grupos.dto.GrupoDto;
import com.ffdl.webjudicial.grupos.service.GrupoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/grupos")
public class GrupoController {
    private final GrupoService service;

    public GrupoController(GrupoService service) { this.service = service; }

    @GetMapping
    public List<GrupoDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public GrupoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<GrupoDto> crear(@Valid @RequestBody GrupoDto dto) {
        GrupoDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/grupos/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public GrupoDto actualizar(@PathVariable Integer id, @Valid @RequestBody GrupoDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
