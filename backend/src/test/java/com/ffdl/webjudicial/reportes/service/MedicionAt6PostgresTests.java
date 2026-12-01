package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.support.SesionFixtures;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import jakarta.persistence.EntityManagerFactory;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = "app.reportes.segundos-generacion=1")
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "at6.medicion", matches = "true")
class MedicionAt6PostgresTests {
    private static final String VISTA = """
            {"modo":"consolidada","entidad":"documentos",
             "columnas":["documento.nombre","expediente.numeroExpediente","demandado.nombre"],
             "orden":[{"campo":"demandado.nombre","direccion":"asc"}],"tamano":25,"pagina":600}
            """;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired EntityManagerFactory emf;
    @Autowired SesionService sesiones;
    @Autowired UsuarioRepository usuarios;
    @Autowired PlatformTransactionManager manager;

    @Test
    void mideListadosA11() throws Exception {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        int usuario = PlanReportePostgresTests.sembrar(jdbc, "AT61-");
        jdbc.update("""
                insert into actuaciones(caso_id, demandado_id, fecha, descripcion, usuario_id)
                select c.id, case when c.correlativo % 2 = 0 then d.id end,
                       date '2026-01-01' + (c.correlativo % 365), 'Gestión de prueba ' || c.correlativo, ?
                from casos c join demandados d on d.caso_id=c.id and d.nombre='Titular de prueba'
                where c.no_expediente like 'AT61-%'
                """, usuario);
        jdbc.execute("analyze actuaciones");
        var admin = sesion(usuario);
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        boolean activa = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            cinco("A11-casos", 200, () -> get("/api/casos").session(admin), stats);
            cinco("A11-actuaciones", 200, () -> get("/api/actuaciones").session(admin), stats);
            cinco("A11-demandados", 200, () -> get("/api/demandados").session(admin), stats);
            cinco("A11-grupos", 200, () -> get("/api/grupos").session(admin), stats);
            cinco("A11-casos-pagina", 200, () -> get("/api/casos/pagina").session(admin), stats);
            cinco("A11-actuaciones-pagina", 200, () -> get("/api/actuaciones/pagina").session(admin), stats);
            cinco("A11-casos-50", 200, () -> get("/api/casos/pagina").session(admin).param("tamano", "50"), stats);
            cinco("A11-actuaciones-50", 200,
                    () -> get("/api/actuaciones/pagina").session(admin).param("tamano", "50"), stats);
            cinco("A11-actuaciones-ref-expedientes", 200,
                    () -> get("/api/actuaciones/referencias/expedientes").session(admin), stats);
            cinco("A11-actuaciones-ref-demandados", 200,
                    () -> get("/api/actuaciones/referencias/demandados").session(admin), stats);
            cinco("A11-casos-busqueda", 200, () -> get("/api/casos/pagina").session(admin)
                    .param("q", "AT61-8-2000").param("orden", "noExpediente"), stats);
            cinco("A11-actuaciones-busqueda", 200, () -> get("/api/actuaciones/pagina").session(admin)
                    .param("q", "gestion de prueba 2000"), stats);
            cinco("A11-sucursales", 200, () -> get("/api/sucursales").session(admin), stats);
            cinco("A11-estados", 200, () -> get("/api/estados").session(admin), stats);
            cinco("A11-tipos-juicio", 200, () -> get("/api/tiposJuicio").session(admin), stats);
            explicar("A11-actuaciones-primera", """
                    select a.id, c.correlativo, d.nombre from actuaciones a
                    join casos c on c.id=a.caso_id
                    left join demandados d on d.id=a.demandado_id and d.caso_id=c.id
                    where a.demandado_id is null or d.id is not null
                    order by a.fecha desc, a.id desc limit 10
                    """, Map.of());
            explicar("A11-expedientes-primera", """
                    select c.id from casos c join sucursales s on s.id=c.sucursal_id
                    order by c.correlativo asc, c.id asc limit 5
                    """, Map.of());
        } finally {
            stats.setStatisticsEnabled(activa);
        }
    }

    @Test
    void registraConsultasBytesPlanesYPlazo() throws Exception {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        var admin = sesion(PlanReportePostgresTests.sembrar(jdbc, "AT6-"));
        int sucursal = jdbc.queryForObject("select id from sucursales where codigo='AT6-1'", Integer.class);
        int actorSucursal = jdbc.queryForObject("""
                insert into usuarios(nombre,correo,contrasena_hash,rol_id,sucursal_id)
                select 'AT6 Operador','at6-sucursal@example.test','sintetico',id,? from roles where nombre='Asistente'
                returning id
                """, Integer.class, sucursal);
        var operador = sesion(actorSucursal);
        int sedeLibre = jdbc.queryForObject("insert into sucursales(codigo,nombre) values ('AT6-L','AT6') returning id",
                Integer.class);
        jdbc.update("insert into categorias_documento(nombre) select 'AT6 categoría ' || n from generate_series(1,25) n");
        jdbc.update("""
                update documentos d set categoria_id = cat.id from casos c, categorias_documento cat
                where d.caso_id=c.id and c.sucursal_id=? and cat.nombre='AT6 categoría ' || (1+d.id % 25)
                """, sucursal);
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        boolean activa = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            cinco("casos-sucursal", 200, () -> get("/api/casos").session(operador), stats);
            cinco("casos-global", 200, () -> get("/api/casos").session(admin), stats);
            cinco("documentos-sucursal", 200, () -> get("/api/documentos").session(operador), stats);
            cinco("correlativo-libre", 200, () -> get("/api/sucursales/{id}/correlativo/siguiente", sedeLibre).session(admin), stats);
            cinco("correlativo-ocupados-1650", 200, () -> get("/api/sucursales/{id}/correlativo/siguiente", sucursal).session(admin), stats);
            assertThat(JSON.readTree(mvc.perform(get("/api/sucursales/{id}/correlativo/siguiente", sucursal)
                    .session(admin)).andReturn().getResponse().getContentAsString()).get("siguiente").asInt()).isEqualTo(2001);
            for (int cantidad : new int[]{1, 10, 50}) {
                cinco("registro-" + cantidad, 201, () -> alta(admin, sedeLibre, cantidad), stats);
            }
            cinco("vista-pagina-600", 200, () -> vista(admin), stats);
            var consulta = (ConsultaReporte.Consolidada) ConsultaReporte.validarVista(JSON.readTree(VISTA));
            var plan = PlanReporte.consolidado(consulta, new AccesoExpedientes.Alcance(1, null, true, true), false);
            explicar("vista-conteo", plan.conteo(), plan);
            explicar("vista-pagina-600", plan.paginada(600, 25), plan);
            String correlativoSql = CasoRepository.class
                    .getMethod("primerCorrelativoLibre", Integer.class, int.class)
                    .getAnnotation(Query.class).value();
            explicar("correlativo-ocupados-1650", correlativoSql, Map.of("sucursal", sucursal, "inicio", 351));
            explicar("casos-pagina-de-referencia", """
                    select id, correlativo from casos where sucursal_id=:sucursal
                    and correlativo>=:inicio order by correlativo limit 25
                    """, Map.of("sucursal", sucursal, "inicio", 351));
            medirBloqueo(admin);
            mvc.perform(vista(admin)).andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(200));
        } finally {
            stats.setStatisticsEnabled(activa);
        }
    }

    private MockHttpSession sesion(int id) {
        return new TransactionTemplate(manager)
                .execute(estado -> SesionFixtures.crear(sesiones, usuarios.findById(id).orElseThrow()));
    }

    private RequestBuilder alta(MockHttpSession admin, int sucursal, int cantidad) {
        var registro = JSON.createObjectNode();
        registro.putObject("caso").put("sucursalId", sucursal);
        if (cantidad > 1) registro.putObject("grupo").put("codigo", "AT6-" + UUID.randomUUID().toString().substring(0, 16));
        var personas = registro.putArray("demandados");
        for (int i = 0; i < cantidad; i++) personas.addObject().put("nombre", "Persona " + i).put("capital", 100);
        return post("/api/casos/registro-completo").session(admin).with(csrf().asHeader())
                .contentType("application/json").content(registro.toString());
    }

    private static RequestBuilder vista(MockHttpSession sesion) {
        return post("/api/reportes/previsualizar").session(sesion).with(csrf().asHeader())
                .contentType("application/json").content(VISTA);
    }

    private void cinco(String nombre, int status, Supplier<RequestBuilder> solicitud, Statistics stats)
            throws Exception {
        mvc.perform(solicitud.get()).andExpect(result -> assertThat(result.getResponse().getStatus())
                .withFailMessage("%s: HTTP %d %s", nombre, result.getResponse().getStatus(),
                        result.getResponse().getErrorMessage()).isEqualTo(status));
        var tiempos = new long[5];
        long consultas = 0;
        int bytes = 0;
        for (int i = 0; i < tiempos.length; i++) {
            long antes = stats.getPrepareStatementCount();
            long inicio = System.nanoTime();
            MvcResult r = mvc.perform(solicitud.get()).andReturn();
            tiempos[i] = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);
            assertThat(r.getResponse().getStatus()).isEqualTo(status);
            consultas += stats.getPrepareStatementCount() - antes;
            bytes = r.getResponse().getContentAsByteArray().length;
        }
        Arrays.sort(tiempos);
        System.out.printf("AT6 %s mediana_ms=%d jpa_sql_media=%.1f bytes=%d%n",
                nombre, tiempos[2], consultas / 5.0, bytes);
    }

    private void explicar(String nombre, String sql, PlanReporte plan) {
        explicar(nombre, sql, plan.parametros());
    }

    private void explicar(String nombre, String sql, Map<String, ?> parametros) {
        explicar(nombre, sql, new MapSqlParameterSource(parametros));
    }

    private void explicar(String nombre, String sql, SqlParameterSource parametros) {
        var consulta = new NamedParameterJdbcTemplate(jdbc);
        var lineas = consulta.queryForList("explain (analyze, buffers) " + sql, parametros, String.class);
        System.out.println("AT6 EXPLAIN " + nombre + "\n" + String.join("\n", lineas));
    }

    private void medirBloqueo(MockHttpSession admin) throws Exception {
        try (var bloqueo = dataSource.getConnection(); var sentencia = bloqueo.createStatement();
                var hilo = Executors.newSingleThreadExecutor()) {
            bloqueo.setAutoCommit(false);
            sentencia.execute("lock table documentos in access exclusive mode");
            var resultado = hilo.submit(() -> {
                long inicio = System.nanoTime();
                int estado = mvc.perform(vista(admin)).andReturn().getResponse().getStatus();
                return new long[]{estado, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio)};
            });
            try {
                boolean espera = false;
                long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (System.nanoTime() < fin && !espera) {
                    espera = jdbc.queryForObject("""
                            select exists(select from pg_stat_activity where datname=current_database()
                                   and wait_event_type='Lock' and query ilike '%documentos%')
                            """, Boolean.class);
                    if (!espera) Thread.sleep(20);
                }
                assertThat(espera).isTrue();
                var dato = resultado.get(5, TimeUnit.SECONDS);
                assertThat(dato[0]).isEqualTo(422);
                System.out.printf("AT6 vista-con-bloqueo http=%d ms=%d%n", dato[0], dato[1]);
            } finally {
                bloqueo.rollback();
            }
        }
    }
}
