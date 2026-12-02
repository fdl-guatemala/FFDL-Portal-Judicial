package com.ffdl.webjudicial.legacy.controller;

import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.legacy.service.LegacyPreviewService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/legacy/previews")
@ConditionalOnProperty(name = "legacy.preview.enabled", havingValue = "true")
public class LegacyPreviewController {
    private final LegacyPreviewService service;
    private final com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso acceso;

    public LegacyPreviewController(LegacyPreviewService service, com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso acceso) {
        this.service = service;
        this.acceso = acceso;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Summary> create(HttpServletRequest request,
                                           @RequestParam("file") MultipartFile file,
                                           @RequestParam(defaultValue = "EXCEL") String fuente,
                                           @RequestParam(required = false) Integer sucursalId) {
        var session = request.getSession(false);
        if (session == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesión no disponible");
        if (!java.util.Set.of("EXCEL", "CARTERA").contains(fuente))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fuente inválida");
        var destino = "CARTERA".equals(fuente) ? acceso.exigirCartera(sucursalId) : null;
        if (destino == null) acceso.exigirAdminReal();
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.create(owner(request), file, session.getId(), destino == null ? null : destino.sucursal()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Summary> summary(HttpServletRequest request,
                                            @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resumenAutorizado(request, id));
    }

    @GetMapping("/{id}/operations")
    public ResponseEntity<Page> operations(HttpServletRequest request,
                                            @PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size,
                                            @RequestParam(required = false) Validation validation,
                                            @RequestParam(required = false) Review review,
                                            @RequestParam(required = false) Block block) {
        resumenAutorizado(request, id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.operations(owner(request), id, page, size, validation, review, block));
    }

    private Summary resumenAutorizado(HttpServletRequest request, UUID id) {
        var resumen = service.summary(owner(request), id);
        if ("CARTERA".equals(resumen.fuente())) acceso.exigirCartera(resumen.sucursalId());
        else acceso.exigirAdminReal();
        return resumen;
    }

    private int owner(HttpServletRequest request) {
        if (request.getAttribute(SesionFilter.SESION) instanceof SesionResponse session)
            return session.usuario().id();
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesión no disponible");
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> previewError(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).cacheControl(CacheControl.noStore())
                .body(Map.of("error", ex.getReason()));
    }

    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    ResponseEntity<Map<String, String>> invalidRequest() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Solicitud de vista previa inválida"));
    }
}
