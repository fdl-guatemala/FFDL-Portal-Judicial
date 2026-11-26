package com.ffdl.webjudicial.casos.controller;

import com.ffdl.webjudicial.casos.dto.*;
import com.ffdl.webjudicial.casos.service.RegistroExpedienteService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/casos")
public class RegistroExpedienteController {
    private final RegistroExpedienteService service;

    public RegistroExpedienteController(RegistroExpedienteService service) { this.service = service; }

    @PostMapping("/registro-completo")
    public ResponseEntity<RegistroCompletoRespuesta> registrar(@Valid @RequestBody RegistroCompletoEntradaDto dto) {
        var resultado = service.registrar(dto.valores(), dto.caso().presentes());
        return ResponseEntity.created(URI.create("/api/casos/" + resultado.caso().id())).body(resultado);
    }

    @PostMapping("/{casoId}/grupo")
    public ResponseEntity<RegistroCompletoRespuesta> vincular(@PathVariable Integer casoId,
                                                            @Valid @RequestBody VincularGrupoDto dto) {
        var resultado = service.vincular(casoId, dto);
        return ResponseEntity.created(URI.create("/api/grupos/" + resultado.grupo().id())).body(resultado);
    }
}
