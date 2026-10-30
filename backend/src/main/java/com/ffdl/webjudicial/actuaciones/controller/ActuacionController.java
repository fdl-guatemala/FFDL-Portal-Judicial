package com.ffdl.webjudicial.actuaciones.controller;

import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/actuaciones")
public class ActuacionController {
    private final ActuacionService service;

    public ActuacionController(ActuacionService service) { this.service = service; }

    @GetMapping
    public List<ActuacionDto> listar(@RequestParam(required = false) Integer casoId,
                                    @RequestParam(required = false) Integer demandadoId) {
        return demandadoId == null ? service.listar(casoId) : service.historialDemandado(casoId, demandadoId);
    }

    @GetMapping("/{id}")
    public ActuacionDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<ActuacionDto> crear(@Valid @RequestBody ActuacionDto dto) {
        ActuacionDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/actuaciones/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public ActuacionDto actualizar(@PathVariable Integer id, @Valid @RequestBody ActuacionDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
