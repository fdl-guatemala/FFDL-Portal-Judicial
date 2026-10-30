package com.ffdl.webjudicial.estados.controller;

import com.ffdl.webjudicial.estados.dto.EstadoDto;
import com.ffdl.webjudicial.estados.service.EstadoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/estados")
public class EstadoController {
    private final EstadoService service;

    public EstadoController(EstadoService service) { this.service = service; }

    @GetMapping
    public List<EstadoDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public EstadoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<EstadoDto> crear(@Valid @RequestBody EstadoDto dto) {
        EstadoDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/estados/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public EstadoDto actualizar(@PathVariable Integer id, @Valid @RequestBody EstadoDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
