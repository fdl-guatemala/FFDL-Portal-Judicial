package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.service.CasoService;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.CellType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
class ExportacionConsolidadaPostgresTests {
    @Autowired ExportacionReportes exportaciones;
    @Autowired CasoService casos;
    @Autowired DemandadoService demandados;
    @Autowired PlatformTransactionManager manager;
    @MockitoSpyBean NamedParameterJdbcTemplate jdbc;

    private final JsonMapper json = JsonMapper.builder().build();
    private Integer actorSintetico;
    private String prefijoSintetico;

    @AfterEach
    void limpiarDatosSinteticos() {
        SecurityContextHolder.clearContext();
        if (actorSintetico == null) return;
        new TransactionTemplate(manager).executeWithoutResult(estado -> {
            var datos = jdbc.getJdbcTemplate();
            String patron = prefijoSintetico + "%";
            datos.update("delete from auditoria_exportaciones_reportes where actor_id = ?", actorSintetico);
            datos.update("delete from auditoria where usuario_id = ? and accion in ('ENTREGAR_REPORTE', 'FALLAR_ENTREGA')",
                    actorSintetico);
            datos.update("delete from documentos where subido_por = ?", actorSintetico);
            datos.update("""
                    delete from demandados d using casos c, sucursales s
                    where d.caso_id = c.id and c.sucursal_id = s.id and s.codigo like ?
                    """, patron);
            datos.update("""
                    delete from casos c using sucursales s where c.sucursal_id = s.id and s.codigo like ?
                    """, patron);
            datos.update("delete from grupos where codigo like ?", patron);
            datos.update("delete from sucursales where codigo like ?", patron);
            datos.update("delete from usuarios where id = ?", actorSintetico);
        });
    }

    @Test
    void leeTodasLasHojasDesdeLaMismaInstantaneaInclusoSiOtraTransaccionConfirma() throws Exception {
        var datos = jdbc.getJdbcTemplate();
        assertThat(datos.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        var actor = datos.queryForObject("""
                insert into usuarios(nombre, correo, contrasena_hash, rol_id)
                select 'Actor R5.3', 'instantanea-r53@example.test', 'sin-autenticacion', id
                from roles where nombre = 'Admin' returning id
                """, Integer.class);
        autenticar(actor, "R53-INST");
        var grupo = datos.queryForObject("""
                insert into grupos(codigo, nombre) values ('R53-INSTANTANEA','Anterior') returning id
                """, Integer.class);
        var sucursal = datos.queryForObject("""
                insert into sucursales(codigo,nombre) values ('R53-INST','Instantánea') returning id
                """, Integer.class);
        datos.update("insert into casos(sucursal_id,correlativo,grupo_id) values (?,1,?)", sucursal, grupo);

        var confirmada = new AtomicBoolean();
        doAnswer(invocacion -> {
            Integer conteo = (Integer) invocacion.callRealMethod();
            if (confirmada.compareAndSet(false, true))
                CompletableFuture.runAsync(() -> {
                    assertThat(datos.update("update grupos set nombre = 'Posterior' where id = ?", grupo)).isEqualTo(1);
                }).get(10, TimeUnit.SECONDS);
            return conteo;
        }).when(jdbc).queryForObject(startsWith("select count(*) from (select 1"), any(SqlParameterSource.class),
                eq(Integer.class));

        var salida = new ByteArrayOutputStream();
        exportaciones.exportar(json.readTree("""
                {"hojas":[
                  {"modo":"consolidada","entidad":"expedientes","columnas":["grupo.nombre"],
                   "filtros":[{"campo":"grupo.codigo","operador":"eq","valor":"R53-INSTANTANEA"}]},
                  {"entidad":"grupos","columnas":["nombre"],
                   "filtros":[{"campo":"codigo","operador":"eq","valor":"R53-INSTANTANEA"}]}
                ]}
                """), bytes -> salida);
        assertThat(confirmada.get()).isTrue();
        assertThat(datos.queryForObject("select nombre from grupos where id = ?", String.class, grupo))
                .isEqualTo("Posterior");
        try (var libro = new XSSFWorkbook(new ByteArrayInputStream(salida.toByteArray()))) {
            assertThat(libro.getSheetAt(0).getRow(1).getCell(0).getStringCellValue()).isEqualTo("Anterior");
            assertThat(libro.getSheetAt(1).getRow(1).getCell(0).getStringCellValue()).isEqualTo("Anterior");
        }
    }

    @Test
    void fichaResumenYExcelCompartenElTotalSinSumarImportesParciales() throws Exception {
        var datos = jdbc.getJdbcTemplate();
        assertThat(datos.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        var actor = datos.queryForObject("""
                insert into usuarios(nombre, correo, contrasena_hash, rol_id)
                select 'Actor AT2', 'finanzas-at2@example.test', 'sin-login', id
                from roles where nombre = 'Admin' returning id
                """, Integer.class);
        autenticar(actor, "AT2-TOTAL");
        int sucursal = datos.queryForObject("""
                insert into sucursales(codigo,nombre) values ('AT2-TOTAL','Importes AT2') returning id
                """, Integer.class);
        datos.update("insert into casos(sucursal_id,correlativo) values (?,1),(?,2),(?,3)", sucursal, sucursal, sucursal);
        var ids = datos.queryForList("select id from casos where sucursal_id=? order by correlativo", Integer.class, sucursal);
        int historico = datos.queryForObject("""
                insert into demandados(caso_id,nombre,monto_demanda,capital,saldo_sistema,costas_procesales)
                values (?,'Histórico',1000,100,777,33) returning id
                """, Integer.class, ids.get(0));
        datos.update("""
                insert into demandados(caso_id,nombre,saldo_sistema,costas_procesales)
                values (?,'Segundo',40,10),(?,'Conocido',40,10),(?,'Desconocido',null,10)
                """, ids.get(0), ids.get(1), ids.get(1));

        var ficha = demandados.obtener(historico);
        assertThat(ficha.montoDemanda()).isEqualByComparingTo("1000");
        assertThat(ficha.totalCobrar()).isEqualByComparingTo("810");
        assertThat(casos.listar().stream().filter(c -> c.sucursalId().equals(sucursal)))
                .extracting(CasoDto::totalACobrar)
                .containsExactly(new BigDecimal("860.00"), null, new BigDecimal("0.00"));

        var salida = new ByteArrayOutputStream();
        exportaciones.exportar(json.readTree("""
                {"hojas":[
                  {"entidad":"expedientes","columnas":["correlativo","totalACobrar"],
                   "filtros":[{"campo":"sucursal","operador":"eq","valor":"AT2-TOTAL"}],
                   "orden":[{"campo":"correlativo","direccion":"asc"}]},
                  {"modo":"consolidada","entidad":"demandados",
                   "columnas":["demandado.nombre","demandado.totalCobrar","expediente.totalACobrar"],
                   "filtros":[{"campo":"sucursal","operador":"eq","valor":"AT2-TOTAL"}],
                   "orden":[{"campo":"correlativo","direccion":"asc"},{"campo":"demandado.nombre","direccion":"asc"}]}
                ]}
                """), bytes -> salida);
        try (var libro = new XSSFWorkbook(new ByteArrayInputStream(salida.toByteArray()))) {
            var expedientes = libro.getSheetAt(0);
            assertThat(expedientes.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(860);
            assertThat(expedientes.getRow(2).getCell(1).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(expedientes.getRow(3).getCell(1).getNumericCellValue()).isZero();
            var personas = libro.getSheetAt(1);
            assertThat(personas.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(810);
            assertThat(personas.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(860);
            assertThat(personas.getRow(3).getCell(1).getNumericCellValue()).isEqualTo(50);
            assertThat(personas.getRow(3).getCell(2).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(personas.getRow(4).getCell(1).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(personas.getRow(4).getCell(2).getCellType()).isEqualTo(CellType.BLANK);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "reportes.r53.perf", matches = "true")
    void mideExportacionesRealesIndependientesConsolidadasYMixtasCercanasAlLimite() throws Exception {
        assertThat(jdbc.getJdbcTemplate().queryForObject("select current_database()", String.class))
                .isEqualTo("webjudicial_test");
        var actor = new TransactionTemplate(manager).execute(
                estado -> PlanReportePostgresTests.sembrar(jdbc.getJdbcTemplate(), "PL53-"));
        autenticar(actor, "PL53-");
        String demandados = hoja("demandados",
                "\"sucursal\",\"correlativo\",\"nombre\",\"montoDemanda\",\"capital\",\"gastosAdministrativos\","
                        + "\"mora\",\"saldoSistema\",\"gastosCobranza\",\"costasProcesales\",\"edictos\"");
        String documentos = hoja("documentos",
                "\"sucursal\",\"correlativo\",\"nombre\",\"categoria\",\"tipo\",\"tamanoBytes\",\"subidoEn\"");
        String demandadosConsolidados = consolidada(demandados);
        String documentosConsolidados = consolidada(documentos);
        String documentosAmpliados = consolidada(hoja("documentos",
                "\"sucursal\",\"correlativo\",\"nombre\",\"categoria\",\"tipo\",\"tamanoBytes\",\"subidoEn\","
                        + "\"grupo.codigo\",\"demandado.nombre\""));
        var calentamiento = json.readTree(libro(demandadosConsolidados, documentosAmpliados).replace("1562", "3"));
        exportaciones.exportar(calentamiento, bytes -> OutputStream.nullOutputStream());

        medir("independiente", libro(demandados, documentos), 449_874, actor);
        medir("consolidada-equivalente", libro(demandadosConsolidados, documentosConsolidados), 449_874, actor);
        medir("mixta-cercana-al-limite", libro(demandados, documentosAmpliados), 499_860, actor);
    }

    private void autenticar(Integer actor, String prefijo) {
        actorSintetico = actor;
        prefijoSintetico = prefijo;
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(actor, null, List.of(new SimpleGrantedAuthority("ROLE_Admin"))));
    }

    private static String hoja(String entidad, String columnas) {
        return """
                {"entidad":"%s","columnas":[%s],
                 "filtros":[{"campo":"sucursal","operador":"contiene","valor":"PL53-"},
                            {"campo":"correlativo","operador":"lte","valor":1562}],
                 "orden":[{"campo":"correlativo","direccion":"asc"}]}
                """.formatted(entidad, columnas);
    }

    private static String consolidada(String hoja) {
        return hoja.replace("{\"entidad\"", "{\"modo\":\"consolidada\",\"entidad\"");
    }

    private static String libro(String primera, String segunda) {
        return "{\"hojas\":[" + primera + "," + segunda + "]}";
    }

    private void medir(String escenario, String solicitud, int celdas, int actor) throws Exception {
        var memoria = ManagementFactory.getMemoryMXBean();
        var cuerpo = json.readTree(solicitud);
        System.gc();
        long base = memoria.getHeapMemoryUsage().getUsed();
        var pico = new AtomicLong(base);
        var bytesSalida = new AtomicInteger();
        long inicio = System.nanoTime();
        try (var monitor = Executors.newSingleThreadScheduledExecutor()) {
            monitor.scheduleAtFixedRate(() -> pico.accumulateAndGet(memoria.getHeapMemoryUsage().getUsed(), Math::max),
                    0, 10, TimeUnit.MILLISECONDS);
            try {
                exportaciones.exportar(cuerpo, bytes -> {
                    bytesSalida.set(bytes);
                    return OutputStream.nullOutputStream();
                });
            } finally {
                monitor.shutdownNow();
            }
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);
        pico.accumulateAndGet(memoria.getHeapMemoryUsage().getUsed(), Math::max);
        var auditoria = jdbc.getJdbcTemplate().queryForMap("""
                select filas, bytes from auditoria_exportaciones_reportes
                where actor_id = ? and resultado = 'GENERADO' order by id desc limit 1
                """, actor);
        assertThat(auditoria).containsEntry("filas", 49_984).containsEntry("bytes", bytesSalida.get());
        assertThat(bytesSalida.get()).isPositive();
        System.out.printf(java.util.Locale.ROOT,
                "R5.3 %s filas=49984 celdas=%d tiempo_ms=%d heap_base_MiB=%.1f heap_pico_MiB=%.1f bytes=%d heap_max_MiB=%.0f%n",
                escenario, celdas, ms, base / 1048576.0, pico.get() / 1048576.0, bytesSalida.get(),
                memoria.getHeapMemoryUsage().getMax() / 1048576.0);
    }
}
