package com.ffdl.webjudicial.documentos.controller;

import com.ffdl.webjudicial.documentos.dto.DocumentoActualizacionDto;
import com.ffdl.webjudicial.documentos.dto.DocumentoDto;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/documentos")
public class DocumentoController {
    private final DocumentoService service;

    public DocumentoController(DocumentoService service) { this.service = service; }

    @GetMapping
    public List<DocumentoDto> listar(@RequestParam(required = false) Integer casoId) {
        return service.listar(casoId);
    }

    @GetMapping("/{id}")
    public DocumentoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentoDto> crear(@RequestParam("archivo") MultipartFile archivo,
                                              @RequestParam("casoId") Long casoId,
    @RequestParam(value = "demandadoId", required = false) Long demandadoId,
    @RequestParam("categoriaId") Long categoriaId) {
        int caso = entero(casoId, "casoId");
        Integer demandado = demandadoId == null ? null : entero(demandadoId, "demandadoId");
        int categoria = entero(categoriaId, "categoriaId");
        DocumentoDto creado = service.crear(archivo, caso, demandado, categoria);
        return ResponseEntity.created(URI.create("/api/documentos/" + creado.id())).body(creado);
    }

    @GetMapping("/{id}/descargar")
    public ResponseEntity<Resource> descargar(@PathVariable Integer id) {
        return responderArchivo(id, false);
    }

    @GetMapping("/{id}/ver")
    public ResponseEntity<Resource> ver(@PathVariable Integer id) {
        return responderArchivo(id, true);
    }

    private ResponseEntity<Resource> responderArchivo(Integer id, boolean previsualizar) {
        var archivo = service.archivo(id);
        var disposicion = previsualizar && !MediaType.APPLICATION_OCTET_STREAM.equals(archivo.mediaType())
                ? ContentDisposition.inline() : ContentDisposition.attachment();
        return ResponseEntity.ok()
                .contentType(archivo.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        disposicion.filename(archivo.nombre(), StandardCharsets.UTF_8).build().toString())
                .body(archivo.recurso());
    }

    @PutMapping("/{id}")
    public DocumentoDto actualizar(@PathVariable Integer id, @Valid @RequestBody DocumentoActualizacionDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }

    private int entero(Long valor, String campo) {
        if (valor == null || valor < 1 || valor > Integer.MAX_VALUE) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, campo + " invalido");
        }
        return valor.intValue();
    }
}
