package lab.m45;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.WebjudicialApplication;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionBloqueo;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConexionConfig;
import com.ffdl.webjudicial.support.IsolatedPostgresInitializer;
import java.net.ServerSocket;
import java.nio.file.*;
import java.sql.Connection;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.json.JsonMapper;

/** Solo Testcontainers propio, sin URL externa, mocks ni relajación de controles Legacy. */
@EnabledIfSystemProperty(named="m45.integral", matches="true")
class CarteraIntegralTests {
    final JsonMapper json = JsonMapper.builder().build();
    Connection bloqueo;

    @Test void angularSpringPostgresConIdentidadesSeparadas() throws Exception {
        Path root = Files.createTempDirectory("ffdl-m45-");
        Path evidence = Path.of(System.getProperty("m45.evidencia", "/tmp/ffdl-m45-evidencia")).toAbsolutePath();
        Files.createDirectories(evidence);
        int port;
        try (var socket = new ServerSocket(0, 0, java.net.InetAddress.getLoopbackAddress())) { port=socket.getLocalPort(); }
        assertThat(port).isNotIn(5432,5433).isGreaterThan(1024);
        String db="legacy3d1_"+UUID.randomUUID().toString().replace("-", "").substring(0,12);
        String password=UUID.randomUUID().toString();
        String marker=UUID.randomUUID().toString();
        // Host network permite acreditar inet_server_addr=127.0.0.1 y el puerto real,
        // como exige el laboratorio Legacy existente. No monta directorios ni volúmenes habituales.
        try(var pg=new GenericContainer<>("postgres:17-alpine")
                .withNetworkMode("host").withReuse(false)
                .withEnv("POSTGRES_DB",db).withEnv("POSTGRES_USER","fixture").withEnv("POSTGRES_PASSWORD",password)
                .withCommand("postgres","-p",Integer.toString(port),"-c","listen_addresses=127.0.0.1")
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s",2))
                .withStartupTimeout(Duration.ofSeconds(60))) {
            pg.start();
            String url="jdbc:postgresql://127.0.0.1:"+port+"/"+db;
            var ds=new DriverManagerDataSource(url,"fixture",password);
            var sql=new JdbcTemplate(ds);
            assertThat(sql.queryForObject("SELECT current_database()",String.class)).isEqualTo(db);
            try(var c=ds.getConnection()) {
                ScriptUtils.executeSqlScript(c,new FileSystemResource("../database/schema.sql"));
                ScriptUtils.executeSqlScript(c,new FileSystemResource("../database/data.sql"));
            }
            // Reutiliza íntegramente ACL/cuerpos canónicos del fixture M4.2; solo adapta su nombre aislado.
            sql.execute(Files.readString(Path.of("../database/tests/m42_cartera_acl.sql")).replace("m42_aislado",db));
            sql.execute("ALTER ROLE legacy_auth PASSWORD '"+password+"'");
            sql.execute("ALTER ROLE legacy_writer PASSWORD '"+password+"'");
            sql.execute("REVOKE TEMP ON DATABASE "+db+" FROM PUBLIC");
            sql.execute("""
                CREATE SCHEMA legacy_test;
                CREATE TABLE legacy_test.preparacion_api(testigo uuid, iniciado_en timestamptz);
                GRANT USAGE ON SCHEMA legacy_test TO legacy_writer;
                GRANT SELECT ON legacy_test.preparacion_api TO legacy_writer;
                GRANT SELECT ON ALL TABLES IN SCHEMA public TO legacy_auth;
                GRANT INSERT, UPDATE ON casos,demandados,grupos,actuaciones,documentos,auditoria,
                    correlativos_sucursal,auditoria_exportaciones_reportes TO legacy_auth;
                GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO legacy_auth;
                """);
            sql.update("INSERT INTO legacy_test.preparacion_api VALUES (?::uuid,pg_postmaster_start_time())",marker);
            int branch=branch(sql,"M45-A"), other=branch(sql,"M45-B");
            var actors=new LinkedHashMap<String,Integer>();
            String hash=new BCryptPasswordEncoder().encode("M45-sintetico-123!");
            var roles=List.of("Admin","Asistente","Asesor legal","Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones");
            for(int n=0;n<roles.size();n++) {
                int id=sql.queryForObject("""
                    INSERT INTO usuarios(nombre,correo,contrasena_hash,rol_id,sucursal_id)
                    SELECT 'Persona sintética M4.5',?,?,id,? FROM roles WHERE nombre=? RETURNING id
                    """,Integer.class,"m45-"+n+"@example.test",hash,n>=1&&n<=3?branch:null,roles.get(n));
                actors.put(roles.get(n),id);
            }
            sql.update("INSERT INTO usuarios(nombre,correo,contrasena_hash,rol_id,sucursal_id) SELECT 'Otro editor','m45-otro@example.test',?,id,? FROM roles WHERE nombre='Asistente'",hash,other);
            for(var entry:Map.of("a.xlsx",List.of("0001","A-SOLO","DUP"," dup "),
                    "b.xlsx",List.of("0001","B-SOLO"),"a2.xlsx",List.of("NUEVO","0001"),
                    "a3.xlsx",List.of("FINAL","0001"),"bad.xlsx",List.of("INVALIDO")).entrySet())
                excel(root.resolve(entry.getKey()),entry.getValue(),entry.getKey().equals("b.xlsx")?"Sucursal B":"Sucursal A",entry.getKey().equals("bad.xlsx"));
            Files.writeString(root.resolve("fixture.json"),json.writeValueAsString(Map.of("branch",branch,"other",other)));
            var config=Path.of(WebjudicialApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI()).resolve("application.properties").toUri();
            var app=new SpringApplicationBuilder(WebjudicialApplication.class).registerShutdownHook(false).build();
            app.setInitializers(app.getInitializers().stream().filter(i->!(i instanceof IsolatedPostgresInitializer)).toList());
            try(var context=app.run("--spring.config.location="+config,"--spring.profiles.active=legacy-preparacion-lab",
                    "--server.address=127.0.0.1","--server.port=0",
                    "--spring.datasource.url="+url,"--spring.datasource.username=legacy_auth","--spring.datasource.password="+password,
                    "--legacy.preparacion.jdbc-url="+url,"--legacy.preparacion.db-user=legacy_writer","--legacy.preparacion.db-password="+password,
                    "--legacy.preparacion.api.lab-marker="+marker,"--legacy.preparacion.lab-tls-disabled=true",
                    "--legacy.preview.enabled=true","--legacy.preparacion.enabled=true","--legacy.preparacion.api.enabled=true",
                    "--legacy.preview.max-lots=64","--spring.jpa.hibernate.ddl-auto=validate","--spring.flyway.enabled=false","--spring.sql.init.mode=never",
                    "--app.security.bootstrap.enabled=false","--app.dev.seed.enabled=false","--app.dev.permission-preview.enabled=false",
                    "--legacy.import.enabled=false","--historical.migration.enabled=false","--historical.migration.h2a.enabled=false",
                    "--app.security.session.local-http=false","--server.servlet.session.cookie.secure=true",
                    "--app.documentos.storage-path="+root.resolve("documentos"),"--spring.devtools.restart.enabled=false",
                    "--logging.level.org.springframework.web=ERROR","--logging.level.org.hibernate.SQL=ERROR")) {
                var auth=context.getBean(DataSource.class);
                var writer=context.getBean(LegacyPreparacionConexionConfig.FUENTE,DataSource.class);
                assertThat(auth).isNotSameAs(writer);
                assertThat(new JdbcTemplate(auth).queryForObject("SELECT session_user",String.class)).isEqualTo("legacy_auth");
                assertThat(LegacyPreparacionBloqueo.verificado(new JdbcTemplate(writer),"legacy_auth")).isTrue();
                int http=((WebServerApplicationContext)context).getWebServer().getPort();
                var process=new ProcessBuilder("node","docs/m45-cartera-integral.cjs",Integer.toString(http),root.toString(),evidence.toString())
                        .directory(Path.of("../frontend").toFile()).redirectErrorStream(true).redirectOutput(evidence.resolve("navegador.log").toFile());
                process.environment().put("M45_ANGULAR",System.getProperty("m45.angular","/tmp/ffdl-m45-angular/browser"));
                var browser=process.start();
                try {
                    long until=System.nanoTime()+Duration.ofMinutes(5).toNanos();
                    while(browser.isAlive() && System.nanoTime()<until) {
                        Path command=root.resolve("control.json");
                        if(Files.exists(command)) {
                            var node=json.readTree(Files.readString(command));
                            Files.delete(command);
                            Object result=control(node.get("action").asString(),sql,ds,actors,branch,other);
                            Files.writeString(root.resolve("answer.tmp"),json.writeValueAsString(Map.of("ok",true,"result",result)));
                            Files.move(root.resolve("answer.tmp"),root.resolve("answer.json"),StandardCopyOption.ATOMIC_MOVE);
                        }
                        Thread.sleep(20);
                    }
                    assertThat(browser.isAlive()).as("Laboratorio dentro del plazo").isFalse();
                    assertThat(browser.exitValue()).as("Navegador: %s",Files.readString(evidence.resolve("navegador.log"))).isZero();
                    assertThat(sql.queryForObject("SELECT count(*) FROM demandados WHERE origen_datos='CARTERA'",Integer.class)).isGreaterThanOrEqualTo(3);
                    assertThat(sql.queryForObject("SELECT count(*) FROM auditoria WHERE tabla='demandados' AND valor_nuevo ? 'procedenciaCartera'",Integer.class)).isGreaterThanOrEqualTo(3);
                    Files.writeString(evidence.resolve("base-verificada.txt"),"PostgreSQL 17 desechable; dos identidades sin privilegios elevados; ACL Legacy verificadas; ningún destino externo.\n");
                } finally {
                    if(bloqueo!=null) { bloqueo.rollback();bloqueo.close();bloqueo=null; }
                    if(browser.isAlive()) browser.destroyForcibly().waitFor();
                }
            }
        }
        // Solo elimina archivos sintéticos creados por esta ejecución, al terminar con éxito.
        try(var paths=Files.walk(root)) { for(var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
    }
    Object control(String action,JdbcTemplate sql,DataSource ds,Map<String,Integer> actors,int branch,int other) throws Exception {
        return switch(action) {
            case "expire" -> {
                sql.update("UPDATE legacy_lote SET creado_en=now()-interval '100 days',retener_hasta=now()-interval '1 day' WHERE id=(SELECT lote_id FROM legacy_publicacion_cartera WHERE sucursal_id=?)",other);
                yield true;
            }
            case "block-publication" -> {
                bloqueo=ds.getConnection();bloqueo.setAutoCommit(false);
                try(var statement=bloqueo.prepareStatement("SELECT sucursal_id FROM legacy_publicacion_cartera WHERE sucursal_id=? FOR UPDATE")) { statement.setInt(1,branch);statement.executeQuery().close(); }
                yield true;
            }
            case "block-user" -> {
                bloqueo=ds.getConnection();bloqueo.setAutoCommit(false);
                try(var statement=bloqueo.prepareStatement("SELECT id FROM usuarios WHERE id=? FOR UPDATE")) { statement.setInt(1,actors.get("Asistente"));statement.executeQuery().close(); }
                yield true;
            }
            case "waiting" -> sql.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE usename IN ('legacy_writer','legacy_auth') AND wait_event_type='Lock'",Integer.class);
            case "release" -> { bloqueo.commit();bloqueo.close();bloqueo=null;yield true; }
            case "revoke-release" -> {
                try(var statement=bloqueo.prepareStatement("UPDATE usuarios SET activo=false WHERE id=?")) { statement.setInt(1,actors.get("Asistente"));statement.executeUpdate(); }
                bloqueo.commit();bloqueo.close();bloqueo=null;yield true;
            }
            case "fail-audit" -> { sql.execute("ALTER TABLE auditoria ADD CONSTRAINT m45_fallo_auditoria CHECK (valor_nuevo->>'nombre' IS DISTINCT FROM 'FALLAR_M45') NOT VALID");yield true; }
            case "restore-audit" -> { sql.execute("ALTER TABLE auditoria DROP CONSTRAINT m45_fallo_auditoria");yield true; }
            case "snapshot" -> Map.of("cases",sql.queryForObject("SELECT count(*) FROM casos",Integer.class),"defendants",sql.queryForObject("SELECT count(*) FROM demandados",Integer.class),"events",sql.queryForObject("SELECT count(*) FROM legacy_evento WHERE accion='PUBLICAR_CARTERA'",Integer.class));
            case "verify" -> {
                assertThat(sql.queryForObject("SELECT count(*) FROM demandados WHERE nombre='Corrección M45' AND origen_datos='CARTERA' AND referencia_origen='0001' AND capital=100 AND gastos_administrativos=20 AND mora=5",Integer.class)).isEqualTo(1);
                assertThat(sql.queryForObject("SELECT count(*) FROM auditoria WHERE tabla='demandados' AND valor_nuevo->>'nombre'='Corrección M45' AND (valor_nuevo->'procedenciaCartera'->>'nombreCorregido')::boolean",Integer.class)).isEqualTo(1);
                assertThat(sql.queryForObject("SELECT count(*) FROM legacy_operacion_origen WHERE des_client='Sucursal A 0001' AND cap_vencid=10.001 AND ga_enmora=20.002 AND ga_vencido=30.003 AND int_morato=40.004",Integer.class)).isGreaterThanOrEqualTo(1);
                assertThat(sql.queryForObject("SELECT count(*) FROM auditoria WHERE tabla='demandados' AND valor_nuevo->>'nombre'='Corrección M45' AND valor_nuevo->'procedenciaCartera'->>'versionAsignacion'='CARTERA-1' AND (valor_nuevo->'procedenciaCartera'->'importesSugeridos'->>'capital')::numeric=10.001 AND (valor_nuevo->'procedenciaCartera'->'diferencias'->>'capital')::numeric=89.999 AND (valor_nuevo->'procedenciaCartera'->'diferencias'->>'gastosAdministrativos')::numeric=-30.005 AND (valor_nuevo->'procedenciaCartera'->'diferencias'->>'mora')::numeric=-35.004",Integer.class)).isEqualTo(1);
                assertThat(sql.queryForObject("SELECT count(*) FROM demandados WHERE origen_datos='MANUAL'",Integer.class)).isGreaterThanOrEqualTo(1);
                assertThat(sql.queryForObject("SELECT count(*) FROM demandados WHERE nombre='FALLAR_M45'",Integer.class)).isZero();
                yield true;
            }
            default -> throw new IllegalArgumentException("Control sintético desconocido");
        };
    }
    int branch(JdbcTemplate sql,String code) { return sql.queryForObject("INSERT INTO sucursales(codigo,nombre) VALUES (?,?) RETURNING id",Integer.class,code,"Sucursal sintética "+code); }
    void excel(Path path,List<String> codes,String name,boolean invalid) throws Exception {
        try(var wb=new XSSFWorkbook();var out=Files.newOutputStream(path)) {
            var sheet=wb.createSheet("Cartera");var header=sheet.createRow(0);
            var columns=List.of("cod_opera","des_client","cap_vencid","ga_enmora","ga_vencido","int_morato");
            for(int c=0;c<6;c++) header.createCell(c).setCellValue(columns.get(c));
            for(int n=0;n<codes.size();n++) {
                var row=sheet.createRow(n+1);var values=List.of(codes.get(n),name+" "+codes.get(n),invalid?"importe inválido":"10.001","20.002","30.003","40.004");
                for(int c=0;c<6;c++) row.createCell(c).setCellValue(values.get(c));
            }
            wb.write(out);
        }
    }
}
