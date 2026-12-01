package com.ffdl.webjudicial.documentos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.ffdl.webjudicial.support.DocumentoFixtures.pdf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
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
        var archivo = pdf("demanda.pdf");

        var guardado = storage.guardar(archivo);

        assertThat(guardado.uuid()).matches("[0-9a-f-]{36}");
        assertThat(guardado.tipo()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(Files.readAllBytes(temp.resolve("documentos").resolve(guardado.uuid()))).isEqualTo(archivo.getBytes());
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
    void eliminaCopiaParcialSiFallaLaLecturaDespuesDeLaCabecera() throws IOException {
        var storage = new DocumentoStorageService(temp.toString());
        byte[] cabecera = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        var archivo = new MockMultipartFile("archivo", "incompleto.pdf", MediaType.APPLICATION_PDF_VALUE, cabecera) {
            @Override
            public InputStream getInputStream() {
                return new SequenceInputStream(new ByteArrayInputStream(cabecera), new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("Fallo después de la cabecera");
                    }
                });
            }
        };

        assertThatThrownBy(() -> storage.guardar(archivo))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("No se pudo almacenar");
        try (var archivos = Files.list(temp)) {
            assertThat(archivos).isEmpty();
        }
    }

    @Test
    void rechazaNombreQueNoEsUuid() {
        var storage = new DocumentoStorageService(temp.resolve("documentos").toString());

        assertThatThrownBy(() -> storage.cargarComoRecurso("../secreto"))
                .isInstanceOf(ResponseStatusException.class);
    }
}
