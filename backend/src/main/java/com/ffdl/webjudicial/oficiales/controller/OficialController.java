package com.ffdl.webjudicial.oficiales.controller;

import com.ffdl.webjudicial.oficiales.dto.OficialDto;
import com.ffdl.webjudicial.oficiales.service.OficialService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/oficiales")
public class OficialController {
    private final OficialService service;

    public OficialController(OficialService service) { this.service = service; }

    @GetMapping
    public List<OficialDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public OficialDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<OficialDto> crear(@Valid @RequestBody OficialDto dto) {
        OficialDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/oficiales/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public OficialDto actualizar(@PathVariable Integer id, @Valid @RequestBody OficialDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
