package com.ffdl.webjudicial.tiposjuicio.controller;

import com.ffdl.webjudicial.tiposjuicio.dto.TipoJuicioDto;
import com.ffdl.webjudicial.tiposjuicio.service.TipoJuicioService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tiposJuicio")
public class TipoJuicioController {
    private final TipoJuicioService service;

    public TipoJuicioController(TipoJuicioService service) { this.service = service; }

    @GetMapping
    public List<TipoJuicioDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public TipoJuicioDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<TipoJuicioDto> crear(@Valid @RequestBody TipoJuicioDto dto) {
        TipoJuicioDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/tiposJuicio/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public TipoJuicioDto actualizar(@PathVariable Integer id, @Valid @RequestBody TipoJuicioDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
