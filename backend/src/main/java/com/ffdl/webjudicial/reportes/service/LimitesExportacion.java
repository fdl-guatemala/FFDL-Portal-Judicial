package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.reportes.dto.LimitesReportes;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class LimitesExportacion {
    private static final long MIB = 1024L * 1024;
    private final LimitesReportes limites;
    private final long vencimiento;
    private long filas;
    private long celdas;
    private long bytesTexto;

    LimitesExportacion(LimitesReportes limites) {
        this.limites = limites;
        vencimiento = vencimiento(limites);
    }

    void contarHoja(long cantidad, int columnas) {
        filas += cantidad;
        celdas += (cantidad + 1) * columnas;
        if (cantidad > limites.filasPorHoja()) throw exceso("El reporte supera el límite de filas por hoja");
        if (filas > limites.filasPorLibro()) throw exceso("El reporte supera el límite de filas por libro");
        if (celdas > limites.celdas()) throw exceso("El reporte supera el límite de celdas");
    }

    void texto(String valor) {
        if (valor.length() > 32_767) throw exceso("El reporte contiene un texto demasiado largo para Excel");
        bytesTexto += 2L * valor.length();
        if (bytesTexto > limites.bytesTexto()) throw exceso("El reporte supera el presupuesto de texto");
    }

    void validarMemoria() {
        var runtime = Runtime.getRuntime();
        long heapMaximo = runtime.maxMemory();
        long heapUsado = runtime.totalMemory() - runtime.freeMemory();
        validarMemoria(Math.min(heapMaximo - heapUsado, heapMaximo * 85 / 100));
    }

    void validarMemoria(long disponible) {
        // Reserva conservadora para objetos de XSSF/XMLBeans, cadenas, ZIP y crecimiento del búfer.
        long estimada = 64 * MIB + 1600 * celdas + 4L * limites.bytesTexto();
        if (estimada > disponible) throw exceso("El reporte supera el presupuesto de memoria disponible");
    }

    void plazo() {
        verificarPlazo(vencimiento, "La generación de Excel excedió el plazo o fue interrumpida");
    }

    static long vencimiento(LimitesReportes limites) {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(limites.segundosGeneracion());
    }

    static void verificarPlazo(long vencimiento, String mensaje) {
        if (Thread.currentThread().isInterrupted() || System.nanoTime() - vencimiento >= 0)
            throw exceso(mensaje);
    }

    static ResponseStatusException exceso(String mensaje) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, mensaje);
    }
}
