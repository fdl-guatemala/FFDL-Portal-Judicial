package com.ffdl.webjudicial.concurrencia;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class MigracionVersionesModulosTests {
    @Autowired DataSource dataSource;

    private String snapshot(Connection c) throws SQLException {
        StringBuilder consulta = new StringBuilder("select jsonb_build_object(");
        for (String tabla : new String[]{"usuarios", "actuaciones", "documentos", "casos", "demandados", "sucursales", "roles", "auditoria"}) {
            if (consulta.charAt(consulta.length() - 1) != '(') consulta.append(',');
            consulta.append("'").append(tabla).append("',(select jsonb_agg(to_jsonb(t)-'version' order by id) from ").append(tabla).append(" t)");
        }
        consulta.append(")::text");
        try (var st = c.createStatement(); var rs = st.executeQuery(consulta.toString())) { rs.next(); return rs.getString(1); }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void migracion002ConservaHistoricosORetrocedeCompletaSiFalla(boolean conflictoPrevio) throws Exception {
        String schema = "migration_002_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = dataSource.getConnection(); var st = c.createStatement()) {
            assertThat(c.getCatalog()).isEqualTo("webjudicial_test");
            st.execute("create schema " + schema);
            try {
                st.execute("set search_path to " + schema);
                String inicial = new ClassPathResource("test-db/DB_judicial.sql").getContentAsString(StandardCharsets.UTF_8)
                        .replaceAll("(?m)(create table (?:actuaciones|documentos|usuarios) \\(\\r?\\n)\\s*version bigint not null default 0 check \\(version >= 0\\),\\r?\\n", "$1");
                ScriptUtils.executeSqlScript(c, new ByteArrayResource(inicial.getBytes(StandardCharsets.UTF_8)));
                st.execute("insert into sucursales(codigo,nombre) values ('HIS','Historica')");
                st.execute("insert into usuarios(nombre,correo,contrasena_hash,rol_id,sucursal_id,activo,creado_en) select 'Historico','historico@example.test','hash-historico',id,1,true,'2020-01-01' from roles where nombre='Admin'");
                st.execute("insert into casos(sucursal_id,correlativo,fecha_traslado_juridico) values (1,37,'2020-01-02')");
                st.execute("insert into demandados(caso_id,nombre,capital) values (1,'Historico',123.45)");
                st.execute("insert into actuaciones(caso_id,demandado_id,fecha,descripcion,usuario_id) values (1,1,'2020-01-03','Conservar autor y fecha',1)");
                st.execute("insert into actuaciones(caso_id,fecha,descripcion,usuario_id) values (1,'2020-01-04','General',1)");
                st.execute("insert into documentos(caso_id,demandado_id,nombre,ruta,tipo,categoria_id,tamano_bytes,subido_por,subido_en) "
                        + "values (1,1,'Documento','/historico','application/pdf',(select id from categorias_documento where nombre='Otro'),57,1,'2020-01-05')");
                st.execute("insert into auditoria(usuario_id,accion,tabla,registro_id,valor_nuevo,fecha) values (1,'CREAR','actuaciones',1,'{\"descripcion\":\"Historica\"}','2020-01-03')");
                String antes = snapshot(c);
                var migracion = new ClassPathResource("test-db/migrations/002_versiones_actuaciones_documentos_usuarios.sql");
                if (conflictoPrevio) {
                    st.execute("alter table documentos add column version bigint not null default 0");
                    assertThatThrownBy(() -> ScriptUtils.executeSqlScript(c, migracion)).isInstanceOf(org.springframework.jdbc.datasource.init.ScriptException.class);
                    st.execute("rollback");
                    try (var rs = st.executeQuery("select count(*) from information_schema.columns where table_schema='" + schema + "' and table_name in ('actuaciones','usuarios') and column_name='version'")) {
                        rs.next(); assertThat(rs.getInt(1)).isZero();
                    }
                } else {
                    ScriptUtils.executeSqlScript(c, migracion);
                    for (String tabla : new String[]{"usuarios", "actuaciones", "documentos"}) {
                        try (var rs = st.executeQuery("select count(*),bool_and(version=0 and version is not null) from " + tabla)) {
                            rs.next(); assertThat(rs.getInt(1)).isPositive(); assertThat(rs.getBoolean(2)).isTrue();
                        }
                    }
                    assertThatThrownBy(() -> st.execute("update usuarios set version=-1 where id=1")).isInstanceOf(SQLException.class);
                    assertThatThrownBy(() -> st.execute("update documentos set version=null where id=1")).isInstanceOf(SQLException.class);
                }
                assertThat(snapshot(c)).isEqualTo(antes);
            } finally {
                st.execute("rollback");
                st.execute("set search_path to public");
                st.execute("drop schema " + schema + " cascade");
            }
        }
    }
}
