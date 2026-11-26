package com.ffdl.webjudicial.historico;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.WebjudicialApplication;
import com.ffdl.webjudicial.historico.controller.HistoricalPreviewController;
import com.ffdl.webjudicial.support.IsolatedPostgresInitializer;
import java.io.ByteArrayOutputStream;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "FFDL_IMPORTACIONES2_JDBC",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]{4,5}/importaciones2_[a-f0-9]{12}")
class HistoricalPreviewPostgresTests {
    private static final String PATH = HistoricalPreviewController.PATH;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void loginRealYMultipartMayorDeDiezMiBSinEscrituras() throws Exception {
        String jdbc = System.getenv("FFDL_IMPORTACIONES2_JDBC");
        Path root = Path.of(System.getenv("FFDL_IMPORTACIONES2_ROOT")).toRealPath();
        assertThat(root.getFileName().toString()).matches("importaciones2-pg-[a-f0-9]{12}");
        var metadata = Files.readAllLines(root.resolve("cluster/postmaster.pid"));
        int pgPort = Integer.parseInt(metadata.get(3));
        assertThat(pgPort).isBetween(1025, 65535).isNotIn(5432, 5433);
        assertThat(jdbc).isEqualTo("jdbc:postgresql://127.0.0.1:" + pgPort + "/importaciones2_"
                + root.getFileName().toString().substring("importaciones2-pg-".length()));

        var config = Path.of(WebjudicialApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .resolve("application.properties").toUri();
        var app = new SpringApplicationBuilder(WebjudicialApplication.class).registerShutdownHook(false).build();
        app.setInitializers(app.getInitializers().stream().filter(i -> !(i instanceof IsolatedPostgresInitializer)).toList());
        try (var context = app.run("--spring.config.location=" + config, "--server.address=127.0.0.1", "--server.port=0",
                "--spring.datasource.url=" + jdbc, "--spring.datasource.username=historical_auth",
                "--spring.sql.init.mode=never", "--spring.flyway.enabled=false", "--spring.jpa.hibernate.ddl-auto=validate",
                "--app.security.bootstrap.enabled=false", "--app.dev.seed.enabled=false", "--spring.devtools.restart.enabled=false",
                "--app.documentos.storage-path=" + root.resolve("documentos"))) {
            var sql = new JdbcTemplate(context.getBean(DataSource.class));
            assertThat(sql.queryForObject("SELECT session_user || ':' || current_setting('server_version_num')::int / 10000",
                    String.class)).isEqualTo("historical_auth:17");
            int httpPort = ((WebServerApplicationContext) context).getWebServer().getPort();
            URI origin = URI.create("http://127.0.0.1:" + httpPort);
            var cookies = new LinkedHashMap<String, String>();
            try (var http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
                var csrf = send(http, origin, "/api/auth/csrf", cookies, null, null);
                assertThat(csrf.statusCode()).isEqualTo(204);
                remember(csrf, cookies);
                String body = JSON.writeValueAsString(Map.of("correo", "sintetico@example.test",
                        "contrasena", System.getenv("FFDL_IMPORTACIONES2_USER_PASSWORD")));
                var login = send(http, origin, "/api/auth/login", cookies, "application/json", body.getBytes(StandardCharsets.UTF_8));
                assertThat(login.statusCode()).isEqualTo(200);
                remember(login, cookies);

                byte[] workbook = HistoricalPreviewHttpTests.book(false, wb -> {
                    byte[] filler = new byte[11 * 1024 * 1024];
                    new Random(20).nextBytes(filler);
                    wb.addPicture(filler, Workbook.PICTURE_TYPE_PNG);
                });
                assertThat(workbook.length).isGreaterThan(10 * 1024 * 1024);
                var content = new ByteArrayOutputStream();
                content.write("--evidencia\r\nContent-Disposition: form-data; name=\"file\"; filename=\"laboratorio.xlsx\"\r\n\r\n"
                        .getBytes(StandardCharsets.UTF_8));
                content.write(workbook);
                content.write("\r\n--evidencia--\r\n".getBytes(StandardCharsets.UTF_8));
                var preview = send(http, origin, PATH, cookies, "multipart/form-data; boundary=evidencia", content.toByteArray());
                assertThat(preview.statusCode()).as("Resultado de multipart histórico").isEqualTo(201);
                var summary = JSON.readTree(preview.body());
                assertThat(summary.path("cases").asInt()).isEqualTo(2);
                String id = summary.path("id").asString();
                assertThat(send(http, origin, PATH + "/" + id + "/expedientes", cookies, null, null).statusCode()).isEqualTo(200);
                assertThat(send(http, origin, "/api/auth/logout", cookies, "application/json", new byte[0]).statusCode()).isEqualTo(204);
                assertThat(send(http, origin, PATH + "/" + id, cookies, null, null).statusCode()).isEqualTo(401);
            }
        }
    }

    static HttpResponse<String> send(HttpClient http, URI origin, String path, Map<String, String> cookies,
                                             String type, byte[] body) throws Exception {
        return send(http, origin, path, cookies, type, body, "0");
    }

    static HttpResponse<String> send(HttpClient http, URI origin, String path, Map<String, String> cookies,
                                     String type, byte[] body, String revision) throws Exception {
        var request = HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(30))
                .header("X-FFDL-Context", revision);
        if (!cookies.isEmpty()) request.header("Cookie", cookies.entrySet().stream()
                .map(c -> c.getKey() + "=" + c.getValue()).collect(java.util.stream.Collectors.joining("; ")));
        if (cookies.containsKey("__Host-XSRF-TOKEN"))
            request.header("X-XSRF-TOKEN", cookies.get("__Host-XSRF-TOKEN"));
        if (type != null) request.header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofByteArray(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    static void remember(HttpResponse<String> response, Map<String, String> cookies) {
        response.headers().allValues("Set-Cookie").stream().flatMap(h -> HttpCookie.parse(h).stream())
                .filter(c -> c.getName().equals("__Host-XSRF-TOKEN") || c.getName().equals("__Host-FFDL-SESSION"))
                .forEach(c -> cookies.put(c.getName(), c.getValue()));
    }
}
