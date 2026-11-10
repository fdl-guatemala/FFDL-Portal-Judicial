package com.ffdl.webjudicial.documentos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class DocumentoStorageServiceTests {
    @TempDir
    Path temp;

    @Test
    void guardaPdfConNombreFisicoUuid() throws Exception {
        var storage = new DocumentoStorageService(temp.resolve("documentos").toString());
        var archivo = new MockMultipartFile("archivo", "demanda.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.7".getBytes());

        String uuid = storage.guardar(archivo);

        assertThat(uuid).matches("[0-9a-f-]{36}");
        assertThat(Files.isRegularFile(temp.resolve("documentos").resolve(uuid))).isTrue();
    }

    @Test
    void rechazaExtensionConContenidoInvalido() {
        var storage = new DocumentoStorageService(temp.resolve("documentos").toString());
        var archivo = new MockMultipartFile("archivo", "imagen.png", MediaType.IMAGE_PNG_VALUE,
                "no es png".getBytes());

        assertThatThrownBy(() -> storage.guardar(archivo))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Solo se permiten");
    }

    @Test
    void rechazaNombreQueNoEsUuid() {
        var storage = new DocumentoStorageService(temp.resolve("documentos").toString());

        assertThatThrownBy(() -> storage.cargarComoRecurso("../secreto"))
                .isInstanceOf(ResponseStatusException.class);
    }
}
