package com.ffdl.webjudicial.juzgados.controller;

import com.ffdl.webjudicial.juzgados.dto.JuzgadoDto;
import com.ffdl.webjudicial.juzgados.service.JuzgadoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/juzgados")
public class JuzgadoController {
    private final JuzgadoService service;

    public JuzgadoController(JuzgadoService service) { this.service = service; }

    @GetMapping
    public List<JuzgadoDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public ResponseEntity<JuzgadoDto> obtener(@PathVariable Integer id) {
        var dto = service.obtener(id);
        return ResponseEntity.ok().eTag(com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(dto.id(), dto.nombre())).body(dto);
    }

    @PostMapping
    public ResponseEntity<JuzgadoDto> crear(@Valid @RequestBody JuzgadoDto dto) {
        JuzgadoDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/juzgados/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public JuzgadoDto actualizar(@PathVariable Integer id, @Valid @RequestBody JuzgadoDto dto,
                                @RequestHeader(value = "If-Match", required = false) String condicion) {
        return service.actualizar(id, dto, condicion);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }

}
