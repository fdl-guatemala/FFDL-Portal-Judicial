package com.ffdl.webjudicial.documentos.controller;

import com.ffdl.webjudicial.documentos.dto.DocumentoDto;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/documentos")
public class DocumentoController {
    private final DocumentoService service;

    public DocumentoController(DocumentoService service) { this.service = service; }

    @GetMapping
    public List<DocumentoDto> listar(@RequestParam(required = false) Integer casoId) {
        return service.listar(casoId);
    }

    @GetMapping("/{id}")
    public DocumentoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<DocumentoDto> crear(@Valid @RequestBody DocumentoDto dto) {
        DocumentoDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/documentos/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public DocumentoDto actualizar(@PathVariable Integer id, @Valid @RequestBody DocumentoDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
