package com.ffdl.webjudicial.legacy.controller;

import com.ffdl.webjudicial.legacy.dto.LegacyCartera;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionApiLaboratorio;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionHttpConfig.DestinoVerificado;
import com.ffdl.webjudicial.legacy.dto.LegacyPreparacionHttp;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping(LegacyPreparacionController.RUTA)
@LegacyPreparacionApiLaboratorio
public class LegacyPreparacionController {
    public static final String RUTA = "/api/legacy/preparaciones";
    private static final int MAX_SOLICITUD = 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final LegacyPreparacionService servicio;
    private final DestinoVerificado destino;

    public LegacyPreparacionController(LegacyPreparacionService servicio, DestinoVerificado destino) {
        this.servicio = servicio;
        this.destino = destino;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LegacyPreparacionService.Guardado> guardar(HttpServletRequest request) {
        var sesion = request.getSession(false);
        if (sesion == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        destino.exigirBloqueoSeguro();
        var resultado = servicio.guardarDesdeSesion(vistaId(request), sesion.getId());
        var respuesta = resultado.nuevo() ? ResponseEntity.created(URI.create(RUTA + "/" + resultado.loteId()))
                : ResponseEntity.ok();
        return respuesta.cacheControl(CacheControl.noStore()).body(resultado);
    }

    @GetMapping
    public ResponseEntity<LegacyPreparacionHttp.Pagina> listar(@RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "50") int size) {
        destino.exigirBloqueoSeguro();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.listar(page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<LegacyPreparacionHttp.Lote> consultar(@PathVariable UUID id) {
        destino.exigirBloqueoSeguro();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.consultar(id));
    }

    @GetMapping("/cartera/publicaciones/{sucursal}")
    public ResponseEntity<com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository.Publicacion> publicacion(
            @PathVariable int sucursal) {
        destino.exigirBloqueoSeguro();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.publicacion(sucursal));
    }

    @PostMapping(value = "/cartera/publicaciones", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<com.ffdl.webjudicial.legacy.repository.LegacyEventoRepository.Publicado> publicar(
            HttpServletRequest request) {
        destino.exigirBloqueoSeguro();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.publicar(comandoPublicacion(request)));
    }

    @PostMapping(value = "/cartera/buscar", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LegacyCartera.Sugerencia> buscarCartera(HttpServletRequest request) {
        destino.exigirBloqueoSeguro();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.buscarCartera(
                comando(request, LegacyCartera.Buscar.class)));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, Object>> errorControlado(ResponseStatusException error) {
        var motivo = error.getReason();
        return error(error.getStatusCode().value(), motivo == null ? "Preparación financiera no disponible" : motivo);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, Object>> parametroInvalido() {
        return error(400, "Solicitud de preparación inválida");
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Map<String, Object>> sesionInvalida() {
        return error(401, "No autorizado");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<Map<String, Object>> noDisponible() {
        return error(503, "Preparación financiera temporalmente no disponible");
    }

    private static LegacyPreparacionService.Publicar comandoPublicacion(HttpServletRequest request) {
        return comando(request, LegacyPreparacionService.Publicar.class);
    }

    private static <T> T comando(HttpServletRequest request, Class<T> tipo) {
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_SOLICITUD + 1);
            if (bytes.length > MAX_SOLICITUD)
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Solicitud demasiado grande");
            return JSON.readValue(bytes, tipo);
        } catch (IOException | JacksonException | IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Solicitud financiera inválida");
        }
    }

    private static UUID vistaId(HttpServletRequest request) {
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_SOLICITUD + 1);
            if (bytes.length > MAX_SOLICITUD)
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Solicitud de preparación demasiado grande");
            var objeto = JSON.readTree(bytes);
            if (objeto != null && objeto.isObject() && objeto.size() == 1 && objeto.path("vistaId").isString()) {
                String texto = objeto.path("vistaId").asString();
                UUID id = UUID.fromString(texto);
                if (id.toString().equalsIgnoreCase(texto)) return id;
            }
        } catch (IOException | JacksonException | IllegalArgumentException error) {
            // El cuerpo enviado por el cliente no se incluye en diagnósticos.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Solicitud de preparación inválida");
    }

    private static ResponseEntity<Map<String, Object>> error(int status, String mensaje) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(Map.of("status", status, "error", mensaje));
    }
}
