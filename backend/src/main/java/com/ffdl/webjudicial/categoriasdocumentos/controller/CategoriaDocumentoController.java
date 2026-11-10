package com.ffdl.webjudicial.categoriasdocumentos.controller;

import com.ffdl.webjudicial.categoriasdocumentos.dto.CategoriaDocumentoDto;
import com.ffdl.webjudicial.categoriasdocumentos.service.CategoriaDocumentoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/categorias-documentos", "/api/categorias-documento"})
public class CategoriaDocumentoController {
    private final CategoriaDocumentoService service;

    public CategoriaDocumentoController(CategoriaDocumentoService service) { this.service = service; }

    @GetMapping
    public List<CategoriaDocumentoDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public ResponseEntity<CategoriaDocumentoDto> obtener(@PathVariable Integer id) {
        var dto = service.obtener(id);
        return ResponseEntity.ok().eTag(com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(dto.id(), dto.nombre())).body(dto);
    }

    @PostMapping
    public ResponseEntity<CategoriaDocumentoDto> crear(@Valid @RequestBody CategoriaDocumentoDto dto) {
        var creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/categorias-documentos/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public CategoriaDocumentoDto actualizar(@PathVariable Integer id, @Valid @RequestBody CategoriaDocumentoDto dto,
                                            @RequestHeader(value = "If-Match", required = false) String condicion) {
        return service.actualizar(id, dto, condicion);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
