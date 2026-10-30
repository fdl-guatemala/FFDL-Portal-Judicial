package com.ffdl.webjudicial.casos.service;

import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class Versiones {
    private Versiones() {}

    public static void exigir(Long esperada, Long actual) {
        if (esperada == null || esperada < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica la version esperada del registro");
        }
        if (!Objects.equals(esperada, actual)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El registro cambio; vuelve a consultarlo antes de editar");
        }
    }
}
