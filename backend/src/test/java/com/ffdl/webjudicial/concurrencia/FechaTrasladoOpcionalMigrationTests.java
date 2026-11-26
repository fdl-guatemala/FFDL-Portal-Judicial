package com.ffdl.webjudicial.concurrencia;

import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.*;

class FechaTrasladoOpcionalMigrationTests {
    @Test void migraEsquemaAnteriorConservandoFechasIndicesYRelaciones() throws Exception {
        try(var pg=new PostgreSQLContainer("postgres:17-alpine").withDatabaseName("h21_migration_test")
                .withUsername("h21_test").withPassword(java.util.UUID.randomUUID().toString())) {
            pg.start();
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());var st=c.createStatement()) {
                assertThat(c.getCatalog()).isEqualTo("h21_migration_test");
                ScriptUtils.executeSqlScript(c,new ClassPathResource("test-db/DB_judicial.sql"));
                st.execute("ALTER TABLE public.casos ALTER COLUMN fecha_traslado_juridico SET NOT NULL");
                st.execute("INSERT INTO sucursales(codigo,nombre) VALUES ('TST','Sintetica')");
                st.execute("INSERT INTO casos(sucursal_id,correlativo,fecha_traslado_juridico) VALUES(1,7,'2025-12-13')");
                String data,indices,relations;
                try(var rs=st.executeQuery("SELECT to_jsonb(c)::text FROM casos c")){rs.next();data=rs.getString(1);}
                try(var rs=st.executeQuery("SELECT string_agg(indexdef,'|' ORDER BY indexname) FROM pg_indexes WHERE tablename='casos'")){rs.next();indices=rs.getString(1);}
                try(var rs=st.executeQuery("SELECT string_agg(pg_get_constraintdef(oid),'|' ORDER BY conname) FROM pg_constraint WHERE conrelid='casos'::regclass AND contype IN ('f','u')")){rs.next();relations=rs.getString(1);}
                assertThatThrownBy(()->st.execute("INSERT INTO casos(sucursal_id,correlativo) VALUES(1,8)")).isInstanceOf(java.sql.SQLException.class);
                var migration=new ClassPathResource("test-db/migrations/007_fecha_traslado_opcional.sql");
                ScriptUtils.executeSqlScript(c,migration);
                ScriptUtils.executeSqlScript(c,migration); // Relajacion repetible, sin duplicaciones.
                try(var rs=st.executeQuery("SELECT to_jsonb(c)::text FROM casos c")){rs.next();assertThat(rs.getString(1)).isEqualTo(data);}
                try(var rs=st.executeQuery("SELECT string_agg(indexdef,'|' ORDER BY indexname) FROM pg_indexes WHERE tablename='casos'")){rs.next();assertThat(rs.getString(1)).isEqualTo(indices);}
                try(var rs=st.executeQuery("SELECT string_agg(pg_get_constraintdef(oid),'|' ORDER BY conname) FROM pg_constraint WHERE conrelid='casos'::regclass AND contype IN ('f','u')")){rs.next();assertThat(rs.getString(1)).isEqualTo(relations);}
                st.execute("INSERT INTO casos(sucursal_id,correlativo) VALUES(1,8)");
                st.execute("UPDATE casos SET fecha_traslado_juridico=NULL WHERE correlativo=7");
                try(var rs=st.executeQuery("SELECT count(*) FROM casos WHERE fecha_traslado_juridico IS NULL")){rs.next();assertThat(rs.getInt(1)).isEqualTo(2);}
                try(var rs=st.executeQuery("SELECT is_nullable,column_default FROM information_schema.columns WHERE table_schema='public' AND table_name='casos' AND column_name='fecha_traslado_juridico'")){
                    rs.next();assertThat(rs.getString(1)).isEqualTo("YES");assertThat(rs.getString(2)).isNull();
                }
                assertThatThrownBy(()->st.execute("ALTER TABLE casos ALTER COLUMN fecha_traslado_juridico SET NOT NULL")).isInstanceOf(java.sql.SQLException.class);
            }
        }
    }
}
