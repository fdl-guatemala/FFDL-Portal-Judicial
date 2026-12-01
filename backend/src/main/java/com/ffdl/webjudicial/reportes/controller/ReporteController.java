package com.ffdl.webjudicial.reportes.controller;

import com.ffdl.webjudicial.reportes.dto.ReporteDto;
import com.ffdl.webjudicial.reportes.service.ExportacionReportes;
import com.ffdl.webjudicial.reportes.service.ReporteService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping(value = "/api/reportes", produces = MediaType.APPLICATION_JSON_VALUE)
public class ReporteController {
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private final ReporteService service;
    private final ExportacionReportes exportaciones;

    public ReporteController(ReporteService service, ExportacionReportes exportaciones) {
        this.service = service;
        this.exportaciones = exportaciones;
    }

    @GetMapping("/catalogo")
    public ReporteDto.Catalogo catalogo(HttpServletResponse respuesta) {
        respuesta.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return service.catalogo();
    }

    @PostMapping(value = "/previsualizar", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ReporteDto.Pagina previsualizar(@RequestBody JsonNode solicitud, HttpServletResponse respuesta) {
        respuesta.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return service.previsualizar(solicitud);
    }

    @PostMapping(value = "/exportar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = XLSX)
    public void exportar(@RequestBody JsonNode solicitud, HttpServletRequest request, HttpServletResponse respuesta)
            throws IOException {
        respuesta.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        exportaciones.exportar(solicitud, request, bytes -> {
            respuesta.setContentType(XLSX);
            respuesta.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"reportes-webjudicial.xlsx\"");
            respuesta.setContentLength(bytes);
            return respuesta.getOutputStream();
        });
    }
}
