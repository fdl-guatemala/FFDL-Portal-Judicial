package com.ffdl.webjudicial.tiposgarantia.controller;

import com.ffdl.webjudicial.tiposgarantia.dto.TipoGarantiaDto;
import com.ffdl.webjudicial.tiposgarantia.service.TipoGarantiaService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tiposGarantia")
public class TipoGarantiaController {
    private final TipoGarantiaService service;

    public TipoGarantiaController(TipoGarantiaService service) { this.service = service; }

    @GetMapping
    public List<TipoGarantiaDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public ResponseEntity<TipoGarantiaDto> obtener(@PathVariable Integer id) {
        var dto = service.obtener(id);
        return ResponseEntity.ok().eTag(com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(dto.id(), dto.nombre())).body(dto);
    }

    @PostMapping
    public ResponseEntity<TipoGarantiaDto> crear(@Valid @RequestBody TipoGarantiaDto dto) {
        TipoGarantiaDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/tiposGarantia/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public TipoGarantiaDto actualizar(@PathVariable Integer id, @Valid @RequestBody TipoGarantiaDto dto,
                                      @RequestHeader(value = "If-Match", required = false) String condicion) {
        return service.actualizar(id, dto, condicion);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
