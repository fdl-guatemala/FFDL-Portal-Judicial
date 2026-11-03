package com.ffdl.webjudicial.usuarios.controller;

import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {
    private final UsuarioService service;

    public UsuarioController(UsuarioService service) { this.service = service; }

    @GetMapping
    public List<UsuarioDto> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public UsuarioDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<UsuarioDto> crear(@Valid @RequestBody UsuarioDto dto) {
        UsuarioDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/usuarios/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public UsuarioDto actualizar(@PathVariable Integer id, @Valid @RequestBody UsuarioDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id, @RequestParam(required = false) Long version) {
        service.eliminar(id, version);
        return ResponseEntity.noContent().build();
    }
}
