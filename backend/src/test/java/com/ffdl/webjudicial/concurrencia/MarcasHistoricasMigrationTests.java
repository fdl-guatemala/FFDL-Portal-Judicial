package com.ffdl.webjudicial.concurrencia;

import java.sql.*;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.*;

class MarcasHistoricasMigrationTests {
    PostgreSQLContainer pg(){return new PostgreSQLContainer("postgres:17-alpine").withDatabaseName("h2a9_isolated")
        .withUsername("h2a9_test").withPassword(UUID.randomUUID().toString()).withReuse(false);}
    String scalar(Statement s,String sql)throws Exception{try(var r=s.executeQuery(sql)){r.next();return r.getString(1);}}
    String rows(Statement s,String table)throws Exception{return scalar(s,"SELECT md5(coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]')) FROM public."+table+" t");}
    String constraints(Statement s)throws Exception{return scalar(s,"SELECT string_agg(conname||':'||pg_get_constraintdef(oid),'|' ORDER BY conname) FROM pg_constraint WHERE connamespace='public'::regnamespace");}
    String indexes(Statement s)throws Exception{return scalar(s,"SELECT string_agg(indexdef,'|' ORDER BY indexname) FROM pg_indexes WHERE schemaname='public'");}
    void migrate(Connection c){ScriptUtils.executeSqlScript(c,new ClassPathResource("test-db/migrations/008_marcas_historicas_nullable.sql"));}
    @Test void conservaValoresRelacionesIndicesYPermiteTresValores()throws Exception {
        try(var pg=pg()){pg.start();try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());var s=c.createStatement()){
            ScriptUtils.executeSqlScript(c,new ClassPathResource("test-db/DB_judicial.sql"));
            ScriptUtils.executeSqlScript(c,new ClassPathResource("test-db/migrations/003_solicitudes_presentacion.sql"));
            s.execute("INSERT INTO sucursales(codigo,nombre) VALUES ('TEST','Sucursal sintetica')");
            s.execute("INSERT INTO casos(sucursal_id,correlativo,cancelado,transaccion) VALUES (1,1,true,false),(1,2,false,true)");
            String original=rows(s,"casos"),fk=constraints(s),idx=indexes(s);
            assertThatThrownBy(()->s.execute("UPDATE casos SET cancelado=NULL WHERE correlativo=1")).isInstanceOf(SQLException.class);
            migrate(c);migrate(c);
            assertThat(rows(s,"casos")).isEqualTo(original);assertThat(constraints(s)).isEqualTo(fk);assertThat(indexes(s)).isEqualTo(idx);
            assertNullable(s);s.execute("INSERT INTO casos(sucursal_id,correlativo,cancelado,transaccion,estado_id) VALUES (1,3,NULL,NULL,NULL)");
            assertThat(scalar(s,"SELECT count(*) FROM casos WHERE cancelado IS NULL AND transaccion IS NULL AND estado_id IS NULL")).isEqualTo("1");
            assertThat(scalar(s,"SELECT count(*) FROM casos WHERE cancelado=false")).isEqualTo("1");
            assertThat(scalar(s,"SELECT count(*) FROM casos WHERE cancelado=true")).isEqualTo("1");
            assertThatThrownBy(()->s.execute("INSERT INTO casos(sucursal_id,correlativo) VALUES (1,3)")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->s.execute("UPDATE casos SET estado_id=999 WHERE correlativo=3")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->s.execute("ALTER TABLE casos ALTER COLUMN cancelado SET NOT NULL")).isInstanceOf(SQLException.class);
        }}
    }
    void assertNullable(Statement s)throws Exception {
        try(var r=s.executeQuery("SELECT column_name,is_nullable,column_default FROM information_schema.columns WHERE table_schema='public' AND table_name='casos' AND column_name IN ('cancelado','transaccion','estado_id')")){
            int count=0;while(r.next()){count++;assertThat(r.getString(2)).isEqualTo("YES");assertThat(r.getString(3)).isNull();}assertThat(count).isEqualTo(3);
        }
    }
    @Test @EnabledIfSystemProperty(named="h2a9.backup",matches=".+")
    void restauraRespaldoCompletoFueraDelProyectoYPruebaMigracionSinPerderDatos()throws Exception {
        Path backup=Path.of(System.getProperty("h2a9.backup")),manifest=Path.of(System.getProperty("h2a9.manifest"));
        assertThat(backup.toRealPath().startsWith(Path.of("").toRealPath().getParent())).isFalse();
        var expected=tools.jackson.databind.json.JsonMapper.builder().build().readTree(Files.readAllBytes(manifest));
        try(var pg=pg()){pg.start();pg.copyFileToContainer(MountableFile.forHostPath(backup),"/tmp/full.dump");
            var restore=pg.execInContainer("pg_restore","--exit-on-error","--no-owner","--no-privileges","-U",pg.getUsername(),"-d",pg.getDatabaseName(),"/tmp/full.dump");
            assertThat(restore.getExitCode()).as("restauracion aislada completa").isZero();
            try(var c=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());var s=c.createStatement()){
                String fk=constraints(s),idx=indexes(s);
                for(var t:expected){String table=t.path("tablename").asString();assertThat(table).matches("[a-z_]+");assertThat(rows(s,table)).as("huella restaurada: "+table).isEqualTo(t.path("digest").asString());}
                migrate(c);assertNullable(s);
                for(var t:expected)assertThat(rows(s,t.path("tablename").asString())).as("datos conservados tras DDL").isEqualTo(t.path("digest").asString());
                assertThat(constraints(s)).isEqualTo(fk);assertThat(indexes(s)).isEqualTo(idx);
            }
        }
    }
}
