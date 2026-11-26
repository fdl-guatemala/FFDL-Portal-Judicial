package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.reportes.dto.LimitesReportes;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.server.ResponseStatusException;

final class LibroExcel implements AutoCloseable {
    private final XSSFWorkbook libro = new XSSFWorkbook();
    private final XSSFCellStyle encabezado;
    private final XSSFCellStyle[][] estilos = new XSSFCellStyle[2][CatalogoReportes.Tipo.values().length];
    private final LimitesExportacion presupuesto;

    LibroExcel(LimitesExportacion presupuesto) {
        this.presupuesto = presupuesto;
        encabezado = libro.createCellStyle();
        fondo(encabezado, "00234B");
        var fuente = libro.createFont();
        fuente.setColor(color("FFDE6A"));
        fuente.setBold(true);
        encabezado.setFont(fuente);
        var formatos = libro.createDataFormat();
        for (var tipo : CatalogoReportes.Tipo.values()) {
            for (int paridad = 0; paridad < 2; paridad++) {
                var estilo = libro.createCellStyle();
                if (paridad == 1) fondo(estilo, "EEF3F8");
                switch (tipo) {
                    case FECHA -> estilo.setDataFormat(formatos.getFormat("yyyy-mm-dd"));
                    case FECHA_HORA -> estilo.setDataFormat(formatos.getFormat("yyyy-mm-dd hh:mm:ss"));
                    case DECIMAL -> estilo.setDataFormat(formatos.getFormat("\"Q\" #,##0.00;-\"Q\" #,##0.00"));
                    default -> { }
                }
                estilos[paridad][tipo.ordinal()] = estilo;
            }
        }
    }

    private static void fondo(XSSFCellStyle estilo, String rgb) {
        estilo.setFillForegroundColor(color(rgb));
        estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }

    private static XSSFColor color(String rgb) {
        return new XSSFColor(HexFormat.of().parseHex(rgb));
    }

    Hoja hoja(ConsultaReporte.HojaValidada consulta) {
        return new Hoja(libro.createSheet(consulta.entidad().etiqueta()), consulta.seleccion().columnas());
    }

    Archivo serializar(LimitesReportes limites) throws IOException {
        var archivo = new Archivo(limites.bytesSalida(), presupuesto);
        try {
            libro.write(archivo);
        } catch (RuntimeException | IOException error) {
            // El empaquetador OOXML puede envolver el rechazo producido al escribir el ZIP.
            if (archivo.rechazo != null) throw archivo.rechazo;
            throw error;
        }
        if (archivo.rechazo != null) throw archivo.rechazo;
        presupuesto.plazo();
        return archivo;
    }

    @Override public void close() throws IOException {
        libro.close();
    }

    final class Hoja {
        private final XSSFSheet hoja;
        private final List<? extends CatalogoReportes.CampoElegible> columnas;
        private final int[] anchos;
        private int numeroFila = 1;

        private Hoja(XSSFSheet hoja, List<? extends CatalogoReportes.CampoElegible> columnas) {
            this.hoja = hoja;
            this.columnas = columnas;
            anchos = new int[columnas.size()];
            XSSFRow fila = hoja.createRow(0);
            for (int i = 0; i < columnas.size(); i++) {
                String etiqueta = columnas.get(i).encabezadoExcel();
                var celda = fila.createCell(i);
                celda.setCellValue(etiqueta);
                celda.setCellStyle(encabezado);
                anchos[i] = etiqueta.length() + 3;
            }
            hoja.createFreezePane(0, 1);
        }

        void agregar(List<Object> valores) {
            presupuesto.plazo();
            XSSFRow fila = hoja.createRow(numeroFila++);
            int paridad = fila.getRowNum() % 2 == 0 ? 1 : 0;
            for (int i = 0; i < columnas.size(); i++) {
                var celda = fila.createCell(i);
                var tipo = columnas.get(i).tipo();
                celda.setCellStyle(estilos[paridad][tipo.ordinal()]);
                Object valor = valores.get(i);
                int ancho = switch (valor) {
                    case null -> 0;
                    case String texto -> {
                        presupuesto.texto(texto);
                        celda.setCellValue(texto);
                        yield texto.length();
                    }
                    case LocalDate fecha -> {
                        validarFecha(fecha);
                        celda.setCellValue(fecha);
                        yield 12;
                    }
                    case LocalDateTime fecha -> {
                        validarFecha(fecha.toLocalDate());
                        celda.setCellValue(fecha);
                        yield 21;
                    }
                    case Boolean indicador -> {
                        celda.setCellValue(indicador);
                        yield 9;
                    }
                    case Number cantidad -> {
                        celda.setCellValue(cantidad.doubleValue());
                        yield tipo == CatalogoReportes.Tipo.DECIMAL ? 20 : 13;
                    }
                    default -> throw new IllegalArgumentException("Tipo de celda de reporte desconocido");
                };
                anchos[i] = Math.max(anchos[i], Math.min(55, ancho + 3));
            }
        }

        void terminar() {
            hoja.setAutoFilter(new CellRangeAddress(0, numeroFila - 1, 0, columnas.size() - 1));
            for (int i = 0; i < columnas.size(); i++)
                hoja.setColumnWidth(i, Math.clamp(anchos[i], 10, 55) * 256);
        }

        private void validarFecha(LocalDate fecha) {
            if (fecha.getYear() < 1900 || fecha.getYear() > 9999)
                throw LimitesExportacion.exceso("El reporte contiene una fecha fuera del rango de Excel");
        }
    }

    static final class Archivo extends ByteArrayOutputStream {
        private final int maximo;
        private final LimitesExportacion presupuesto;
        private ResponseStatusException rechazo;

        Archivo(int maximo, LimitesExportacion presupuesto) {
            super(Math.min(maximo, 8192));
            this.maximo = maximo;
            this.presupuesto = presupuesto;
        }

        @Override public synchronized void write(int valor) {
            validar(1);
            super.write(valor);
        }

        @Override public synchronized void write(byte[] datos, int inicio, int longitud) {
            validar(longitud);
            super.write(datos, inicio, longitud);
        }

        private void validar(int longitud) {
            if (rechazo != null) throw rechazo;
            try {
                presupuesto.plazo();
                if (longitud > maximo - count)
                    throw LimitesExportacion.exceso("El archivo supera el límite de salida");
            } catch (ResponseStatusException error) {
                rechazo = error;
                throw error;
            }
            if (longitud > buf.length - count)
                buf = Arrays.copyOf(buf, Math.min(maximo, Math.max(buf.length * 2, count + longitud)));
        }

        void entregar(OutputStream salida) throws IOException {
            writeTo(salida);
        }
    }
}
