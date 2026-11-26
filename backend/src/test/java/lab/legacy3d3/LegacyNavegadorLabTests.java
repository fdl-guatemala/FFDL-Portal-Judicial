package lab.legacy3d3;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.WebjudicialApplication;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConexionConfig;
import com.ffdl.webjudicial.legacy.service.LegacyValidator;
import com.ffdl.webjudicial.support.IsolatedPostgresInitializer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@EnabledIfEnvironmentVariable(named = "LEGACY_3D3_URL",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]{4,5}/legacy3d1_[a-f0-9]{12}")
class LegacyNavegadorLabTests {
    @Test
    void navegadorConAplicacionYDosIdentidadesJdbc() throws Exception {
        Path lab = Path.of(System.getenv("LEGACY_3D3_ROOT")).toRealPath();
        boolean deriva = Boolean.getBoolean("legacy.3e1.deriva");
        boolean revocacion = Boolean.getBoolean("legacy.3e3.revocacion");
        String fase = revocacion ? "3e3" : deriva ? "3e1" : Boolean.getBoolean("legacy.3d6.bloqueo") ? "3d6" : "3d[35]";
        assertThat(lab.getFileName().toString()).matches("legacy" + fase + "-pg-[a-f0-9]{12}");
        assertThat(lab.resolve("cluster/postmaster.pid")).exists();
        String url = System.getenv("LEGACY_3D3_URL");
        int port = Integer.parseInt(url.substring(url.lastIndexOf(':') + 1, url.lastIndexOf('/')));
        assertThat(port).isBetween(1025, 65535).isNotIn(5432, 5433);
        assertThat(Files.readAllLines(lab.resolve("cluster/postmaster.pid")).get(3))
                .isEqualTo(Integer.toString(port));

        excel(lab.resolve("compartido.xlsx"), List.of(
                Map.of("cod_opera", "SINT-A1", "en_ejecuc", "V", "total_mora", "35.00"),
                Map.of("cod_opera", "SINT-A2", "en_ejecuc", "F", "total_mora", "15.00"),
                Map.of("cod_opera", "SINT-A3", "en_ejecuc", "V", "total_mora", "25.00")));
        excel(lab.resolve("distinto.xlsx"), List.of(Map.of("cod_opera", "SINT-B1", "en_ejecuc", "V")));
        excel(lab.resolve("fallo.xlsx"), List.of(Map.of("cod_opera", "SINT-HTTP-ROLLBACK", "en_ejecuc", "V")));
        excel(lab.resolve("estructura.xlsx"), List.of());
        var config = Path.of(WebjudicialApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .resolve("application.properties").toUri();
        boolean judicial = Boolean.getBoolean("legacy.3d5.judicial");
        var fixture = new JdbcTemplate(new DriverManagerDataSource(url, "legacy_fixture",
                System.getenv("LEGACY_3D3_FIXTURE_PASSWORD")));
        String ejecutarBloqueo = "EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea)";
        for (boolean preparacion : judicial ? List.of(false) : List.of(true, false)) {
            var aplicacion = new SpringApplicationBuilder(WebjudicialApplication.class, Configuracion.class)
                    .registerShutdownHook(false).build();
            // Este ensayo ya verificó su clúster nativo. El inicializador de las demás pruebas abre otro clúster.
            aplicacion.setInitializers(aplicacion.getInitializers().stream()
                    .filter(inicializador -> !(inicializador instanceof IsolatedPostgresInitializer)).toList());
            boolean probarFallo = deriva && preparacion;
            if (probarFallo) fixture.execute("REVOKE " + ejecutarBloqueo + " FROM legacy_writer");
            try (var contexto = aplicacion.run(
                        "--spring.config.location=" + config,
                        "--spring.profiles.active=" + (preparacion ? "legacy-preparacion-lab" : "dev"),
                        "--server.address=127.0.0.1", "--server.port=0",
                        "--spring.datasource.url=" + url,
                        "--spring.datasource.username=legacy_auth",
                        "--legacy.preparacion.jdbc-url=" + (preparacion ? url : ""),
                        "--legacy.preparacion.db-user=" + (preparacion ? "legacy_writer" : ""),
                        "--legacy.preparacion.ssl-root-cert=" + (preparacion ? lab.resolve("tls.crt") : ""),
                        "--spring.sql.init.mode=never", "--spring.flyway.enabled=false",
                        "--spring.jpa.hibernate.ddl-auto=validate",
                        "--app.security.bootstrap.enabled=false", "--app.dev.seed.enabled=false",
                        "--app.security.session.local-http=false", "--server.servlet.session.cookie.secure=true",
                        "--server.servlet.session.cookie.name=__Host-FFDL-SESSION",
                        "--app.dev.permission-preview.enabled=" + !preparacion,
                        "--app.documentos.storage-path=" + lab.resolve("documentos"),
                        "--historical.migration.enabled=false", "--historical.migration.h2a.enabled=false",
                        "--legacy.import.enabled=false", "--legacy.preview.enabled=true",
                        "--legacy.preparacion.enabled=" + preparacion,
                        "--legacy.preparacion.api.enabled=" + preparacion,
                        "--legacy.disposicion.evaluacion.enabled=false", "--spring.devtools.restart.enabled=false",
                        "--spring.devtools.add-properties=false", "--debug=false",
                        "--logging.level.org.springframework.web=ERROR")) {
                var principal = contexto.getBean(DataSource.class);
                assertThat(new JdbcTemplate(principal).queryForObject("select session_user", String.class))
                        .isEqualTo("legacy_auth");
                if (preparacion) {
                    var financiera = contexto.getBean(LegacyPreparacionConexionConfig.FUENTE, DataSource.class);
                    assertThat(financiera).isNotSameAs(principal);
                    assertThat(contexto.getBean(LegacyPreparacionConexionConfig.TRANSACCIONES,
                            org.springframework.jdbc.support.JdbcTransactionManager.class).getDataSource())
                            .isSameAs(financiera);
                    assertThat(new JdbcTemplate(financiera).queryForObject("select session_user", String.class))
                            .isEqualTo("legacy_writer");
                } else assertThat(contexto.containsBean(LegacyPreparacionConexionConfig.FUENTE)).isFalse();
                assertThat(contexto.getBean("transactionManager"))
                        .isInstanceOf(org.springframework.orm.jpa.JpaTransactionManager.class);
                int http = ((WebServerApplicationContext) contexto).getWebServer().getPort();
                String modo = judicial ? "judicial" : preparacion ? "preparacion" : "dev";
                var salida = lab.resolve("navegador-" + modo + ".log");
                var node = new ProcessBuilder("node.exe", System.getenv("LEGACY_3D3_BROWSER_SCRIPT"),
                        modo, Integer.toString(http))
                        .redirectErrorStream(true).redirectOutput(salida.toFile());
                if (probarFallo) node.environment().put("LEGACY_3E1_ARRANQUE_INSEGURO", "true");
                var browser = node.start();
                try {
                    assertThat(browser.waitFor(240, TimeUnit.SECONDS)).as("flujo de navegador").isTrue();
                    System.out.print(Files.readString(salida));
                    assertThat(browser.exitValue()).isZero();
                } finally {
                    if (browser.isAlive()) browser.destroyForcibly();
                }
                if (revocacion && preparacion) LegacyRevocacionLab.verificar(contexto, fixture, http, lab);
            } finally {
                if (probarFallo) fixture.execute("GRANT " + ejecutarBloqueo + " TO legacy_writer");
            }
        }
    }

    static void excel(Path file, List<Map<String, String>> rows) throws Exception {
        try (var libro = new XSSFWorkbook(); var salida = Files.newOutputStream(file)) {
            var hoja = libro.createSheet();
            if (!rows.isEmpty()) {
                var header = hoja.createRow(0);
                for (int i = 0; i < LegacyValidator.COLUMNS.size(); i++)
                    header.createCell(i).setCellValue(LegacyValidator.COLUMNS.get(i));
                for (int row = 0; row < rows.size(); row++) {
                    var fila = hoja.createRow(row + 1);
                    Map<String, String> celdas = rows.get(row);
                    for (int i = 0; i < LegacyValidator.COLUMNS.size(); i++) {
                        String valor = celdas.get(LegacyValidator.COLUMNS.get(i));
                        if (valor != null) fila.createCell(i).setCellValue(valor);
                    }
                }
            }
            libro.write(salida);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Configuracion {
        @Bean @Primary
        Clock relojLaboratorio() {
            return new Clock() {
                @Override public ZoneId getZone() { return ZoneOffset.UTC; }
                @Override public Clock withZone(ZoneId zone) { return Clock.system(zone); }
                @Override public Instant instant() {
                    return Instant.now().plusSeconds(Files.exists(Path.of(System.getenv("LEGACY_3D3_ROOT"),
                            "avanzar-reloj")) ? 3700 : 0);
                }
            };
        }

    }
}
