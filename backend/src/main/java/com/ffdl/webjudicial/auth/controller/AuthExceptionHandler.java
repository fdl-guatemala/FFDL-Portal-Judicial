package com.ffdl.webjudicial.auth.controller;

import com.ffdl.webjudicial.auth.security.SecurityErrors;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = AuthController.class)
public class AuthExceptionHandler {
    private final SecurityErrors errors;

    public AuthExceptionHandler(SecurityErrors errors) { this.errors = errors; }

    @ExceptionHandler(AuthenticationException.class)
    public void credencialesInvalidas(AuthenticationException exception, HttpServletRequest request,
                                     HttpServletResponse response) throws IOException {
        errors.commence(request, response, exception);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> solicitudInvalida() {
        return ResponseEntity.badRequest().body(Map.of("status", 400, "error", "Solicitud de autenticacion invalida"));
    }
}
