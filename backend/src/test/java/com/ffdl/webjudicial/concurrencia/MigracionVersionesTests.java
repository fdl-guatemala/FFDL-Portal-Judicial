package com.ffdl.webjudicial.concurrencia;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class MigracionVersionesTests {
    @Autowired DataSource dataSource;

    private String snapshot(Connection connection) throws Exception {
        try (var statement = connection.createStatement(); var result = statement.executeQuery(
                "select jsonb_build_object('casos',(select jsonb_agg(to_jsonb(t)-'version') from casos t), "
                + "'demandados',(select jsonb_agg(to_jsonb(t)-'version') from demandados t), "
                + "'grupos',(select jsonb_agg(to_jsonb(t)-'version') from grupos t))::text")) {
            result.next(); return result.getString(1);
        }
    }

    @Test
    void migracionRealConservaRegistrosDeEsquemaAnteriorYAgregaVersionCero() throws Exception {
        String schema = "migration_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            assertThat(connection.getCatalog()).isEqualTo("webjudicial_test");
            statement.execute("create schema " + schema);
            try {
                statement.execute("set search_path to " + schema);
                String inicial = new ClassPathResource("test-db/DB_judicial.sql").getContentAsString(StandardCharsets.UTF_8)
                        .replaceAll("(?m)^\\s*version bigint not null default 0 check \\(version >= 0\\),\\r?\\n", "");
                ScriptUtils.executeSqlScript(connection, new ByteArrayResource(inicial.getBytes(StandardCharsets.UTF_8)));
                statement.execute("insert into sucursales(codigo,nombre) values ('LEG','Legacy')");
                statement.execute("insert into grupos(codigo,nombre) values ('LEG','Conservar')");
                statement.execute("insert into casos(sucursal_id,correlativo,grupo_id,fecha_traslado_juridico) values (1,37,1,'2026-01-01')");
                statement.execute("insert into demandados(caso_id,nombre,capital) values (1,'Conservar',123.45)");
                String anterior = snapshot(connection);
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("test-db/migrations/001_versiones.sql"));
                assertThat(snapshot(connection)).isEqualTo(anterior);
                for (String tabla : new String[]{"casos", "demandados", "grupos"}) {
                    try (var result = statement.executeQuery("select version from " + tabla)) {
                        assertThat(result.next()).isTrue();
                        assertThat(result.getLong(1)).isZero();
                        assertThat(result.wasNull()).isFalse();
                    }
                }
            } finally {
                statement.execute("rollback");
                statement.execute("set search_path to public");
                statement.execute("drop schema " + schema + " cascade");
            }
        }
    }
}
