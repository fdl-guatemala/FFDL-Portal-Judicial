package com.ffdl.webjudicial.demandados.controller;

import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/demandados")
public class DemandadoController {
    private final DemandadoService service;

    public DemandadoController(DemandadoService service) { this.service = service; }

    @GetMapping
    public List<DemandadoDto> listar(@RequestParam(required = false) Integer casoId) {
        return service.listar(casoId);
    }

    @GetMapping("/{id}")
    public DemandadoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<DemandadoDto> crear(@Valid @RequestBody DemandadoDto dto) {
        DemandadoDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/demandados/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public DemandadoDto actualizar(@PathVariable Integer id, @Valid @RequestBody DemandadoDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
