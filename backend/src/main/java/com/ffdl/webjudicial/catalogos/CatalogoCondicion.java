package com.ffdl.webjudicial.catalogos;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Precondición de contenido, comprobada mientras se mantiene el bloqueo de fila. */
public final class CatalogoCondicion {
    private CatalogoCondicion() {}

    public static String etiqueta(Integer id, String nombre) {
        try {
            return "\"" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((id + ":" + nombre).getBytes(StandardCharsets.UTF_8))) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void exigir(String recibida, Integer id, String nombre) {
        if (recibida == null || recibida.isBlank())
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Consulte el registro antes de editar");
        if (!etiqueta(id, nombre).equals(recibida))
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "El registro cambió; conserve sus datos y vuelva a consultar");
    }
}
