package com.ffdl.webjudicial.auditoria.controller;

import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuditoriaExportacionesController {
    private final AuditoriaExportaciones auditoria;

    public AuditoriaExportacionesController(AuditoriaExportaciones auditoria) {
        this.auditoria = auditoria;
    }

    @GetMapping("/api/auditoria/exportaciones")
    public ResponseEntity<List<AuditoriaExportaciones.Evento>> listar(
            @RequestParam(required = false) @Min(1) Long antesDe,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int limite) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auditoria.listar(antesDe, limite));
    }
}
