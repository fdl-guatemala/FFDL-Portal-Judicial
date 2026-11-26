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

    public LegacyPreviewController(LegacyPreviewService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Summary> create(HttpServletRequest request,
                                           @RequestParam("file") MultipartFile file) {
        var session = request.getSession(false);
        if (session == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesión no disponible");
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.create(owner(request), file, session.getId()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Summary> summary(HttpServletRequest request,
                                            @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.summary(owner(request), id));
    }

    @GetMapping("/{id}/operations")
    public ResponseEntity<Page> operations(HttpServletRequest request,
                                            @PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size,
                                            @RequestParam(required = false) Validation validation,
                                            @RequestParam(required = false) Review review,
                                            @RequestParam(required = false) Block block) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.operations(owner(request), id, page, size, validation, review, block));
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
