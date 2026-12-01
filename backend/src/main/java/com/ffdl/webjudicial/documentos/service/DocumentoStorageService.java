package com.ffdl.webjudicial.documentos.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentoStorageService {
    private static final int TAMANO_CABECERA = 8;
    private final Path root;

    public DocumentoStorageService(@Value("${app.documentos.storage-path}") String storagePath) {
        try {
            this.root = Paths.get(storagePath).toAbsolutePath().normalize();
            Files.createDirectories(root);
        } catch (IOException | InvalidPathException exception) {
            throw new IllegalStateException("No se pudo inicializar el almacenamiento de documentos", exception);
        }
    }

    public ArchivoGuardado guardar(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo es obligatorio y no puede estar vacio");
        }
        String nombre = UUID.randomUUID().toString();
        Path destino = resolver(nombre);
        boolean creado = false;
        try (InputStream entrada = abrirCarga(archivo)) {
            byte[] cabecera = entrada.readNBytes(TAMANO_CABECERA);
            MediaType tipo = detectarTipo(cabecera);
            MediaType esperado = switch (extension(archivo.getOriginalFilename())) {
                case "pdf" -> MediaType.APPLICATION_PDF;
                case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
                case "png" -> MediaType.IMAGE_PNG;
                default -> null;
            };
            if (!tipo.equals(esperado)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Solo se permiten archivos PDF, JPG/JPEG y PNG validos");
            }
            try (OutputStream salida = Files.newOutputStream(destino, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                creado = true;
                salida.write(cabecera);
                entrada.transferTo(salida);
            }
            return new ArchivoGuardado(nombre, tipo);
        } catch (IOException exception) {
            if (creado) {
                try {
                    eliminar(nombre);
                } catch (RuntimeException limpieza) {
                    exception.addSuppressed(limpieza);
                }
            }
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

    public MediaType tipoParaDescarga(Resource recurso) {
        try (InputStream entrada = recurso.getInputStream()) {
            return detectarTipo(entrada.readNBytes(TAMANO_CABECERA));
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo leer el archivo de documento", exception);
        }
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

    private InputStream abrirCarga(MultipartFile archivo) {
        try {
            return archivo.getInputStream();
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No se pudo leer el archivo recibido", exception);
        }
    }

    private String extension(String original) {
        if (!StringUtils.hasText(original)) return "";
        String nombre = Paths.get(original).getFileName().toString().toLowerCase(Locale.ROOT);
        int punto = nombre.lastIndexOf('.');
        return punto < 0 ? "" : nombre.substring(punto + 1);
    }

    private MediaType detectarTipo(byte[] cabecera) {
        if (comienzaCon(cabecera, new byte[]{'%', 'P', 'D', 'F', '-'})) {
            return MediaType.APPLICATION_PDF;
        }
        if (comienzaCon(cabecera, new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff})) {
            return MediaType.IMAGE_JPEG;
        }
        if (comienzaCon(cabecera, new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a})) {
            return MediaType.IMAGE_PNG;
        }
        return MediaType.APPLICATION_OCTET_STREAM;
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

    public record ArchivoGuardado(String uuid, MediaType tipo) {}
}
