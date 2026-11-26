package com.ffdl.webjudicial.historico;

import static com.ffdl.webjudicial.historico.HistoricalPreviewPostgresTests.remember;
import static com.ffdl.webjudicial.historico.HistoricalPreviewPostgresTests.send;
import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.WebjudicialApplication;
import com.ffdl.webjudicial.historico.controller.HistoricalPreviewController;
import com.ffdl.webjudicial.historico.service.HistoricalBranchScope.*;
import com.ffdl.webjudicial.support.IsolatedPostgresInitializer;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "FFDL_IMPORTACIONES5F_JDBC",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]{4,5}/importaciones5f_[a-f0-9]{12}")
class HistoricalBranchScopePostgresTests {
    private static final String PATH = HistoricalPreviewController.PATH;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static volatile Gate gate;
    private record Gate(CountDownLatch entered, CountDownLatch release) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class DelayedScope {
        @Bean
        static BeanPostProcessor waitAfterCheckingCatalog() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!name.equals("historicalBranchScope")) return bean;
                    var proxy = new ProxyFactory(bean);
                    proxy.setProxyTargetClass(true);
                    proxy.addAdvice((MethodInterceptor) invocation -> {
                        Object result = invocation.proceed();
                        var waiting = gate;
                        if (waiting != null && invocation.getMethod().getName().equals("stillCurrent")) {
                            waiting.entered().countDown();
                            if (!waiting.release().await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Prueba sin liberar");
                        }
                        return result;
                    });
                    return proxy.getProxy();
                }
            };
        }
    }

    @Test
    void aislaResultadosMixtosYRevocaElAlcanceAnterior() throws Exception {
        String jdbc = System.getenv("FFDL_IMPORTACIONES5F_JDBC");
        Path root = Path.of(System.getenv("FFDL_IMPORTACIONES5F_ROOT")).toRealPath();
        assertThat(root.getFileName().toString()).matches("importaciones5f-pg-[a-f0-9]{12}");
        int port = Integer.parseInt(Files.readAllLines(root.resolve("cluster/postmaster.pid")).get(3));
        assertThat(port).isBetween(1025, 65535).isNotIn(5432,5433);
        assertThat(jdbc).isEqualTo("jdbc:postgresql://127.0.0.1:" + port + "/importaciones5f_"
                + root.getFileName().toString().substring("importaciones5f-pg-".length()));
        var source = new PGSimpleDataSource();
        source.setURL(jdbc);
        source.setUser("legacy_fixture");
        source.setPassword(System.getenv("FFDL_IMPORTACIONES5F_OWNER_PASSWORD"));
        var fixture = new JdbcTemplate(source);
        assertThat(Path.of(fixture.queryForObject("show data_directory", String.class)).normalize())
                .isEqualTo(root.resolve("cluster"));
        assertThat(fixture.queryForObject("select current_setting('server_version_num')::int / 10000", Integer.class)).isEqualTo(17);
        byte[] first = book(0), changed = book(1), unknownFile = book(2);
        byte[] grouped = groupBook(false), alteredGroup = groupBook(true);
        var manifest = JSON.writeValueAsString(new Manifest(List.of(file(first), file(changed), file(grouped), file(alteredGroup))));
        var config = Path.of(WebjudicialApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .resolve("application.properties").toUri();
        var app = new SpringApplicationBuilder(WebjudicialApplication.class).registerShutdownHook(false).build();
        app.addPrimarySources(List.of(DelayedScope.class));
        app.setInitializers(app.getInitializers().stream().filter(i -> !(i instanceof IsolatedPostgresInitializer)).toList());
        try (var context = app.run("--spring.config.location=" + config, "--server.address=127.0.0.1", "--server.port=0",
                "--spring.datasource.url=" + jdbc, "--spring.datasource.username=historical_auth",
                "--spring.sql.init.mode=never", "--spring.flyway.enabled=false", "--spring.jpa.hibernate.ddl-auto=validate",
                "--app.security.bootstrap.enabled=false", "--app.dev.seed.enabled=false", "--spring.devtools.restart.enabled=false",
                "--spring.profiles.active=dev", "--app.dev.permission-preview.enabled=true",
                "--app.security.session.local-http=false", "--server.servlet.session.cookie.name=__Host-FFDL-SESSION",
                "--server.servlet.session.cookie.secure=true",
                "--app.documentos.storage-path=" + root.resolve("documentos"), "--historico.preview.branch-scope.enabled=true",
                "--historico.preview.catalog-comparison.enabled=true",
                "--historico.preview.branch-scope.manifest=" + manifest);
             var http = HttpClient.newHttpClient()) {
            var sql = new JdbcTemplate(context.getBean(DataSource.class));
            assertThat(sql.queryForObject("select has_table_privilege(current_user, 'public.sucursales', 'UPDATE')", Boolean.class)).isFalse();
            var origin = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) context).getWebServer().getPort());
            verifyGroups(http, origin, grouped, alteredGroup, fixture);
            var admin = login(http, origin, "admin");
            var assistant = login(http, origin, "asistente");
            var lawyer = login(http, origin, "asesor");
            var otherAssistant = login(http, origin, "asistentedos");
            var noBranch = login(http, origin, "sinsucursal");
            var manager = login(http, origin, "gerente");
            assertThat(capability(http, origin, admin)).isTrue();
            assertThat(capability(http, origin, assistant)).isTrue();
            assertThat(capability(http, origin, lawyer)).isTrue();
            assertThat(capability(http, origin, otherAssistant)).isTrue();
            assertThat(capability(http, origin, noBranch)).isFalse();
            assertThat(capability(http, origin, manager)).isFalse();
            upload(http, origin, noBranch, first, 403);
            upload(http, origin, manager, first, 403);
            JsonNode global = upload(http, origin, admin, first, 201);
            JsonNode scoped = upload(http, origin, assistant, first, 201);
            JsonNode betaScope = upload(http, origin, lawyer, first, 201);
            JsonNode secondScope = upload(http, origin, otherAssistant, first, 201);
            assertThat(global.path("cases").asInt()).isEqualTo(4);
            var adminCases = get(http, origin, admin, global, "/expedientes", 200).path("items");
            assertThat(adminCases.get(2).path("branchId").isNull()).isTrue();
            assertThat(adminCases.get(3).path("branchId").isNull()).isTrue();
            assertThat(scoped.path("cases").asInt()).isEqualTo(1);
            assertThat(betaScope.path("cases").asInt()).isEqualTo(1);
            assertThat(secondScope.path("cases").asInt()).isEqualTo(1);
            assertThat(get(http, origin, lawyer, betaScope, "/expedientes", 200).path("items").get(0)
                    .path("branchId").asInt()).isEqualTo(902);
            assertThat(scoped.path("actions").asInt()).isEqualTo(1);
            assertThat(get(http, origin, assistant, scoped, "/expedientes?size=1&page=1", 200).path("items").size()).isZero();
            assertThat(get(http, origin, lawyer, betaScope, "/expedientes?size=1&page=1", 200).path("total").asInt()).isEqualTo(1);
            assertThat(get(http, origin, assistant, scoped, "/incidencias", 200).path("items").valueStream())
                    .allSatisfy(item -> assertThat(item.path("caseNumber").asInt()).isEqualTo(1));
            get(http, origin, lawyer, scoped, "", 404);
            get(http, origin, otherAssistant, scoped, "/expedientes", 404);
            get(http, origin, noBranch, scoped, "/expedientes", 403);

            JsonNode alternate = upload(http, origin, assistant, changed, 201);
            for (String suffix : List.of("/expedientes", "/incidencias", "/actuaciones", "/referencias-catalogo")) {
                assertThat(get(http, origin, assistant, scoped, suffix, 200))
                        .isEqualTo(get(http, origin, assistant, alternate, suffix, 200));
            }
            for (String field : List.of("sheets", "cases", "parties", "casesWithUnresolvedParties", "actions", "linkedActions",
                    "pendingActions", "omittedActions", "issues", "unresolvedCatalogs", "catalogConflicts", "possibleDuplicates",
                    "casesRequiringReview", "fileName")) {
                assertThat(alternate.path(field)).isEqualTo(scoped.path(field));
            }
            try {
                fixture.update("update public.sucursales set codigo='B-CAMBIO' where id=902");
                get(http, origin, lawyer, betaScope, "", 404);
                get(http, origin, assistant, scoped, "", 200);
                var changedCode = upload(http, origin, lawyer, first, 201);
                assertThat(changedCode.path("cases").asInt()).isZero();
            } finally {
                fixture.update("update public.sucursales set codigo='B' where id=902");
            }
            assertThat(upload(http, origin, login(http, origin, "asistente"), unknownFile, 422).path("code").asString())
                    .isEqualTo("WORKBOOK_SCOPE_UNAVAILABLE");
            var late = login(http, origin, "asistente");
            var lateSummary = upload(http, origin, late, first, 201);
            try {
                changeDuringRead(http, origin, late, lateSummary,
                        () -> fixture.update("update public.usuarios set activo=false where id=9002"));
            } finally {
                fixture.update("update public.usuarios set activo=true where id=9002");
            }
            var beforeTransfer = login(http, origin, "asistente");
            var originScope = upload(http, origin, beforeTransfer, first, 201);
            try {
                changeDuringRead(http, origin, beforeTransfer, originScope,
                        () -> fixture.update("update public.usuarios set sucursal_id=902 where id=9002"));
                var relocated = login(http, origin, "asistente");
                assertThat(capability(http, origin, relocated)).isTrue();
                get(http, origin, relocated, originScope, "", 404);
                var newScope = upload(http, origin, relocated, first, 201);
                assertThat(get(http, origin, relocated, newScope, "/expedientes", 200).path("items").valueStream())
                        .hasSize(1).allSatisfy(item -> assertThat(item.path("branchId").asInt()).isEqualTo(902));
            } finally { fixture.update("update public.usuarios set sucursal_id=901 where id=9002"); }
            int adminRole = fixture.queryForObject("select id from public.roles where nombre='Admin'", Integer.class);
            var switched = send(http, origin, "/api/auth/preview/switch", admin, "application/json",
                    JSON.writeValueAsBytes(Map.of("rolId", adminRole)));
            assertThat(switched.statusCode()).isEqualTo(204);
            String revision = JSON.readTree(send(http, origin, "/api/auth/me", admin, null, null).body())
                    .path("vistaPrevia").path("revision").asString();
            String previous = PATH + "/" + global.path("id").asString();
            assertThat(send(http, origin, previous, admin, null, null, revision).statusCode()).isEqualTo(403);
            assertThat(JSON.readTree(send(http, origin, "/api/auth/me", admin, null, null, revision).body())
                    .path("historicalExcel").asBoolean()).isFalse();
            assertThat(send(http, origin, "/api/auth/preview/exit", admin, "application/json", new byte[0], revision)
                    .statusCode()).isEqualTo(204);
            String returned = JSON.readTree(send(http, origin, "/api/auth/me", admin, null, null).body())
                    .path("vistaPrevia").path("revision").asString();
            assertThat(send(http, origin, previous, admin, null, null, returned).statusCode()).isEqualTo(404);
        }
    }

    private static void verifyGroups(HttpClient http, URI origin, byte[] bytes, byte[] altered, JdbcTemplate fixture)
            throws Exception {
        String path = "/correspondencias-agrupadas";
        var assistant = login(http, origin, "asistente");
        var lawyer = login(http, origin, "asesor");
        var admin = login(http, origin, "admin");
        var scoped = upload(http, origin, assistant, bytes, 201);
        var observed = get(http, origin, assistant, scoped, path, 200);
        var items = observed.path("items");
        assertThat(items.valueStream().map(row -> row.path("original").asString())).containsExactly(
                "Juzgado Alfa", "JUZGADO ALFA", " Juzgado Alfa ", "Juzgádo Alfa", "Juzgado Doble");
        assertThat(get(http, origin, assistant, scoped, path + "?page=1&size=1", 200).path("total").asInt()).isEqualTo(5);
        assertThat(get(http, origin, assistant, scoped, path + "?page=5&size=1", 200).path("items").size()).isZero();
        var changed = upload(http, origin, assistant, altered, 201);
        assertThat(get(http, origin, assistant, changed, path, 200)).isEqualTo(observed);
        var beta = upload(http, origin, lawyer, bytes, 201);
        assertThat(get(http, origin, lawyer, beta, path, 200).path("total").asInt()).isOne();
        get(http, origin, lawyer, scoped, path + "/1", 404);
        get(http, origin, assistant, scoped, path + "/7", 404);
        var global = upload(http, origin, admin, bytes, 201);
        var complete = get(http, origin, admin, global, path + "/1", 200);
        assertThat(complete.path("cells").size()).isEqualTo(4);
        assertThat(complete.path("group").path("eligible").asInt()).isEqualTo(3);
        assertThat(complete.path("cells").get(3).path("blockedReason").asString()).isEqualTo("BRANCH_UNVERIFIED");
        assertThat(complete.path("cells").get(0).path("origin").path("column").asInt()).isEqualTo(6);

        var detail = get(http, origin, assistant, scoped, path + "/1", 200);
        assertThat(detail.path("cells").valueStream())
                .hasSize(2).allSatisfy(cell -> {
                    assertThat(cell.path("origin").isNull()).isTrue();
                    assertThat(cell.path("blockedReason").isNull()).isTrue();
                });
        assertThat(detail.path("selectableDestinationId").asInt()).isPositive()
                .isEqualTo(detail.path("candidates").get(0).path("id").asInt());
        assertThat(get(http, origin, assistant, changed, path + "/1", 200)).isEqualTo(detail);
        var ambiguous = get(http, origin, assistant, scoped, path + "/5", 200);
        assertThat(ambiguous.path("selectableDestinationId").isNull()).isTrue();
        assertThat(ambiguous.path("candidates").size()).isEqualTo(2);
        assertThat(ambiguous.path("cells").get(0).path("blockedReason").asString()).isEqualTo("AMBIGUOUS_REFERENCE");
        try {
            fixture.update("update public.juzgados set nombre='Juzgado Renombrado' where nombre='Juzgado Alfa'");
            var outdated = get(http, origin, assistant, scoped, path + "/1", 200);
            assertThat(outdated.path("selectableDestinationId").isNull()).isTrue();
            assertThat(outdated.path("cells").get(0).path("blockedReason").asString()).isEqualTo("CATALOG_EVIDENCE_CHANGED");
        } finally {
            fixture.update("update public.juzgados set nombre='Juzgado Alfa' where nombre='Juzgado Renombrado'");
        }
        for (var cookies : List.of(assistant, lawyer, admin)) {
            assertThat(send(http, origin, "/api/auth/logout", cookies, "application/json", new byte[0]).statusCode()).isEqualTo(204);
        }
    }

    private static byte[] groupBook(boolean altered) throws Exception {
        return HistoricalPreviewHttpTests.book(false, wb -> {
            var summary = wb.getSheetAt(0);
            summary.getRow(0).createCell(5).setCellValue("Juzgado");
            String[] names = {"Juzgado Alfa", altered ? "Solo otra sucursal" : "Juzgado Alfa", "Juzgado Alfa",
                    "Juzgado Alfa", "JUZGADO ALFA", " Juzgado Alfa ", "Juzgádo Alfa", "Juzgado Doble"};
            for (int index = 0; index < names.length; index++) {
                int rowNumber = index + 1;
                var row = rowNumber <= 2 ? summary.getRow(rowNumber) : summary.createRow(rowNumber);
                if (rowNumber > 2) {
                    row.createCell(0).setCellValue("00" + rowNumber);
                    row.createCell(1).setCellValue("SINT-" + rowNumber);
                    row.createCell(2);
                }
                row.getCell(2).setCellValue(switch (rowNumber) {
                    case 2 -> "Beta";
                    case 4 -> "Sin mapping";
                    default -> "Alfa";
                });
                row.createCell(5).setCellValue(names[index]);
            }
        });
    }

    private static void changeDuringRead(HttpClient http, URI origin, Map<String, String> cookies,
                                         JsonNode summary, Runnable change) throws Exception {
        var waiting = new Gate(new CountDownLatch(1), new CountDownLatch(1));
        gate = waiting;
        try (var executor = Executors.newSingleThreadExecutor()) {
            var response = executor.submit(() -> get(http, origin, cookies, summary, "/expedientes", 401));
            try {
                assertThat(waiting.entered().await(10, TimeUnit.SECONDS)).isTrue();
                change.run();
            } finally { waiting.release().countDown(); }
            assertThat(response.get(15, TimeUnit.SECONDS).has("items")).isFalse();
        } finally { gate = null; }
        get(http, origin, cookies, summary, "", 401);
    }

    private static boolean capability(HttpClient http, URI origin, Map<String,String> cookies) throws Exception {
        return JSON.readTree(send(http, origin, "/api/auth/me", cookies, null, null).body()).path("historicalExcel").asBoolean();
    }

    private static AuthorizedFile file(byte[] bytes) throws Exception {
        return new AuthorizedFile(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), "Resumen",
                List.of(new Mapping("Alfa", 901, "A"), new Mapping("Beta", 902, "B"),
                        new Mapping("Ambigua", 901, "A"), new Mapping("Ambigua", 902, "B")));
    }

    private static byte[] book(int variant) throws Exception {
        return HistoricalPreviewHttpTests.book(false, wb -> {
            var summary = wb.getSheetAt(0);
            for (int n = 1; n <= 2; n++) {
                String branch = n == 1 ? "Alfa" : "Beta";
                summary.getRow(n).getCell(2).setCellValue(branch);
                var sheet = wb.getSheetAt(n);
                sheet.shiftRows(0, 1, 2);
                sheet.createRow(0).createCell(0).setCellValue("Sucursal");
                sheet.createRow(1).createCell(0).setCellValue(branch);
                summary.getRow(n).getCell(3).setCellFormula("'Ficha " + n + "'!B4");
            }
            for (int n = 3; n <= 4; n++) {
                var row = summary.createRow(n);
                row.createCell(0).setCellValue("00" + n);
                row.createCell(2).setCellValue(n == 3 ? "Ambigua" : "Sin mapping");
            }
            var orphan = wb.createSheet("Ficha sin alcance");
            var header = orphan.createRow(0);
            header.createCell(0).setCellValue("Fecha");
            header.createCell(1).setCellValue("Gestiones");
            var row = orphan.createRow(1);
            row.createCell(0).setCellValue("2020-09-06");
            row.createCell(1).setCellValue("Actuación huérfana sintética");
            if (variant != 0) {
                summary.getRow(2).getCell(3).setCellFormula("'Ficha 1'!B4");
                summary.getRow(2).getCell(4).setCellValue("Otra persona sintética");
                wb.getSheetAt(2).getRow(3).getCell(1).setCellValue("Otra actuación sintética");
            }
            if (variant == 2) wb.getProperties().getCoreProperties().setTitle("Versión sintética sin autorización");
        });
    }

    private static Map<String,String> login(HttpClient http, URI origin, String name) throws Exception {
        var cookies = new LinkedHashMap<String,String>();
        remember(send(http, origin, "/api/auth/csrf", cookies, null, null), cookies);
        var reply = send(http, origin, "/api/auth/login", cookies, "application/json", JSON.writeValueAsBytes(Map.of(
                "correo", name + "@example.test", "contrasena", System.getenv("FFDL_IMPORTACIONES5F_USER_PASSWORD"))));
        assertThat(reply.statusCode()).isEqualTo(200);
        remember(reply, cookies);
        return cookies;
    }

    private static JsonNode upload(HttpClient http, URI origin, Map<String,String> cookies, byte[] bytes, int status) throws Exception {
        var content = new ByteArrayOutputStream();
        content.write("--lab\r\nContent-Disposition: form-data; name=\"file\"; filename=\"laboratorio.xlsx\"\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        content.write(bytes);
        content.write("\r\n--lab--\r\n".getBytes(StandardCharsets.UTF_8));
        var result = send(http, origin, PATH, cookies, "multipart/form-data; boundary=lab", content.toByteArray());
        assertThat(result.statusCode()).as(result.body()).isEqualTo(status);
        return JSON.readTree(result.body());
    }

    private static JsonNode get(HttpClient http, URI origin, Map<String,String> cookies, JsonNode summary,
            String suffix, int status) throws Exception {
        var result = send(http, origin, PATH + "/" + summary.path("id").asString() + suffix, cookies, null, null);
        assertThat(result.statusCode()).isEqualTo(status);
        assertThat(result.headers().firstValue("Cache-Control")).contains("no-store");
        return JSON.readTree(result.body());
    }
}
