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

@RestControllerAdvice(assignableTypes = {AuthController.class, VistaPreviaController.class})
public class AuthExceptionHandler {
    private final SecurityErrors errors;

    @ExceptionHandler({org.springframework.dao.DataAccessException.class, org.springframework.transaction.TransactionException.class})
    public void noDisponible(HttpServletResponse response) throws IOException { errors.unavailable(response); }

    public AuthExceptionHandler(SecurityErrors errors) { this.errors = errors; }

    @ExceptionHandler(AuthenticationException.class)
    public void credencialesInvalidas(AuthenticationException exception, HttpServletRequest request,
                                     HttpServletResponse response) throws IOException {
        errors.commence(request, response, exception);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, org.springframework.http.converter.HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, Object>> solicitudInvalida() {
        return ResponseEntity.badRequest().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(Map.of("status", 400, "error", "Solicitud de autenticacion invalida"));
    }
}
