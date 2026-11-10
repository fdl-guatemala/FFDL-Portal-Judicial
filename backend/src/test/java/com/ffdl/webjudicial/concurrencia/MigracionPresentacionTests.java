package com.ffdl.webjudicial.concurrencia;
import javax.sql.DataSource;
import java.sql.Connection;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest
class MigracionPresentacionTests {
    @Autowired DataSource dataSource;
    private String historico(Connection connection,String tabla) throws Exception {
        try(var st=connection.createStatement();var rs=st.executeQuery("select jsonb_agg(to_jsonb(t)-'juzgado_id'-'no_proceso'-'transaccion' order by id)::text from "+tabla+" t")) {
            rs.next(); return rs.getString(1);
        }
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void conservaHistoricosORevierteCompletaAnteConflicto(boolean conflicto) throws Exception {
        String schema="presentacion_"+UUID.randomUUID().toString().replace("-","");
        try(var connection=dataSource.getConnection();var st=connection.createStatement()) {
            assertThat(connection.getCatalog()).isEqualTo("webjudicial_test");
            st.execute("create schema "+schema);
            try {
                st.execute("set search_path to "+schema);
                ScriptUtils.executeSqlScript(connection,new ClassPathResource("test-db/DB_judicial.sql"));
                st.execute("insert into sucursales(codigo,nombre) values ('HIS','Historica')");
                st.execute("insert into casos(sucursal_id,correlativo,fecha_traslado_juridico,juzgado,cancelado) values (1,350,'2020-01-01','Juzgado A',true),(1,990001,'2020-01-02','juzgado a',false),(1,349,'2020-01-03',' Juzgado A ',false),(1,348,'2020-01-04','   ',false)");
                st.execute("insert into demandados(caso_id,nombre,monto_demanda,capital,costas_procesales,origen_datos) values (1,'Historico',777,123.45,33,'FOXPRO')");
                String casosAntes=historico(connection,"casos"),personasAntes=historico(connection,"demandados");
                if(conflicto) st.execute("alter table casos add column no_proceso varchar(50)");
                var migration=new ClassPathResource("test-db/migrations/003_solicitudes_presentacion.sql");
                if(conflicto) {
                    assertThatThrownBy(()->ScriptUtils.executeSqlScript(connection,migration)).isInstanceOf(org.springframework.jdbc.datasource.init.ScriptException.class);
                    st.execute("rollback");
                    try(var rs=st.executeQuery("select count(*) from information_schema.tables where table_schema='"+schema+"' and table_name='juzgados'")) { rs.next();assertThat(rs.getInt(1)).isZero(); }
                } else {
                    ScriptUtils.executeSqlScript(connection,migration);
                    try(var rs=st.executeQuery("select count(*) from juzgados")) { rs.next();assertThat(rs.getInt(1)).isEqualTo(3); }
                    try(var rs=st.executeQuery("select count(*) from casos c join juzgados j on j.id=c.juzgado_id where j.nombre=c.juzgado")) { rs.next();assertThat(rs.getInt(1)).isEqualTo(3); }
                    try(var rs=st.executeQuery("select count(*) from correlativos_sucursal")) { rs.next();assertThat(rs.getInt(1)).isZero(); }
                    try(var rs=st.executeQuery("select bool_and(no_proceso is null and transaccion=false and demanda_presentada=false) from casos")) { rs.next();assertThat(rs.getBoolean(1)).isTrue(); }
                }
                assertThat(historico(connection,"casos")).isEqualTo(casosAntes);
                assertThat(historico(connection,"demandados")).isEqualTo(personasAntes);
                if(!conflicto) {
                    st.execute("insert into casos(sucursal_id,correlativo,fecha_traslado_juridico) values (1,351,'2026-11-09')");
                    st.execute("insert into demandados(caso_id,nombre) values (5,'Nuevo')");
                    try(var rs=st.executeQuery("select demanda_presentada,fecha_presentacion_demanda from casos where id=5")) { rs.next();assertThat(rs.getBoolean(1)).isTrue();assertThat(rs.getDate(2)).isNull(); }
                    try(var rs=st.executeQuery("select costas_procesales from demandados where id=2")) { rs.next();assertThat(rs.getBigDecimal(1)).isEqualByComparingTo("500"); }
                }
            } finally {
                st.execute("rollback");st.execute("set search_path to public");st.execute("drop schema "+schema+" cascade");
            }
        }
    }
}
