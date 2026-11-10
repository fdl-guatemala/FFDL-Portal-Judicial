package com.ffdl.webjudicial.catalogos;

import com.ffdl.webjudicial.oficiales.controller.OficialController;
import com.ffdl.webjudicial.tiposgarantia.controller.TipoGarantiaController;
import com.ffdl.webjudicial.tiposjuicio.controller.TipoJuicioController;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {com.ffdl.webjudicial.juzgados.controller.JuzgadoController.class,OficialController.class, TipoGarantiaController.class, TipoJuicioController.class})
public class CatalogoIntegridadHandler {
    @ExceptionHandler({DataIntegrityViolationException.class, PessimisticLockingFailureException.class})
    public ResponseEntity<Map<String, Object>> conflicto() {
        return ResponseEntity.status(409).body(Map.of("status", 409,
                "error", "Conflicto en el catálogo; conserve sus cambios y vuelva a consultar"));
    }
}
