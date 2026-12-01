package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class PlanReportePostgresTests {
    @Autowired NamedParameterJdbcTemplate jdbc;

    @Test
    void reporteDistingueExpedienteYVinculoHistoricoSinDuplicarFilas() {
        var datos = jdbc.getJdbcTemplate();
        Integer actor = datos.queryForObject("""
                insert into usuarios(nombre, correo, contrasena_hash, rol_id)
                select 'Autor M2', 'reportes-m2@example.test', 'sin-autenticacion', id
                from roles where nombre = 'Admin' returning id
                """, Integer.class);
        Integer sucursal = datos.queryForObject("""
                insert into sucursales(codigo, nombre) values ('REP-M2', 'Sucursal de prueba') returning id
                """, Integer.class);
        Integer caso = datos.queryForObject("""
                insert into casos(sucursal_id, correlativo) values (?, 1) returning id
                """, Integer.class, sucursal);
        Integer vinculado = datos.queryForObject("""
                insert into demandados(caso_id, nombre) values (?, 'Persona histórica') returning id
                """, Integer.class, caso);
        datos.update("insert into demandados(caso_id, nombre) values (?, 'Otro demandado')", caso);
        datos.update("""
                insert into actuaciones(caso_id, demandado_id, fecha, descripcion, usuario_id)
                values (?, null, '2026-11-30', 'Del expediente', ?),
                       (?, ?, '2026-11-29', 'Con vínculo histórico', ?)
                """, caso, actor, caso, vinculado, actor);
        var alcance = new Alcance(actor, sucursal, false, false);
        var consulta = consolidada("""
                {"modo":"consolidada","entidad":"actuaciones",
                 "columnas":["alcance","demandado.nombre","autor"]}
                """);
        var plan = PlanReporte.consolidado(consulta, alcance, false);
        assertThat(jdbc.query(plan.paginada(0, 25), plan.parametros(),
                (rs, fila) -> rs.getString(1) + "|" + rs.getString(2) + "|" + rs.getString(3)))
                .containsExactlyInAnyOrder("EXPEDIENTE|null|Autor M2", "DEMANDADO|Persona histórica|Autor M2");

        var historicas = consolidada("""
                {"modo":"consolidada","entidad":"actuaciones",
                 "columnas":["alcance","demandado.nombre"],
                 "filtros":[{"campo":"alcance","operador":"eq","valor":"DEMANDADO"}]}
                """);
        var filtrado = PlanReporte.consolidado(historicas, alcance, false);
        assertThat(jdbc.query(filtrado.paginada(0, 25), filtrado.parametros(), (rs, fila) -> rs.getString(2)))
                .containsExactly("Persona histórica");
    }

    @Test
    void explicaConteoYPaginasConDatosSinteticos() {
        var datos = jdbc.getJdbcTemplate();
        assertThat(datos.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        Integer actor = sembrar(datos, "PL52-");
        Integer sucursal = datos.queryForObject("select id from sucursales where codigo = 'PL52-1'", Integer.class);

        var documentos = consolidada("""
                {"modo":"consolidada","entidad":"documentos",
                 "columnas":["documento.nombre","expediente.numeroExpediente","demandado.nombre"],
                 "filtros":[{"campo":"grupo.codigo","operador":"contiene","valor":"PL52-"}],
                 "orden":[{"campo":"demandado.nombre","direccion":"asc"}],"tamano":25,"pagina":10}
                """);
        medir("documentos-sucursal", documentos, new Alcance(actor, sucursal, false, false), 2_000);
        medir("documentos-global", documentos, new Alcance(actor, null, true, true), 16_000);

        var grupos = consolidada("""
                {"modo":"consolidada","entidad":"grupos","columnas":["grupo.codigo","expediente.correlativo"],
                 "filtros":[{"campo":"grupo.codigo","operador":"contiene","valor":"PL52-"}],
                 "orden":[{"campo":"expediente.correlativo","direccion":"desc"}],"tamano":25}
                """);
        medir("grupos-global", grupos, new Alcance(actor, null, true, true), 8_000);
    }

    static Integer sembrar(JdbcTemplate datos, String prefijo) {
        Integer actor = datos.queryForObject("""
                insert into usuarios(nombre, correo, contrasena_hash, rol_id)
                select 'Evaluación de Reportes', ?, 'sin-autenticacion', id
                from roles where nombre = 'Admin' returning id
                """, Integer.class, prefijo + "plan@example.test");
        datos.update("""
                insert into sucursales(codigo, nombre)
                select ? || n, 'Sucursal sintética ' || n from generate_series(1, 8) n
                """, prefijo);
        datos.update("""
                insert into grupos(codigo)
                select ? || n from generate_series(1, 8000) n
                """, prefijo);
        datos.update("""
                insert into casos(sucursal_id, correlativo, grupo_id, no_expediente)
                select s.id, n, g.id, s.codigo || '-' || n
                from generate_series(1, 8) sucursal
                join sucursales s on s.codigo = ? || sucursal
                cross join generate_series(1, 2000) n
                left join grupos g on n <= 1000
                    and g.codigo = ? || ((sucursal - 1) * 1000 + n)
                """, prefijo, prefijo);
        datos.update("""
                insert into demandados(caso_id, nombre)
                select c.id, nombre
                from casos c cross join (values ('Titular de prueba'), ('Segundo de prueba')) d(nombre)
                where c.no_expediente like ?
                """, prefijo + "%");
        datos.update("""
                insert into documentos(caso_id, demandado_id, nombre, ruta, tipo, categoria_id, tamano_bytes, subido_por)
                select d.caso_id, case when n = 1 then d.id end, 'Documento ' || n,
                    'prueba', 'application/pdf', 1, 100, ?
                from demandados d join casos c on c.id = d.caso_id cross join generate_series(1, 2) n
                where d.nombre = 'Titular de prueba' and c.no_expediente like ?
                """, actor, prefijo + "%");
        datos.execute("analyze sucursales, grupos, casos, demandados, documentos");
        return actor;
    }

    private static ConsultaReporte.Consolidada consolidada(String cuerpo) {
        return (ConsultaReporte.Consolidada) ConsultaReporte.validarVista(JsonMapper.builder().build().readTree(cuerpo));
    }

    private void medir(String escenario, ConsultaReporte.Consolidada consulta, Alcance alcance, long filas) {
        PlanReporte plan = PlanReporte.consolidado(consulta, alcance, false);
        assertThat(jdbc.queryForObject(plan.conteo(), plan.parametros(), Long.class)).isEqualTo(filas);
        explicar(escenario + "-conteo", plan.conteo(), plan);
        String pagina = plan.paginada(consulta.pagina(), consulta.tamano());
        assertThat(jdbc.queryForList(pagina, plan.parametros())).hasSize(consulta.tamano());
        explicar(escenario + "-pagina", pagina, plan);
    }

    private void explicar(String escenario, String sql, PlanReporte plan) {
        var lineas = jdbc.queryForList("explain (analyze, buffers) " + sql, plan.parametros(), String.class);
        assertThat(lineas).anyMatch(linea -> linea.startsWith("Execution Time:"));
        System.out.println("R5.2 " + escenario + "\n" + String.join("\n", lineas));
    }
}
