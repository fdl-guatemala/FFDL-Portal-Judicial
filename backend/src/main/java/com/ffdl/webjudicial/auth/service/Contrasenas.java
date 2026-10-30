package com.ffdl.webjudicial.auth.service;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class Contrasenas {
    private static final Pattern BCRYPT = Pattern.compile("\\$2[aby]\\$(0[4-9]|[12][0-9]|3[01])\\$[./A-Za-z0-9]{53}");

    private Contrasenas() {}

    public static boolean esBcrypt(String valor) {
        return valor != null && BCRYPT.matcher(valor).matches();
    }

    public static void validar(String valor) {
        if (valor == null || valor.isBlank() || valor.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contrasena debe contener entre 1 y 72 bytes UTF-8");
        }
    }
}
