package com.ffdl.webjudicial.casos.controller;

import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.service.CasoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/casos")
public class CasoController {
    private final CasoService service;

    public CasoController(CasoService service) { this.service = service; }

    @GetMapping
    public List<CasoDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public CasoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<CasoDto> crear(@Valid @RequestBody CasoDto dto) {
        CasoDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/casos/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public CasoDto actualizar(@PathVariable Integer id, @Valid @RequestBody CasoDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
