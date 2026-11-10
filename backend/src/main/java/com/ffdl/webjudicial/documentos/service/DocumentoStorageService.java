package com.ffdl.webjudicial.documentos.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentoStorageService {
    private static final int BUFFER_SIZE = 8192;
    private final Path root;

    public DocumentoStorageService(@Value("${app.documentos.storage-path}") String storagePath) {
        try {
            this.root = Paths.get(storagePath).toAbsolutePath().normalize();
            Files.createDirectories(root);
        } catch (IOException | InvalidPathException exception) {
            throw new IllegalStateException("No se pudo inicializar el almacenamiento de documentos", exception);
        }
    }

    public String guardar(MultipartFile archivo) {
        validar(archivo);
        String nombre = UUID.randomUUID().toString();
        Path destino = resolver(nombre);
        try (InputStream entrada = archivo.getInputStream()) {
            Files.copy(entrada, destino);
            return nombre;
        } catch (IOException exception) {
            eliminarSiExiste(destino);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo almacenar el documento", exception);
        }
    }

    public Resource cargarComoRecurso(String nombreArchivoUuid) {
        Path archivo = resolver(nombreArchivoUuid);
        if (!Files.isRegularFile(archivo)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo de documento no encontrado");
        }
        return new FileSystemResource(archivo);
    }

    public void eliminar(String nombreArchivoUuid) {
        Path archivo = resolver(nombreArchivoUuid);
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo eliminar el archivo de documento", exception);
        }
    }

    private void validar(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo es obligatorio y no puede estar vacio");
        }
        String original = archivo.getOriginalFilename();
        String extension = extension(original);
        byte[] cabecera;
        try (InputStream entrada = archivo.getInputStream()) {
            cabecera = entrada.readNBytes(BUFFER_SIZE);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No se pudo leer el archivo recibido", exception);
        }
        if (!tipoPermitido(extension, cabecera)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Solo se permiten archivos PDF, JPG/JPEG y PNG validos");
        }
    }

    private String extension(String original) {
        if (!StringUtils.hasText(original)) return "";
        String nombre = Paths.get(original).getFileName().toString().toLowerCase(Locale.ROOT);
        int punto = nombre.lastIndexOf('.');
        return punto < 0 ? "" : nombre.substring(punto + 1);
    }

    private boolean tipoPermitido(String extension, byte[] cabecera) {
        return switch (extension) {
            case "pdf" -> comienzaCon(cabecera, new byte[]{'%', 'P', 'D', 'F', '-'});
            case "jpg", "jpeg" -> cabecera.length >= 3
                    && (cabecera[0] & 0xff) == 0xff
                    && (cabecera[1] & 0xff) == 0xd8
                    && (cabecera[2] & 0xff) == 0xff;
            case "png" -> comienzaCon(cabecera,
                    new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a});
            default -> false;
        };
    }

    private boolean comienzaCon(byte[] valor, byte[] prefijo) {
        if (valor.length < prefijo.length) return false;
        for (int i = 0; i < prefijo.length; i++) {
            if (valor[i] != prefijo[i]) return false;
        }
        return true;
    }

    private Path resolver(String nombreArchivoUuid) {
        if (nombreArchivoUuid == null || !nombreArchivoUuid.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de archivo invalido");
        }
        Path resuelta = root.resolve(nombreArchivoUuid).normalize();
        if (!resuelta.startsWith(root)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ruta de archivo invalida");
        }
        return resuelta;
    }

    private void eliminarSiExiste(Path archivo) {
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException ignored) {
            // La excepcion original de almacenamiento conserva la respuesta al cliente.
        }
    }
}
