package com.ffdl.webjudicial.support;

import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

public final class DocumentoFixtures {
    public static final int CATEGORIA_OTRO = 5;

    private DocumentoFixtures() {}

    public static MockMultipartFile pdf(String nombre) {
        return new MockMultipartFile("archivo", nombre, MediaType.APPLICATION_PDF_VALUE,
                ("%PDF-1.7\n" + nombre).getBytes(StandardCharsets.US_ASCII));
    }
}
