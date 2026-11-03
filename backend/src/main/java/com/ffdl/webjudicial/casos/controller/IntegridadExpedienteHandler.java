package com.ffdl.webjudicial.casos.controller;

import com.ffdl.webjudicial.demandados.controller.DemandadoController;
import com.ffdl.webjudicial.grupos.controller.GrupoController;
import com.ffdl.webjudicial.actuaciones.controller.ActuacionController;
import com.ffdl.webjudicial.documentos.controller.DocumentoController;
import java.util.Map;
import com.ffdl.webjudicial.usuarios.controller.UsuarioController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {CasoController.class, RegistroExpedienteController.class, GrupoController.class, DemandadoController.class,
        ActuacionController.class, DocumentoController.class, UsuarioController.class})
public class IntegridadExpedienteHandler {
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> conflicto() {
        return ResponseEntity.status(409).body(Map.of("status", 409,
                "error", "La operacion entra en conflicto con la integridad del expediente"));
    }

    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class,
            org.springframework.dao.PessimisticLockingFailureException.class,
            jakarta.persistence.OptimisticLockException.class, jakarta.persistence.PessimisticLockException.class,
            jakarta.persistence.LockTimeoutException.class})
    public ResponseEntity<Map<String, Object>> concurrencia() {
        return ResponseEntity.status(409).body(Map.of("status", 409,
                "error", "Conflicto concurrente; vuelve a consultar el registro antes de reintentar"));
    }
}
