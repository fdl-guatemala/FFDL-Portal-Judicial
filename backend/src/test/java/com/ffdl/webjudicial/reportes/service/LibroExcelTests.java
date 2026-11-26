package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.reportes.dto.LimitesReportes;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.poi.util.TempFile;
import org.apache.poi.util.TempFileCreationStrategy;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LibroExcelTests {
    private static final LimitesReportes LIMITES = new LimitesReportes(
            25_000, 50_000, 500_000, 20 * 1024 * 1024, 1, 1, 30, 16 * 1024 * 1024);

    @Test
    void generaSinTemporalesYAplicaEstilos() throws Exception {
        var presupuesto = new LimitesExportacion(LIMITES);
        TempFile.setThreadLocalTempFileCreationStrategy(new TempFileCreationStrategy() {
            @Override public File createTempFile(String prefijo, String sufijo) {
                throw new AssertionError("POI solicitó un archivo temporal");
            }

            @Override public File createTempDirectory(String prefijo) {
                throw new AssertionError("POI solicitó un directorio temporal");
            }
        });
        try (var libro = new LibroExcel(presupuesto)) {
            var hoja = libro.hoja(consulta("demandados", "\"nombre\""));
            hoja.agregar(List.of("+COMANDO"));
            hoja.agregar(List.of("@COMANDO"));
            hoja.terminar();
            var consolidada = libro.hoja(ConsultaReporte.validarVista(JsonMapper.builder().build().readTree("""
                    {"modo":"consolidada","entidad":"grupos","columnas":["expediente.correlativo"]}
                    """)));
            consolidada.agregar(java.util.Collections.singletonList(null));
            consolidada.terminar();
            try (var resultado = new XSSFWorkbook(new ByteArrayInputStream(libro.serializar(LIMITES).toByteArray()))) {
                var datos = resultado.getSheetAt(0);
                var estilo = datos.getRow(0).getCell(0).getCellStyle();
                assertThat(estilo.getFillForegroundColorColor().getRGB()).containsExactly((byte) 0, (byte) 35, (byte) 75);
                assertThat(estilo.getFont().getXSSFColor().getRGB()).containsExactly((byte) 255, (byte) 222, (byte) 106);
                assertThat(datos.getRow(1).getCell(0).getStringCellValue()).isEqualTo("+COMANDO");
                assertThat(datos.getRow(2).getCell(0).getStringCellValue()).isEqualTo("@COMANDO");
                assertThat(datos.getRow(2).getCell(0).getCellStyle().getIndex())
                        .isNotEqualTo(datos.getRow(1).getCell(0).getCellStyle().getIndex());
                assertThat(resultado.getSheetAt(1).getRow(0).getCell(0).getStringCellValue())
                        .isEqualTo("Expediente · Correlativo");
                assertThat(resultado.getSheetAt(1).getRow(1).getCell(0).getCellType())
                        .isEqualTo(org.apache.poi.ss.usermodel.CellType.BLANK);
            }
        } finally {
            TempFile.setThreadLocalTempFileCreationStrategy(null);
        }
    }

    @Test
    void rechazaExcesosDeFilasCeldasTextoYSalida() {
        rechaza(() -> new LimitesExportacion(LIMITES).contarHoja(25_001, 1), "filas por hoja");
        var filas = new LimitesExportacion(LIMITES);
        filas.contarHoja(25_000, 1);
        filas.contarHoja(25_000, 1);
        rechaza(() -> filas.contarHoja(1, 1), "filas por libro");
        rechaza(() -> new LimitesExportacion(LIMITES).contarHoja(25_000, 20), "celdas");
        rechaza(() -> new LimitesExportacion(LIMITES).texto("x".repeat(32_768)), "demasiado largo");
        var texto = new LimitesExportacion(LIMITES);
        String grande = "x".repeat(32_767);
        for (int i = 0; i < 256; i++) texto.texto(grande);
        rechaza(() -> texto.texto(grande), "presupuesto de texto");
        var salida = new LibroExcel.Archivo(8, new LimitesExportacion(LIMITES));
        salida.writeBytes(new byte[8]);
        rechaza(() -> salida.write(1), "límite de salida");
        assertThat(salida.size()).isEqualTo(8);
    }

    @Test
    void rechazaArchivoComprimidoAntesDeEntregarBytes() throws Exception {
        var limite = new LimitesReportes(10, 10, 100, 128, 1, 1, 30, 8192);
        try (var libro = new LibroExcel(new LimitesExportacion(limite))) {
            libro.hoja(consulta("grupos", "\"codigo\"")).terminar();
            assertThatThrownBy(() -> libro.serializar(limite))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode().value()).isEqualTo(422));
        }
    }

    @Test
    void rechazaGeneracionInterrumpidaYFueraDePlazo() throws InterruptedException {
        var presupuesto = new LimitesExportacion(LIMITES);
        Thread.currentThread().interrupt();
        try {
            rechaza(presupuesto::plazo, "plazo");
        } finally {
            Thread.interrupted();
        }
        var corto = new LimitesExportacion(new LimitesReportes(1, 1, 1, 1, 1, 1, 1, 1));
        Thread.sleep(1050);
        rechaza(corto::plazo, "plazo");
    }

    @Test
    void compruebaMemoriaAntesDeReservarUnLibroAlMaximo() {
        var presupuesto = new LimitesExportacion(LIMITES);
        presupuesto.contarHoja(25_000, 11);
        presupuesto.contarHoja(24_997, 9);
        rechaza(() -> presupuesto.validarMemoria(512L * 1024 * 1024), "presupuesto de memoria");
        presupuesto.validarMemoria(1100L * 1024 * 1024);
    }

    @Test
    @EnabledIfSystemProperty(named = "reportes.perf", matches = "true")
    void mide500MilCeldasSinteticas() throws Exception {
        var memoria = ManagementFactory.getMemoryMXBean();
        System.gc();
        long base = memoria.getHeapMemoryUsage().getUsed();
        var pico = new AtomicLong(base);
        long inicio = System.nanoTime();
        var presupuesto = new LimitesExportacion(LIMITES);
        var demandados = consulta("demandados", """
                "sucursal","correlativo","nombre","montoDemanda","capital","gastosAdministrativos","mora",
                "saldoSistema","gastosCobranza","costasProcesales","edictos"
                """);
        var expedientes = consulta("expedientes", """
                "sucursal","correlativo","numeroExpediente","numeroProceso","numeroAsistenciaFinanciera",
                "codigoGrupo","estado","juzgado","oficial"
                """);
        presupuesto.contarHoja(25_000, 11);
        presupuesto.contarHoja(24_997, 9);
        presupuesto.validarMemoria();
        try (var monitor = Executors.newSingleThreadScheduledExecutor(); var libro = new LibroExcel(presupuesto)) {
            monitor.scheduleAtFixedRate(() -> pico.accumulateAndGet(memoria.getHeapMemoryUsage().getUsed(), Math::max),
                    0, 10, TimeUnit.MILLISECONDS);
            var hoja = libro.hoja(demandados);
            var cifra = new java.math.BigDecimal("1234.56");
            for (int i = 0; i < 25_000; i++)
                hoja.agregar(List.of("GT01", i, texto("Demandado " + i, 75),
                        cifra, cifra, cifra, cifra, cifra, cifra, cifra, cifra));
            hoja.terminar();
            var segunda = libro.hoja(expedientes);
            for (int i = 0; i < 24_997; i++) {
                segunda.agregar(List.of("GT01", i, texto("Expediente " + i, 42), texto("Proceso " + i, 42),
                        texto("Asistencia " + i, 42), texto("Grupo " + i, 25), "Estado",
                        texto("Juzgado " + i, 55), texto("Oficial " + i, 25)));
            }
            segunda.terminar();
            var archivo = libro.serializar(LIMITES);
            pico.accumulateAndGet(memoria.getHeapMemoryUsage().getUsed(), Math::max);
            monitor.shutdownNow();
            System.out.printf("R3 PERF filas=49997 celdas=499993 ms=%d heapBaseMiB=%.1f heapPicoMiB=%.1f bytes=%d heapMaxMiB=%.0f%n",
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio), base / 1048576.0, pico.get() / 1048576.0,
                    archivo.size(), memoria.getHeapMemoryUsage().getMax() / 1048576.0);
            assertThat(archivo.size()).isPositive();
        }
    }

    private static ConsultaReporte.HojaValidada consulta(String entidad, String columnas) {
        return ConsultaReporte.validarVista(JsonMapper.builder().build().readTree(
                "{\"entidad\":\"" + entidad + "\",\"columnas\":[" + columnas + "]}"));
    }

    private static String texto(String prefijo, int ancho) {
        return prefijo + "x".repeat(ancho - prefijo.length());
    }

    private static void rechaza(Runnable operacion, String razon) {
        assertThatThrownBy(operacion::run).isInstanceOfSatisfying(ResponseStatusException.class, error -> {
            assertThat(error.getStatusCode().value()).isEqualTo(422);
            assertThat(error.getReason()).contains(razon);
        });
    }
}
