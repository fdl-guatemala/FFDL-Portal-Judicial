package com.ffdl.webjudicial.historico;

import static com.ffdl.webjudicial.historico.HistoricalPreviewPostgresTests.remember;
import static com.ffdl.webjudicial.historico.HistoricalPreviewPostgresTests.send;
import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.WebjudicialApplication;
import com.ffdl.webjudicial.historico.controller.HistoricalPreviewController;
import com.ffdl.webjudicial.historico.service.HistoricalBranchScope.*;
import com.ffdl.webjudicial.historico.service.HistoricalDecisionContinuity;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs;
import com.ffdl.webjudicial.support.IsolatedPostgresInitializer;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "FFDL_IMPORTACIONES7A_TEST", matches = "true")
class HistoricalDecisionRegistryPostgresTests {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PATH = HistoricalPreviewController.PATH;
    @TempDir Path temporary;

    @Test
    void registraSoloConEvidenciaAlcanceYAuditoriaEnPostgres17Desechable() throws Exception {
        String base = "importaciones7a_" + UUID.randomUUID().toString().substring(24);
        String password = UUID.randomUUID().toString();
        try (var pg = new PostgreSQLContainer("postgres:17-alpine").withDatabaseName(base)
                .withUsername("fixture7a").withPassword(password).withReuse(false)
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig().withPortBindings(
                        new PortBinding(Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(5432))))) {
            boolean medir = Boolean.getBoolean("at6.h2b.medicion");
            if (medir) pg.withCommand("postgres", "-c", "shared_preload_libraries=pg_stat_statements");
            pg.start();
            assertThat(pg.getHost()).isIn("localhost", "127.0.0.1");
            assertThat(pg.getMappedPort(5432)).isNotIn(5432, 5433);
            assertThat(pg.getContainerInfo().getNetworkSettings().getPorts().getBindings().get(ExposedPort.tcp(5432)))
                    .allSatisfy(binding -> assertThat(binding.getHostIp()).isEqualTo("127.0.0.1"));
            String jdbc = "jdbc:postgresql://127.0.0.1:" + pg.getMappedPort(5432) + "/" + base;
            var fixture = new JdbcTemplate(source(jdbc, pg.getUsername(), password));
            assertThat(fixture.queryForObject("select current_database() || ':' || (current_setting('server_version_num')::int / 10000)",
                    String.class)).isEqualTo(base + ":17");
            if (medir) fixture.execute("create extension pg_stat_statements");
            setup(pg, fixture, password);
            String judicial = dump(pg, base);
            var generation = temporary.resolve("generation.txt");
            String anchored = fixture.queryForObject("select datname || '|' || oid || '|' from pg_database where datname=current_database()", String.class)
                    + UUID.randomUUID();
            Files.writeString(generation, anchored);
            boolean migrationLab = "true".equals(System.getenv("FFDL_IMPORTACIONES7B_TEST"));
            if (migrationLab) setupMigration(pg, fixture, anchored.substring(anchored.lastIndexOf('|') + 1));
            boolean resolutionLab = migrationLab && "true".equals(System.getenv("FFDL_IMPORTACIONES7E_TEST"));
            if (resolutionLab) setupResolution(pg, fixture);
            boolean partiesLab = migrationLab && "true".equals(System.getenv("FFDL_IMPORTACIONES7F_TEST"));
            if (partiesLab) setupParties(pg, fixture);
            var pendingKey = temporary.resolve("pending-key.txt");
            byte[] keyBytes = new byte[32];
            new java.security.SecureRandom().nextBytes(keyBytes);
            Files.writeString(pendingKey, Base64.getEncoder().encodeToString(keyBytes));
            byte[] workbook = book(migrationLab, partiesLab);
            var mappings = List.of(new Mapping("Alfa", 901, "A"), new Mapping("Beta", 902, "B"));
            String sha = digest(workbook);
            var files = new ArrayList<AuthorizedFile>();
            var initialScope = migrationLab ? new MigrationScope(origins(sha, "case", 1,
                    partiesLab ? new int[]{2, 3, 4} : new int[]{2, 3}),
                    List.of(origin(sha, "action", 2, 3), origin(sha, "action", 2, 4),
                            origin(sha, "action", 3, 2), origin(sha, "action", 4, 4)),
                    origins(sha, "action", 2, 2), partiesLab ? 6 : 2, partiesLab ? 2 : 0, partiesLab) : null;
            files.add(new AuthorizedFile(sha, "Resumen", mappings, initialScope));
            byte[] variant = migrationLab && !partiesLab ? book(true, false, "Variante sintética") : null;
            if (variant != null) {
                String variantSha = digest(variant);
                files.add(new AuthorizedFile(variantSha, "Resumen", mappings,
                        new MigrationScope(origins(variantSha, "case", 1, 5), List.of(), List.of(), 1, 0, false)));
            }
            var manifest = new Manifest(files);
            try (var context = openLab(jdbc, password, generation, pendingKey, manifest, migrationLab, resolutionLab);
                 var http = HttpClient.newHttpClient()) {
                var server = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) context).getWebServer().getPort());
                var admin = actor(http, server, "admin", password, workbook);
                var assistant = actor(http, server, "asistente", password, workbook);
                var lawyer = actor(http, server, "asesor", password, workbook);
                var beta = actor(http, server, "beta", password, workbook);
                if (partiesLab)
                    exerciseParties(fixture, password, http, server, admin, assistant, workbook);
                else if (migrationLab)
                    exerciseMigration(pg, fixture, jdbc, password, base, generation, anchored, pendingKey,
                            http, server, admin, assistant, beta, workbook, variant);
                else exercise(pg, fixture, jdbc, password, base, generation, anchored, http, server, admin, assistant, lawyer, beta);
                if (resolutionLab) exerciseResolution(fixture, http, server, admin, assistant, beta);
            }
            if (!migrationLab) assertThat(dump(pg, base)).isEqualTo(judicial);
        }
    }

    private ConfigurableApplicationContext openLab(String jdbc, String password, Path generation, Path pendingKey,
            Manifest manifest, boolean migrationLab, boolean resolutionLab) throws Exception {
        var config = Path.of(WebjudicialApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .resolve("application.properties").toUri();
        var app = new SpringApplicationBuilder(WebjudicialApplication.class).registerShutdownHook(false).build();
        app.setInitializers(app.getInitializers().stream().filter(item -> !(item instanceof IsolatedPostgresInitializer)).toList());
        return app.run("--spring.config.location=" + config, "--server.address=127.0.0.1", "--server.port=0",
                "--spring.datasource.url=" + jdbc, "--spring.datasource.username=historical7a_app",
                "--spring.datasource.password=" + password, "--spring.sql.init.mode=never", "--spring.flyway.enabled=false",
                "--spring.jpa.hibernate.ddl-auto=validate", "--app.security.bootstrap.enabled=false", "--app.dev.seed.enabled=false",
                "--spring.devtools.restart.enabled=false", "--spring.profiles.active=historical-decisions-lab",
                "--historico.preview.branch-scope.enabled=true", "--historico.preview.catalog-comparison.enabled=true",
                "--historico.decisions.enabled=true", "--historico.decisions.generation-file=" + generation,
                "--historico.migration.lab-enabled=" + migrationLab,
                "--historico.migration.pending-resolution-lab-enabled=" + resolutionLab,
                "--historico.migration.pending-key-file=" + pendingKey,
                "--historico.preview.branch-scope.manifest=" + JSON.writeValueAsString(manifest),
                "--app.security.session.local-http=false", "--server.servlet.session.cookie.name=__Host-FFDL-SESSION",
                "--server.servlet.session.cookie.secure=true", "--app.documentos.storage-path=" + temporary.resolve("documentos"));
    }

    private record Actor(Map<String, String> cookies, String path) {}

    private static String digest(byte[] workbook) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(workbook));
    }

    private static String origin(String sha, String kind, int sheet, int row) {
        return HistoricalPlanningInputs.hash(sha + ":" + kind + ":" + sheet + ":" + row);
    }

    private static List<String> origins(String sha, String kind, int sheet, int... rows) {
        return Arrays.stream(rows).mapToObj(row -> origin(sha, kind, sheet, row)).toList();
    }

    @Test
    void planH2bBloqueaCorrelativoConFormatoFechaAunqueEsteLibreYDentroDeM3() throws Exception {
        String base = "importaciones7a_" + UUID.randomUUID().toString().substring(24);
        String password = UUID.randomUUID().toString();
        try (var pg = new PostgreSQLContainer("postgres:17-alpine").withDatabaseName(base)
                .withUsername("fixture7a").withPassword(password).withReuse(false)
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig().withPortBindings(
                        new PortBinding(Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(5432))))) {
            pg.start();
            assertThat(pg.getMappedPort(5432)).isNotIn(5432, 5433);
            String jdbc = "jdbc:postgresql://127.0.0.1:" + pg.getMappedPort(5432) + "/" + base;
            var fixture = new JdbcTemplate(source(jdbc, pg.getUsername(), password));
            assertThat(fixture.queryForObject("select current_database()", String.class)).isEqualTo(base);
            install(pg, Path.of("../database/schema.sql"));
            install(pg, Path.of("../database/data.sql"));
            setupRegistry(pg, fixture, password, false);
            String generationId = UUID.randomUUID().toString();
            var generation = temporary.resolve("generation.txt");
            Files.writeString(generation, fixture.queryForObject(
                    "select datname || '|' || oid || '|' from pg_database where datname=current_database()", String.class) + generationId);
            setupMigration(pg, fixture, generationId);
            var pendingKey = temporary.resolve("pending-key.txt");
            byte[] key = new byte[32];
            new java.security.SecureRandom().nextBytes(key);
            Files.writeString(pendingKey, Base64.getEncoder().encodeToString(key));
            byte[] workbook;
            try (var book = new XSSFWorkbook(new ByteArrayInputStream(book(true, false)));
                 var output = new ByteArrayOutputStream()) {
                var summary = book.getSheetAt(0);
                summary.getRow(0).removeCell(summary.getRow(0).getCell(5));
                var dated = book.createCellStyle();
                dated.setDataFormat((short) 14);
                var correlation = summary.getRow(1).getCell(0);
                correlation.setCellValue(101);
                correlation.getCTCell().setV("101");
                correlation.setCellStyle(dated);
                book.write(output);
                workbook = output.toByteArray();
            }
            var manifest = new Manifest(List.of(new AuthorizedFile(
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(workbook)), "Resumen",
                    List.of(new Mapping("Alfa", 901, "A"), new Mapping("Beta", 902, "B")))));
            try (var context = openLab(jdbc, password, generation, pendingKey, manifest, true, false);
                 var http = HttpClient.newHttpClient()) {
                var server = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) context).getWebServer().getPort());
                var units = migrationPlan(http, server, actor(http, server, "admin", password, workbook)).path("units");
                assertThat(units.get(0).path("status").asString()).isEqualTo("BLOCKED");
                assertThat(units.get(0).path("blockers").valueStream().map(JsonNode::asString))
                        .containsExactlyInAnyOrder("CORRELATIVE_UNVERIFIED", "CORRELATIVE_DATE_FORMAT");
                assertThat(units.get(1).path("status").asString()).isEqualTo("READY");
                assertThat(count(fixture, "public.casos")).isOne();
                assertThat(count(fixture, "historico7b.caso_importado")).isZero();
            }
        }
    }

    private record CatalogCell(int row, int column, String catalog, String literal, String destination, boolean explicit) {}

    @Test
    void conciliaLas92CeldasConElRegistroYElMotorEnEsquemaConsolidado() throws Exception {
        var cells = catalogCells();
        assertThat(cells).hasSize(92);
        assertThat(cells.stream().filter(CatalogCell::explicit)).hasSize(23);
        String base = "importaciones7a_" + UUID.randomUUID().toString().substring(24);
        String password = UUID.randomUUID().toString();
        try (var pg = new PostgreSQLContainer("postgres:17-alpine").withDatabaseName(base)
                .withUsername("fixture7a").withPassword(password).withReuse(false)
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig().withPortBindings(
                        new PortBinding(Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(5432))))) {
            pg.start();
            assertThat(pg.getMappedPort(5432)).isNotIn(5432, 5433);
            String jdbc = "jdbc:postgresql://127.0.0.1:" + pg.getMappedPort(5432) + "/" + base;
            var fixture = new JdbcTemplate(source(jdbc, pg.getUsername(), password));
            assertThat(fixture.queryForObject("select current_database()", String.class)).isEqualTo(base);
            install(pg, Path.of("../database/schema.sql"));
            install(pg, Path.of("../database/data.sql"));
            setupRegistry(pg, fixture, password, false);
            var ids = new HashMap<List<String>, Integer>();
            for (var cell : cells) {
                assertThat(cell.catalog()).isIn("juzgados", "oficiales", "tipos_garantia", "tipos_juicio");
                ids.computeIfAbsent(List.of(cell.catalog(), cell.destination()), key -> fixture.queryForObject(
                        "insert into public." + cell.catalog() + "(nombre) values (?) returning id", Integer.class, cell.destination()));
            }
            assertThat(ids).hasSize(19);
            String generationId = UUID.randomUUID().toString();
            var generation = temporary.resolve("generation.txt");
            Files.writeString(generation, fixture.queryForObject(
                    "select datname || '|' || oid || '|' from pg_database where datname=current_database()", String.class) + generationId);
            setupMigration(pg, fixture, generationId);
            var pendingKey = temporary.resolve("pending-key.txt");
            byte[] key = new byte[32];
            new java.security.SecureRandom().nextBytes(key);
            Files.writeString(pendingKey, Base64.getEncoder().encodeToString(key));
            byte[] book = catalogBook(cells);
            String sha = digest(book);
            var caseOrigins = cells.stream().map(CatalogCell::row).distinct().map(row -> origin(sha, "case", 1, row)).toList();
            var manifest = new Manifest(List.of(new AuthorizedFile(
                    sha, "Resumen", List.of(new Mapping("Alfa", 901, "A")),
                    new MigrationScope(caseOrigins, List.of(), List.of(), 23, 0, false))));
            String evidence = HistoricalPlanningInputs.hash("acreditacion sintetica de los destinos");
            try (var context = openLab(jdbc, password, generation, pendingKey, manifest, true, false);
                 var http = HttpClient.newHttpClient()) {
                var server = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) context).getWebServer().getPort());
                var sample = cells.stream().filter(CatalogCell::explicit).findFirst().orElseThrow();
                int sampleId = ids.get(List.of("juzgados", sample.destination()));
                int variant = fixture.queryForObject("insert into public.juzgados(nombre) values (?) returning id",
                        Integer.class, sample.destination().toUpperCase(Locale.ROOT));
                var ambiguous = actor(http, server, "admin", password, book);
                int ambiguousGroup = get(http, server, ambiguous, "?size=100").path("items").valueStream()
                        .filter(item -> item.path("original").asString().equals(sample.literal()))
                        .findFirst().orElseThrow().path("number").asInt();
                var ambiguousDetail = get(http, server, ambiguous, "/" + ambiguousGroup);
                post(http, server, ambiguous, ambiguousGroup,
                        explicitProposal(ambiguousDetail, sampleId, sample.destination(), evidence), 409);
                fixture.update("delete from public.juzgados where id=?", variant);
                var admin = actor(http, server, "admin", password, book);
                var assistant = actor(http, server, "asistente", password, book);
                verifyM3(fixture, http, server, admin, assistant);
                int validated = 0;
                var before = migrationPlan(http, server, admin);
                assertThat(before.path("units").valueStream().map(row -> row.path("status").asString()))
                        .hasSize(23).containsOnly("BLOCKED");
                boolean testedRejections = false;
                boolean testedContradiction = false;
                var explicitGroups = new TreeMap<Integer, Integer>();
                for (var group : get(http, server, admin, "?size=100").path("items").values()) {
                    int number = group.path("number").asInt();
                    String catalog = group.path("catalog").asString();
                    var detail = get(http, server, admin, "/" + number);
                    var occurrences = detail.path("cells").valueStream().toList();
                    var expected = occurrences.stream().map(occurrence -> cells.stream().filter(cell ->
                            cell.row() == occurrence.path("origin").path("row").asInt() &&
                            cell.column() == occurrence.path("origin").path("column").asInt() && cell.catalog().equals(catalog))
                            .findFirst().orElseThrow()).toList();
                    var first = expected.getFirst();
                    assertThat(expected).allSatisfy(cell -> {
                        assertThat(cell.literal()).isEqualTo(group.path("original").asString());
                        assertThat(cell.destination()).isEqualTo(first.destination());
                    });
                    int id = ids.get(List.of(catalog, first.destination()));
                    var proposal = first.explicit() ? explicitProposal(detail, id, first.destination(), evidence)
                            : command("PROPOSE", null, detail);
                    if (first.explicit()) {
                        explicitGroups.put(number, id);
                        assertThat(detail.path("selectableDestinationId").isNull()).isTrue();
                        if (!testedRejections) {
                            post(http, server, assistant, number, proposal, 403);
                            var invalid = new LinkedHashMap<>(proposal);
                            invalid.remove("equivalence");
                            post(http, server, admin, number, invalid, 409);
                            invalid.put("destinationId", Integer.MAX_VALUE);
                            invalid.put("equivalence", proposal.get("equivalence"));
                            post(http, server, admin, number, invalid, 409);
                            invalid.put("destinationId", id);
                            invalid.put("equivalence", Map.of("destinationName", "otro catálogo", "evidenceSha256", evidence));
                            post(http, server, admin, number, invalid, 409);
                        }
                        if (!testedContradiction && occurrences.size() > 1) {
                            var partial = new LinkedHashMap<>(proposal);
                            var firstCell = List.of(occurrences.get(0).path("cellId").asString());
                            partial.put("requestId", UUID.randomUUID());
                            partial.put("cellIds", firstCell);
                            var draft = post(http, server, admin, number, partial, 200);
                            var competing = cells.stream().filter(cell -> cell.explicit() && !cell.destination().equals(first.destination()))
                                    .findFirst().orElseThrow();
                            var other = explicitProposal(detail, ids.get(List.of(catalog, competing.destination())),
                                    competing.destination(), evidence);
                            other.put("cellIds", List.of(occurrences.get(1).path("cellId").asString()));
                            post(http, server, admin, number, other, 409);
                            var reject = command("REJECT", draft, detail);
                            reject.put("destinationId", id);
                            reject.put("cellIds", firstCell);
                            post(http, server, admin, number, reject, 200);
                            testedContradiction = true;
                        }
                    } else assertThat(detail.path("selectableDestinationId").asInt()).isEqualTo(id);
                    var proposed = post(http, server, admin, number, proposal, 200);
                    assertThat(post(http, server, admin, number, proposal, 200)).isEqualTo(proposed);
                    var approval = command("APPROVE", proposed, detail);
                    approval.put("destinationId", id);
                    approval.put("cellIds", proposal.get("cellIds"));
                    if (first.explicit() && !testedRejections) {
                        post(http, server, assistant, number, approval, 403);
                        var competing = new LinkedHashMap<>(proposal);
                        competing.put("requestId", UUID.randomUUID());
                        post(http, server, admin, number, competing, 409);
                        testedRejections = true;
                    }
                    post(http, server, admin, number, approval, 200);
                    var history = get(http, server, admin, "/" + number + "/decisiones").get(0);
                    assertThat(history.path("applicable").asBoolean()).isTrue();
                    if (first.explicit()) assertThat(history.path("events").get(0).path("reason").asString()).contains(evidence);
                    validated += expected.size();
                }
                assertThat(testedRejections).isTrue();
                assertThat(testedContradiction).isTrue();
                assertThat(validated).isEqualTo(92);
                var ready = migrationPlan(http, server, admin);
                assertThat(ready.path("units").size()).isEqualTo(23);
                assertThat(ready.path("actionsToPreserve").asInt()).isZero();
                assertThat(ready.path("partiesToImport").asInt()).isEqualTo(23);
                assertThat(ready.path("blockers").isEmpty()).isTrue();
                for (var unit : ready.path("units").values()) {
                    int row = unit.path("source").path("row").asInt();
                    assertThat(unit.path("status").asString()).as(unit.toString()).isEqualTo("READY");
                    for (var cell : cells.stream().filter(value -> value.row() == row).toList())
                        assertThat(unit.path("destinations").path(cell.catalog()).asInt())
                                .isEqualTo(ids.get(List.of(cell.catalog(), cell.destination())));
                }
                fixture.update("""
                        insert into historico7b.permiso(actor_id,generacion,vigente)
                        select u.id,g.valor,true from public.usuarios u cross join historico7b.generacion g
                        where u.correo='admin@example.test'
                        """);
                var unscoped = actor(http, server, "admin", password, book(false, false));
                var unscopedPlan = migrationPlan(http, server, unscoped);
                assertThat(unscopedPlan.path("blockers").valueStream().map(JsonNode::asString)).contains("MIGRATION_SCOPE_REQUIRED");
                assertThat(migrationPost(http, server, unscoped, migrationRequest(unscopedPlan), 409).path("code").asString())
                        .isEqualTo("MIGRATION_SCOPE_REQUIRED");
                var changed = new HashMap<>(migrationRequest(ready));
                changed.put("planId", "a".repeat(64));
                assertThat(migrationPost(http, server, admin, changed, 409).path("code").asString()).isEqualTo("MIGRATION_PLAN_CHANGED");
                fixture.update("insert into public.casos(sucursal_id,correlativo) values (901,?)", 100 + cells.getFirst().row());
                try {
                    assertThat(migrationPost(http, server, admin, migrationRequest(ready), 409).path("code").asString())
                            .isEqualTo("MIGRATION_SCOPE_MISMATCH");
                    assertThat(count(fixture, "historico7b.caso_importado")).isZero();
                } finally {
                    fixture.update("delete from public.casos where sucursal_id=901 and correlativo=?", 100 + cells.getFirst().row());
                }
                var request = migrationRequest(ready);
                var receipt = migrationPost(http, server, admin, request, 200);
                assertThat(migrationPost(http, server, admin, request, 200)).isEqualTo(receipt);
                assertThat(receipt.path("cases").size()).isEqualTo(23);
                assertThat(fixture.queryForObject("""
                        select count(*) from historico7a.celda c join historico7a.propuesta p on p.id=c.propuesta_id
                        where p.estado='APPROVED'
                        """, Integer.class)).isEqualTo(92);
                assertThat(count(fixture, "historico7b.caso_importado")).isEqualTo(23);
                assertThat(count(fixture, "public.casos")).isEqualTo(24);
                var fk = Map.of("juzgados", "juzgado_id", "oficiales", "oficial_id",
                        "tipos_garantia", "tipo_garantia_id", "tipos_juicio", "tipo_juicio_id");
                for (var cell : cells) {
                    assertThat(fixture.queryForObject("select " + fk.get(cell.catalog()) + " from public.casos where correlativo=?",
                            Integer.class, 100 + cell.row())).isEqualTo(ids.get(List.of(cell.catalog(), cell.destination())));
                }
                assertThat(fixture.queryForObject("""
                        select count(*) from public.auditoria a
                        cross join lateral jsonb_array_elements(a.valor_nuevo->'catalogos') caso
                        cross join lateral jsonb_array_elements(caso->'referencias') ref
                        join historico7a.propuesta p on p.referencia = (ref->>'decisión')::uuid
                          and p.destino = (ref->>'destinoId')::int and p.catalogo = ref->>'catalogo'
                        where a.accion='IMPORTAR_H2B'
                        """, Integer.class)).isEqualTo(92);
                var traced = JSON.readTree(fixture.queryForObject("""
                        select (valor_nuevo->'catalogos')::text from public.auditoria where accion='IMPORTAR_H2B'
                        """, String.class)).valueStream().flatMap(unit -> unit.path("referencias").valueStream()).toList();
                assertThat(traced).hasSize(92).allSatisfy(ref -> {
                    assertThat(ref.path("hoja").asInt()).isOne();
                    assertThat(cells).anyMatch(cell -> cell.row() == ref.path("fila").asInt() &&
                            cell.column() == ref.path("columna").asInt() && cell.catalog().equals(ref.path("catalogo").asString())
                            && cell.literal().equals(ref.path("literal").asString()));
                });
                var checked = explicitGroups.firstEntry();
                fixture.update("update public.juzgados set nombre=nombre || ' sustituido' where id=?", checked.getValue());
                assertThat(get(http, server, admin, "/" + checked.getKey() + "/decisiones").get(0)
                        .path("applicable").asBoolean()).isFalse();
            }
        }
    }

    private static Map<String, Object> explicitProposal(JsonNode detail, int id, String name, String evidence) {
        var proposal = command("PROPOSE", null, detail);
        proposal.put("destinationId", id);
        proposal.put("cellIds", detail.path("cells").valueStream().map(cell -> cell.path("cellId").asString()).toList());
        proposal.put("equivalence", Map.of("destinationName", name, "evidenceSha256", evidence));
        return proposal;
    }

    private static List<CatalogCell> catalogCells() throws Exception {
        String input = System.getProperty("h2b.catalog.cells");
        if (input != null) return JSON.readValue(Files.readString(Path.of(input)), new TypeReference<List<CatalogCell>>() {});
        var cells = new ArrayList<CatalogCell>();
        for (int index = 0; index < 23; index++) {
            int row = index + 2;
            String ordinal = " " + (index % 10 + 1);
            cells.add(new CatalogCell(row, 5, "juzgados", "Juzgado histórico" + ordinal, "Juzgado acreditado" + ordinal, true));
            for (var catalog : List.of("oficiales", "tipos_garantia", "tipos_juicio")) {
                int limit = catalog.equals("oficiales") ? 4 : catalog.equals("tipos_garantia") ? 2 : 3;
                int column = catalog.equals("oficiales") ? 7 : catalog.equals("tipos_garantia") ? 4 : 9;
                String destination = "Destino " + (index % limit + 1);
                cells.add(new CatalogCell(row, column, catalog, destination.toUpperCase(Locale.ROOT), destination, false));
            }
        }
        return cells;
    }

    private static byte[] catalogBook(List<CatalogCell> cells) throws Exception {
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Resumen");
            var header = sheet.createRow(0);
            var labels = List.of("Correlativo", "No. de expediente", "Sucursal", "Tipo de garantía", "Juzgado",
                    "Última gestión", "Oficial", "Demandados", "Tipo de juicio", "Capital", "Gastos Adminitrativos",
                    "Mora", "Gastos de Cobranza", "Costas Procesales", "Edictos", "Tota a Cobrar", "No. de Proceso",
                    "Demanda Presentada", "Con Lugar", "Oficios Entregados por Juzgado", "Oficios de Bancos Presentado",
                    "Oficio de Salario Presentado", "Desistido");
            for (int column = 0; column < labels.size(); column++) header.createCell(column).setCellValue(labels.get(column));
            for (int source : cells.stream().map(CatalogCell::row).distinct().sorted().toList()) {
                var row = sheet.createRow(source - 1);
                row.createCell(0).setCellValue(Integer.toString(100 + source));
                row.createCell(1).setCellValue("SINT-CAT-" + source);
                row.createCell(2).setCellValue("Alfa");
                row.createCell(7).setCellValue("Persona Sintética " + String.format("%c%c", 'A' + source / 26, 'A' + source % 26));
                for (var cell : cells.stream().filter(value -> value.row() == source).toList())
                    row.createCell(cell.column() - 1).setCellValue(cell.literal());
                int[] amounts = {100, 10, 5, 4, 3, 2, 124};
                for (int i = 0; i < amounts.length; i++) row.createCell(i + 9).setCellValue(amounts[i]);
                row.createCell(16).setCellValue("PRO-SINT-" + source);
                for (int column = 17; column <= 22; column++) row.createCell(column).setCellValue(column == 17);
            }
            var outside = sheet.createRow(140);
            outside.createCell(0).setCellValue("240");
            outside.createCell(1).setCellValue("SINT-EXCLUIDO");
            outside.createCell(2).setCellValue("Alfa");
            outside.createCell(7).setCellValue("Persona fuera del lote");
            var action = book.createSheet("Ficha sintética extra");
            action.createRow(0).createCell(0).setCellValue("Fecha");
            action.getRow(0).createCell(1).setCellValue("Gestiones");
            action.createRow(1).createCell(0).setCellValue("2020-11-20");
            action.getRow(1).createCell(1).setCellValue("Actuación fuera del lote");
            sheet.getRow(cells.getFirst().row() - 1).createCell(5).setCellFormula("'Ficha sintética extra'!B2");
            book.write(out);
            return out.toByteArray();
        }
    }

    private static void verifyM3(JdbcTemplate fixture, HttpClient http, URI server, Actor admin, Actor assistant) throws Exception {
        fixture.execute("grant insert(sucursal_id,siguiente), update(siguiente) on public.correlativos_sucursal to historical7a_app");
        fixture.update("delete from public.correlativos_sucursal where sucursal_id=902");
        assertThat(m3(http, server, assistant, 351, 352).statusCode()).isEqualTo(403);
        assertThat(m3(http, server, admin, 351, 352).statusCode()).isEqualTo(200);
        assertThat(m3(http, server, admin, 351, 353).statusCode()).isEqualTo(409);
        assertThat(fixture.queryForObject("select has_table_privilege('historical7a_app','public.auditoria','UPDATE,DELETE')", Boolean.class))
                .isFalse();
        assertThat(fixture.queryForObject("select valor_nuevo->>'siguiente' from public.auditoria where accion='CONFIG_CORRELATIVO'",
                String.class)).isEqualTo("352");
        fixture.execute("alter table public.auditoria add constraint synthetic_m3_failure check (valor_nuevo->>'siguiente' <> '353')");
        try {
            assertThat(m3(http, server, admin, 352, 353).statusCode()).isEqualTo(500);
            assertThat(fixture.queryForObject("select siguiente from public.correlativos_sucursal where sucursal_id=902", Long.class))
                    .isEqualTo(352);
        } finally { fixture.execute("alter table public.auditoria drop constraint synthetic_m3_failure"); }
    }

    private static java.net.http.HttpResponse<String> m3(HttpClient http, URI server, Actor actor, int before, int next) throws Exception {
        var request = java.net.http.HttpRequest.newBuilder(server.resolve("/api/sucursales/902/correlativo"))
                .header("X-FFDL-Context", "0").header("X-XSRF-TOKEN", actor.cookies().get("__Host-XSRF-TOKEN"))
                .header("Cookie", actor.cookies().entrySet().stream().map(c -> c.getKey() + "=" + c.getValue())
                        .collect(java.util.stream.Collectors.joining("; ")))
                .header("Content-Type", "application/json")
                .PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(Map.of("anterior", before, "siguiente", next))));
        return http.send(request.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
    }

    private void exercise(PostgreSQLContainer pg, JdbcTemplate fixture, String jdbc, String password, String base,
                          Path generation, String anchored, HttpClient http, URI server, Actor admin,
                          Actor assistant, Actor lawyer, Actor beta) throws Exception {
        var details = get(http, server, assistant, "/1");
        assertThat(details.path("decisionRegistry").asBoolean()).isTrue();
        assertThat(details.path("cells").size()).isEqualTo(2);
        var proposal = command("PROPOSE", null, details);
        var noCsrf = new LinkedHashMap<>(assistant.cookies());
        noCsrf.remove("__Host-XSRF-TOKEN");
        post(http, server, new Actor(noCsrf, assistant.path()), 1, proposal, 403);
        var invalid = new LinkedHashMap<>(proposal);
        invalid.put("reason", " ");
        post(http, server, assistant, 1, invalid, 400);
        invalid = new LinkedHashMap<>(proposal);
        invalid.put("cellIds", List.of("199:juzgados"));
        post(http, server, assistant, 1, invalid, 404);

        var draft = post(http, server, assistant, 1, proposal, 200);
        assertThat(draft.path("state").asString()).isEqualTo("PROPOSED");
        assertThat(post(http, server, assistant, 1, proposal, 200)).isEqualTo(draft);
        post(http, server, admin, 1, command("PROPOSE", null, get(http, server, admin, "/1")), 409);
        assertThat(get(http, server, admin, "/1/decisiones").size()).isOne();
        assertThat(get(http, server, beta, "/1/decisiones").size()).isZero();
        assertThat(get(http, server, beta, "/1/decisiones?page=1").size()).isZero();
        post(http, server, beta, 1, command("APPROVE", draft, get(http, server, beta, "/1")), 404);

        var approval = command("APPROVE", draft, details);
        try {
            fixture.execute("alter table public.auditoria add constraint synthetic_failure check(accion <> 'APPROVED')");
            post(http, server, assistant, 1, approval, 503);
            assertThat(fixture.queryForObject("select estado from historico7a.propuesta", String.class)).isEqualTo("PROPOSED");
            assertThat(fixture.queryForObject("select count(*) from historico7a.evento", Integer.class)).isOne();
        } finally { fixture.execute("alter table public.auditoria drop constraint synthetic_failure"); }

        var otherApproval = command("APPROVE", draft, get(http, server, lawyer, "/1"));
        try (var executors = Executors.newFixedThreadPool(2)) {
            var first = executors.submit(() -> submit(http, server, assistant, 1, approval));
            var second = executors.submit(() -> submit(http, server, lawyer, 1, otherApproval));
            assertThat(List.of(first.get(15, TimeUnit.SECONDS).statusCode(), second.get(15, TimeUnit.SECONDS).statusCode()))
                    .containsExactlyInAnyOrder(200, 409);
        }
        var approved = get(http, server, assistant, "/1/decisiones").get(0);
        assertThat(approved.path("events").size()).isEqualTo(2);
        assertThat(approved.path("applicable").asBoolean()).isTrue();
        assertThat(fixture.queryForObject("select count(*) from public.auditoria where accion='APPROVED'", Integer.class)).isOne();

        String restored = "importaciones7a_" + UUID.randomUUID().toString().substring(24);
        docker(pg, "pg_dump", "-U", pg.getUsername(), "-Fc", "-f", "/tmp/i7a.dump", base);
        docker(pg, "createdb", "-U", pg.getUsername(), restored);
        docker(pg, "pg_restore", "-U", pg.getUsername(), "--exit-on-error", "-d", restored, "/tmp/i7a.dump");
        var restoredSource = source(jdbc.substring(0, jdbc.lastIndexOf('/') + 1) + restored, "historical7a_app", password);
        var restoredContinuity = new HistoricalDecisionContinuity(restoredSource, generation.toString());
        assertThat(restoredContinuity.laboratory()).isTrue();
        assertThat(restoredContinuity.stamp()).isNull();
        assertThat(new JdbcTemplate(restoredSource).queryForObject("select estado from historico7a.propuesta", String.class)).isEqualTo("APPROVED");

        Files.delete(generation);
        assertThat(get(http, server, assistant, "/1/decisiones").get(0).path("applicable").asBoolean()).isFalse();
        assertThat(post(http, server, assistant, 1, command("REVOKE", approved, details), 200)
                .path("state").asString()).isEqualTo("REVOKED");
        Files.writeString(generation, anchored);
        var secondDraft = post(http, server, assistant, 1, command("PROPOSE", null, details), 200);
        assertThat(post(http, server, assistant, 1, command("REJECT", secondDraft, details), 200)
                .path("state").asString()).isEqualTo("REJECTED");

        var secondDetails = get(http, server, assistant, "/2");
        var pending = post(http, server, assistant, 2, command("PROPOSE", null, secondDetails), 200);
        fixture.update("update public.juzgados set nombre='Nombre temporal' where id=5");
        fixture.update("update public.juzgados set nombre='Juzgado Alfa' where id=5");
        post(http, server, assistant, 2, command("APPROVE", pending, secondDetails), 409);
        try {
            fixture.update("update public.usuarios set activo=false where correo='asistente@example.test'");
            post(http, server, assistant, 2, command("REJECT", pending, secondDetails), 401);
        } finally { fixture.update("update public.usuarios set activo=true where correo='asistente@example.test'"); }
        assertThat(fixture.queryForObject("select count(*) from historico7a.evento", Integer.class))
                .isEqualTo(fixture.queryForObject("select count(*) from public.auditoria where tabla='historico7a.propuesta'", Integer.class));
    }

    private void exerciseMigration(PostgreSQLContainer pg, JdbcTemplate fixture, String jdbc, String password, String base,
                                   Path generation, String anchored, Path pendingKey, HttpClient http, URI server,
                                   Actor admin, Actor assistant, Actor beta,
                                   byte[] workbook, byte[] variantBook) throws Exception {
        String migration = "/migracion-laboratorio";
        var forbidden = send(http, server, analysis(assistant) + migration, assistant.cookies(), null, null);
        assertThat(forbidden.statusCode()).isEqualTo(403);
        boolean medir = Boolean.getBoolean("at6.h2b.medicion");
        if (medir) fixture.execute("select pg_stat_statements_reset()");
        long inicio = System.nanoTime();
        var first = migrationPlan(http, server, admin);
        if (medir) {
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            long consultas = fixture.queryForObject("""
                    select coalesce(sum(calls),0) from pg_stat_statements
                    where query like 'select exists(select 1 from historico7b.caso_importado where origen=%'
                       or query like 'select exists(select 1 from public.casos where sucursal_id=%'
                       or query like 'select siguiente from public.correlativos_sucursal where sucursal_id=%'
                       or query like 'with candidatos(origen,sucursal,correlativo,expediente,proceso) as (%'
                    """, Long.class);
            System.out.printf("AT6 H2B unidades=%d consultas_identidad=%d ms=%d%n", first.path("units").size(), consultas, ms);
        }
        assertThat(first.path("units").get(0).path("blockers").valueStream().map(JsonNode::asString))
                .contains("CATALOG_APPROVAL_REQUIRED:juzgados");
        assertThat(first.path("exclusions").valueStream().map(item -> item.path("reason").asString()))
                .contains("ASSOCIATION_UNVERIFIED");
        var details = get(http, server, admin, "/1");
        var proposal = post(http, server, admin, 1, command("PROPOSE", null, details), 200);
        post(http, server, admin, 1, command("APPROVE", proposal, details), 200);
        var actions = JSON.readTree(send(http, server, analysis(admin) + "/actuaciones", admin.cookies(), null, null).body()).path("items");
        var action = actions.valueStream().filter(row -> row.path("caseNumber").asInt() == 1 &&
                row.path("status").asString().equals("ASSOCIATED")).findFirst().orElseThrow();
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(workbook));
        String key = HistoricalPlanningInputs.hash(sha + ":action:" + action.path("origin").path("sheet").asInt() +
                ":" + action.path("origin").path("row").asInt());
        fixture.update("""
                insert into historico7b.autoria(origen,autor_id,evidencia)
                select ?,id,? from public.usuarios where correo='asesor@example.test'
                """, key, HistoricalPlanningInputs.hash("evidencia-sintetica"));
        var ready = migrationPlan(http, server, admin);
        assertThat(ready.path("units").valueStream().map(row -> row.path("status").asString()))
                .as(ready.path("units").toString())
                .containsExactly("READY", "READY");
        assertThat(ready.path("units").get(0).path("actions").size()).isOne();
        assertThat(ready.path("actionsToImport").asInt()).isOne();
        assertThat(ready.path("actionsToPreserve").asInt()).isEqualTo(4);
        assertThat(ready.path("blockers").size()).isZero();
        var request = migrationRequest(ready);
        migrationPost(http, server, admin, request, 403);
        fixture.update("""
                insert into historico7b.permiso(actor_id,generacion,vigente)
                select u.id,g.valor,true from public.usuarios u cross join historico7b.generacion g
                where u.correo in ('admin@example.test','admin2@example.test')
                """);
        String savedKey = Files.readString(pendingKey);
        Files.delete(pendingKey);
        try {
            var blocked = migrationPlan(http, server, admin);
            assertThat(blocked.path("blockers").valueStream().map(JsonNode::asString))
                    .containsExactly("MIGRATION_PENDING_EVIDENCE_UNAVAILABLE");
            assertThat(migrationPost(http, server, admin, request, 409).path("code").asString())
                    .isEqualTo("MIGRATION_PENDING_EVIDENCE_UNAVAILABLE");
            assertThat(count(fixture, "public.casos")).isOne();
        } finally { Files.writeString(pendingKey, savedKey); }
        fixture.update("update public.correlativos_sucursal set siguiente=101 where sucursal_id=901");
        try {
            var sinReserva = migrationPlan(http, server, admin);
            assertThat(sinReserva.path("units").get(0).path("blockers").valueStream().map(JsonNode::asString))
                    .contains("CORRELATIVE_RESERVATION_REQUIRED");
            migrationPost(http, server, admin, request, 409);
        } finally {
            fixture.update("update public.correlativos_sucursal set siguiente=351 where sucursal_id=901");
        }
        fixture.update("insert into public.casos(sucursal_id,correlativo,no_expediente) values (901,101,'SINT-1')");
        try {
            var collision = migrationPlan(http, server, admin);
            assertThat(collision.path("units").get(0).path("blockers").valueStream().map(JsonNode::asString))
                    .contains("CORRELATIVE_CONFLICT", "CASE_IDENTIFIER_CONFLICT");
            migrationPost(http, server, admin, request, 409);
        } finally { fixture.update("delete from public.casos where correlativo=101 and no_expediente='SINT-1'"); }

        fixture.execute("alter table public.demandados add constraint synthetic_party_failure check(nombre <> 'Persona Beta')");
        try {
            var failed = migrationRequest(ready);
            assertThat(migrationPost(http, server, admin, failed, 503).path("code").asString())
                    .isEqualTo("MIGRATION_ROLLED_BACK");
            assertThat(migrationReceipt(http, server, admin, failed, 200).path("status").asString()).isEqualTo("FAILED");
            assertThat(count(fixture, "public.casos")).isOne();
            assertThat(count(fixture, "historico7b.caso_importado")).isZero();
        } finally { fixture.execute("alter table public.demandados drop constraint synthetic_party_failure"); }
        fixture.execute("alter table public.auditoria add constraint synthetic_import_failure check(accion <> 'IMPORTAR_H2B')");
        try {
            migrationPost(http, server, admin, migrationRequest(ready), 503);
            assertThat(count(fixture, "public.casos")).isOne();
            assertThat(count(fixture, "historico7b.actuacion_importada")).isZero();
            assertThat(count(fixture, "historico7b.actuacion_pendiente")).isZero();
        } finally { fixture.execute("alter table public.auditoria drop constraint synthetic_import_failure"); }
        fixture.execute("alter table historico7b.actuacion_pendiente add constraint synthetic_pending_failure check(motivo <> 'AUTHOR_UNKNOWN')");
        try {
            assertThat(migrationPost(http, server, admin, migrationRequest(ready), 503).path("code").asString())
                    .isEqualTo("MIGRATION_ROLLED_BACK");
            assertThat(count(fixture, "public.casos")).isOne();
            assertThat(count(fixture, "historico7b.actuacion_importada")).isZero();
            assertThat(count(fixture, "historico7b.actuacion_pendiente")).isZero();
            assertThat(fixture.queryForObject("select count(*) from public.auditoria where accion='IMPORTAR_H2B'", Integer.class)).isZero();
        } finally { fixture.execute("alter table historico7b.actuacion_pendiente drop constraint synthetic_pending_failure"); }
        fixture.execute("""
                create function historico7b.prueba_commit() returns trigger language plpgsql as
                $$ begin raise exception using errcode='23514', message='Fallo sintetico al confirmar'; end $$;
                create constraint trigger prueba_commit after insert on public.auditoria
                  deferrable initially deferred for each row when (new.accion='IMPORTAR_H2B')
                  execute function historico7b.prueba_commit();
                """);
        try {
            var unconfirmed = migrationRequest(ready);
            assertThat(migrationPost(http, server, admin, unconfirmed, 503).path("code").asString())
                    .isEqualTo("MIGRATION_RESULT_UNCONFIRMED");
            migrationReceipt(http, server, admin, unconfirmed, 404);
            assertThat(count(fixture, "historico7b.caso_importado")).isZero();
        } finally { fixture.execute("drop trigger prueba_commit on public.auditoria"); }

        fixture.execute("""
                create function historico7b.prueba_espera() returns trigger language plpgsql as
                $$ begin perform pg_sleep(1.3); return new; end $$;
                create trigger prueba_espera before insert on public.casos for each row execute function historico7b.prueba_espera();
                """);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var running = executor.submit(() -> migrationPost(http, server, admin, migrationRequest(ready), 409));
            assertWaiting(fixture);
            fixture.execute("""
                    set lock_timeout='100ms';
                    do $$ begin
                      begin
                        update historico7b.permiso set vigente=false;
                        raise exception 'Revocacion sin coordinacion';
                      exception when lock_not_available then null; end;
                      begin
                        update historico7b.generacion set abierta=false;
                        raise exception 'Cierre sin coordinacion';
                      exception when lock_not_available then null; end;
                      begin
                        update public.usuarios set activo=false where correo='admin@example.test';
                        raise exception 'Desactivacion sin coordinacion';
                      exception when lock_not_available then null; end;
                      begin
                        update public.juzgados set nombre='Cambio concurrente' where id=5;
                        raise exception 'Cambio de catalogo sin coordinacion';
                      exception when lock_not_available then null; end;
                    end $$;
                    """);
            Files.writeString(generation, anchored.substring(0, anchored.lastIndexOf('|') + 1) + UUID.randomUUID());
            assertThat(running.get(15, TimeUnit.SECONDS).path("code").asString()).isEqualTo("MIGRATION_CONTINUITY_CHANGED");
            assertThat(count(fixture, "historico7b.caso_importado")).isZero();
        } finally {
            Files.writeString(generation, anchored);
            fixture.execute("drop trigger prueba_espera on public.casos");
        }
        fixture.update("update historico7b.permiso set vigente=false");
        migrationPost(http, server, admin, migrationRequest(ready), 403);
        fixture.update("update historico7b.permiso set vigente=true");

        try (var blocker = fixture.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            try (var statement = blocker.createStatement()) {
                statement.execute("lock table public.casos in share row exclusive mode");
                assertThat(migrationPost(http, server, admin, migrationRequest(ready), 409).path("code").asString())
                        .isEqualTo("MIGRATION_CONFLICT");
            } finally { blocker.rollback(); }
        }

        var admin2 = actor(http, server, "admin2", password, workbook);
        var otherRequest = migrationRequest(migrationPlan(http, server, admin2));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> migrationSend(http, server, admin, request));
            var two = executor.submit(() -> migrationSend(http, server, admin2, otherRequest));
            var a = one.get(15, TimeUnit.SECONDS);
            var b = two.get(15, TimeUnit.SECONDS);
            assertThat(List.of(a.statusCode(), b.statusCode())).as(a.body() + b.body()).containsExactlyInAnyOrder(200, 409);
            Actor winner = a.statusCode() == 200 ? admin : admin2;
            var successful = a.statusCode() == 200 ? request : otherRequest;
            var receipt = JSON.readTree(a.statusCode() == 200 ? a.body() : b.body());
            assertThat(receipt.path("actionsImported").asInt()).isOne();
            assertThat(receipt.path("actionsPending").asInt()).isEqualTo(4);
            assertThat(migrationPost(http, server, winner, successful, 200)).isEqualTo(receipt);
            fixture.update("update historico7b.permiso set vigente=false");
            try {
                assertThat(migrationReceipt(http, server, winner, successful, 200)).isEqualTo(receipt);
                migrationReceipt(http, server, winner == admin ? admin2 : admin, successful, 404);
                migrationReceipt(http, server, assistant, successful, 403);
            } finally { fixture.update("update historico7b.permiso set vigente=true"); }
            Files.writeString(generation, anchored.substring(0, anchored.lastIndexOf('|') + 1) + UUID.randomUUID());
            try {
                assertThat(migrationReceipt(http, server, winner, successful, 409).path("code").asString())
                        .isEqualTo("MIGRATION_RECEIPT_CONTINUITY_UNVERIFIED");
            } finally { Files.writeString(generation, anchored); }
        }
        assertThat(count(fixture, "historico7b.caso_importado")).isEqualTo(2);
        verifyInitialFlags(fixture, 2, false);
        assertThat(count(fixture, "historico7b.demandado_importado")).isEqualTo(2);
        assertThat(count(fixture, "historico7b.actuacion_importada")).isOne();
        verifyPending(fixture, http, server, admin, assistant, beta, pendingKey, sha);
        assertThat(fixture.queryForObject("""
                select count(*) from historico7b.actuacion_importada h join public.actuaciones a on a.id=h.actuacion_id
                  join historico7b.caso_importado c on c.origen=h.caso_origen and c.caso_id=a.caso_id
                  join public.usuarios u on u.id=a.usuario_id where u.correo='asesor@example.test'
                """, Integer.class)).isOne();
        assertThat(fixture.queryForObject("select count(*) from public.casos where correlativo in (101,102) and no_expediente <> no_proceso and demanda_presentada and estado_id is null and grupo_id is null",
                Integer.class)).isEqualTo(2);
        assertThat(migrationPlan(http, server, admin).path("units").valueStream().map(row -> row.path("status").asString()))
                .containsExactly("ALREADY_IMPORTED", "ALREADY_IMPORTED");
        assertThat(migrationPlan(http, server, admin).path("actionsAlreadyPending").asInt()).isEqualTo(4);
        String restored = "importaciones7a_" + UUID.randomUUID().toString().substring(24);
        docker(pg, "pg_dump", "-U", pg.getUsername(), "-Fc", "-f", "/tmp/i7b.dump", base);
        docker(pg, "createdb", "-U", pg.getUsername(), restored);
        docker(pg, "pg_restore", "-U", pg.getUsername(), "--exit-on-error", "-d", restored, "/tmp/i7b.dump");
        assertThat(new HistoricalDecisionContinuity(source(jdbc.substring(0, jdbc.lastIndexOf('/') + 1) + restored,
                "historical7a_app", password), generation.toString()).stamp()).isNull();

        var variantActor = actor(http, server, "admin", password, variantBook);
        var variant = get(http, server, variantActor, "/2");
        var variantProposal = post(http, server, variantActor, 2, command("PROPOSE", null, variant), 200);
        var variantApproval = post(http, server, variantActor, 2, command("APPROVE", variantProposal, variant), 200);
        var variantPlan = migrationPlan(http, server, variantActor);
        assertThat(variantPlan.path("units").get(0).path("status").asString()).isEqualTo("READY");
        fixture.execute("update public.juzgados set nombre='Nombre temporal' where id=5");
        fixture.execute("update public.juzgados set nombre='Juzgado Alfa' where id=5");
        migrationPost(http, server, variantActor, migrationRequest(variantPlan), 409);
        assertThat(migrationPlan(http, server, variantActor).path("units").get(0).path("blockers").valueStream().map(JsonNode::asString))
                .contains("CATALOG_APPROVAL_REQUIRED:juzgados");
        post(http, server, variantActor, 2, command("REVOKE", variantApproval, variant), 200);
        post(http, server, admin, 1, command("REVOKE", get(http, server, admin, "/1/decisiones").get(0), details), 200);
        assertThat(count(fixture, "public.casos")).isEqualTo(3);
        assertThat(send(http, server, "/api/auth/logout", variantActor.cookies(), "application/json", new byte[0]).statusCode())
                .isEqualTo(204);
        verifyCommitRace(fixture, generation, anchored, http, server, actor(http, server, "admin", password, variantBook));
    }

    private static void verifyPending(JdbcTemplate fixture, HttpClient http, URI server, Actor admin,
                                      Actor assistant, Actor beta, Path key, String sha) throws Exception {
        String route = PATH + "/migracion-laboratorio/actuaciones-pendientes";
        var all = pendingRequest(http, server, admin, route, 200);
        assertThat(all.size()).isEqualTo(4);
        var orphan = all.valueStream().filter(item -> item.path("reason").asString().equals("ASSOCIATION_UNVERIFIED"))
                .findFirst().orElseThrow();
        assertThat(orphan.path("caseId").isNull()).isTrue();
        assertThat(orphan.path("sha256").asString()).isEqualTo(sha);
        var orphanDetail = pendingRequest(http, server, admin, route + "/" + orphan.path("id").asString(), 200);
        assertThat(orphanDetail.path("source").path("identityEvidence").valueStream()
                .map(cell -> cell.path("original").path("text").asString()))
                .contains("SIN-COTEJO-01", "Por acreditar");
        assertThat(fixture.queryForObject("""
                select count(*) from historico7b.actuacion_pendiente where
                sucursal_id is null and caso_origen is null and motivo='ASSOCIATION_UNVERIFIED'
                """, Integer.class)).isOne();
        var alfa = pendingRequest(http, server, assistant, route, 200);
        var betas = pendingRequest(http, server, beta, route, 200);
        assertThat(alfa.size()).isEqualTo(2);
        assertThat(betas.size()).isOne();
        assertThat(alfa.valueStream()).allSatisfy(row -> {
            assertThat(row.path("sha256").isNull()).isTrue();
            assertThat(row.path("sheet").isNull()).isTrue();
        });
        pendingRequest(http, server, beta, route + "/" + alfa.get(0).path("id").asString(), 404);
        pendingRequest(http, server, assistant, route + "/" + orphan.path("id").asString(), 404);
        var protectedRow = alfa.valueStream().filter(item -> item.path("reason").asString().equals("AUTHOR_UNKNOWN"))
                .findFirst().orElseThrow();
        String detailRoute = route + "/" + protectedRow.path("id").asString();
        var detail = pendingRequest(http, server, admin, detailRoute, 200);
        assertThat(detail.path("source").path("description").path("text").asString())
                .isEqualTo("  Actuación sintética pendiente de autoría  ");
        assertThat(detail.path("source").path("date").path("text").asString()).isEqualTo("2020-11-20");
        var formula = alfa.valueStream().filter(item -> item.path("reason").asString().equals("SOURCE_CONTENT_UNVERIFIED"))
                .findFirst().orElseThrow();
        var formulaPath = route + "/" + formula.path("id").asString();
        assertThat(pendingRequest(http, server, admin, formulaPath, 200).path("source").path("date").path("text").asString())
                .isEqualTo("DATE(2020,11,21)");
        assertThat(pendingRequest(http, server, assistant, formulaPath, 200).path("source").path("date").path("text").isNull()).isTrue();
        assertThat(fixture.queryForObject("""
                select count(*) from historico7b.actuacion_pendiente where
                position(convert_to('pendiente de autoría','UTF8') in contenido)>0
                """, Integer.class)).isZero();
        String saved = Files.readString(key);
        Files.delete(key);
        try { pendingRequest(http, server, admin, detailRoute, 409); }
        finally { Files.writeString(key, saved); }
        assertThat(pendingRequest(http, server, admin, detailRoute, 200)).isEqualTo(detail);
        UUID id = UUID.fromString(protectedRow.path("id").asString());
        byte[] encrypted = fixture.queryForObject("select contenido from historico7b.actuacion_pendiente where referencia=?",
                byte[].class, id);
        byte[] corrupted = encrypted.clone();
        corrupted[0] ^= 1;
        fixture.update("update historico7b.actuacion_pendiente set contenido=? where referencia=?", corrupted, id);
        try {
            pendingRequest(http, server, admin, detailRoute, 409);
            assertThat(migrationPlan(http, server, admin).path("blockers").valueStream().map(JsonNode::asString))
                    .contains("MIGRATION_PENDING_EVIDENCE_UNAVAILABLE");
        } finally { fixture.update("update historico7b.actuacion_pendiente set contenido=? where referencia=?", encrypted, id); }
    }

    private static JsonNode pendingRequest(HttpClient http, URI server, Actor actor, String route, int status) throws Exception {
        var response = send(http, server, route, actor.cookies(), null, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        return JSON.readTree(response.body());
    }

    private static void exerciseParties(JdbcTemplate fixture, String password, HttpClient http, URI server,
                                        Actor admin, Actor assistant, byte[] workbook) throws Exception {
        assertThat(send(http, server, analysis(assistant) + "/migracion-laboratorio", assistant.cookies(), null, null)
                .statusCode()).isEqualTo(403);
        var details = get(http, server, admin, "/1");
        var proposal = post(http, server, admin, 1, command("PROPOSE", null, details), 200);
        post(http, server, admin, 1, command("APPROVE", proposal, details), 200);
        var unproven = migrationPlan(http, server, admin);
        assertBlocker(unproven, 1, "INDIVIDUAL_PARTY_EVIDENCE_REQUIRED");
        String sha = unproven.path("sha256").asString();
        fixture.update("""
                insert into historico7b.permiso(actor_id,generacion,vigente)
                select u.id,g.valor,true from public.usuarios u cross join historico7b.generacion g
                where u.correo in ('admin@example.test','admin2@example.test')
                """);
        int existing = fixture.queryForObject("insert into public.grupos(codigo,nombre) values ('LAB-EXISTE','Grupo sintético') returning id", Integer.class);
        int occupied = fixture.queryForObject("insert into public.grupos(codigo) values ('LAB-OCUPADO') returning id", Integer.class);
        fixture.update("update public.casos set grupo_id=? where correlativo=1", occupied);
        // The same correlativo is permitted in a different branch.
        fixture.update("insert into public.casos(sucursal_id,correlativo) values (901,102)");
        var importedAction = JSON.readTree(send(http, server, analysis(admin) + "/actuaciones", admin.cookies(), null, null).body())
                .path("items").valueStream().filter(row -> row.path("caseNumber").asInt() == 1 &&
                        row.path("status").asString().equals("ASSOCIATED")).findFirst().orElseThrow();
        fixture.update("""
                insert into historico7b.autoria(origen,autor_id,evidencia)
                select ?,id,repeat('a',64) from public.usuarios where correo='asesor@example.test'
                """, HistoricalPlanningInputs.hash(sha + ":action:" + importedAction.path("origin").path("sheet").asInt() +
                ":" + importedAction.path("origin").path("row").asInt()));
        var origins = new HashMap<Integer, String>();
        for (int number : List.of(1, 2, 3, 6, 7, 8, 9, 10, 11, 12, 13)) {
            int row = number + 1;
            String origin = HistoricalPlanningInputs.hash(sha + ":case:1:" + row);
            origins.put(number, origin);
            String list = HistoricalPlanningInputs.hash(origin + ":parties:1:" + row + "\0Persona Alfa\0Persona Beta");
            String decision = switch (number) {
                case 2, 10 -> "GRUPO_EXISTENTE";
                case 3 -> "GRUPO_NUEVO";
                case 7 -> "GRUPO_PENDIENTE";
                default -> "SIN_GRUPO";
            };
            String group = switch (number) {
                case 2 -> "LAB-EXISTE";
                case 3 -> "LAB-NUEVO";
                case 10 -> "LAB-OCUPADO";
                default -> null;
            };
            Integer id = number == 2 ? Integer.valueOf(existing) : number == 10 ? Integer.valueOf(occupied) : null;
            fixture.update("""
                    insert into historico7b.unidad_acreditada
                    select ?,valor,?,?,repeat('b',64),?,?,?,? from historico7b.generacion
                    """, origin, number == 2 || number == 8 || number == 10 ? 902 : 901, list, decision, group, id,
                    group == null ? null : "c".repeat(64));
            fixture.update("insert into historico7b.integrante_acreditado values (?,1,repeat('d',64),repeat('a',64),70,8,4,1,2,2,175)",
                    origin);
            if (number != 11)
                fixture.update("insert into historico7b.integrante_acreditado values (?,2,?,repeat('b',64),?::numeric,2,1,3,1,0,80)",
                        origin, (number == 6 ? "d" : "e").repeat(64), number == 9 ? "25" : number == 12 ? "30.001" : "30");
        }
        var ready = migrationPlan(http, server, admin);
        assertThat(ready.path("units").valueStream().filter(unit -> unit.path("status").asString().equals("READY"))
                .map(unit -> unit.path("number").asInt())).containsExactly(1, 2, 3);
        assertThat(ready.path("units").size()).isEqualTo(3);
        assertThat(ready.path("actionsToImport").asInt()).isOne();
        assertThat(ready.path("actionsToPreserve").asInt()).isEqualTo(4);

        var stale = migrationRequest(ready);
        fixture.update("update historico7b.integrante_acreditado set evidencia=repeat('f',64) where caso_origen=? and orden=2", origins.get(1));
        assertThat(migrationPost(http, server, admin, stale, 409).path("code").asString()).isEqualTo("MIGRATION_PLAN_CHANGED");
        fixture.update("update historico7b.unidad_acreditada set grupo_codigo='LAB-EXISTE' where origen=?", origins.get(3));
        var conflictingGroups = migrationPlan(http, server, admin);
        assertBlocker(conflictingGroups, 2, "GROUP_SOURCE_CONFLICT");
        assertBlocker(conflictingGroups, 3, "GROUP_SOURCE_CONFLICT");
        fixture.update("update historico7b.unidad_acreditada set grupo_codigo='LAB-NUEVO' where origen=?", origins.get(3));
        fixture.update("insert into public.casos(sucursal_id,correlativo) values (901,101)");
        assertBlocker(migrationPlan(http, server, admin), 1, "CORRELATIVE_CONFLICT");
        fixture.update("delete from public.casos where sucursal_id=901 and correlativo=101");
        fixture.update("update public.demandados set referencia_origen=?", HistoricalPlanningInputs.hash(origins.get(1) + ":party:2"));
        assertBlocker(migrationPlan(http, server, admin), 1, "PARTY_ORIGIN_ALREADY_USED");
        fixture.update("update public.demandados set referencia_origen=null");

        var before = List.of(judicialRows(fixture, "casos"), judicialRows(fixture, "demandados"),
                judicialRows(fixture, "grupos"), judicialRows(fixture, "actuaciones"));
        ready = migrationPlan(http, server, admin);
        for (String table : List.of("public.demandados", "public.auditoria")) {
            String condition = table.endsWith("demandados") ? "nombre <> 'Persona Beta'" : "accion <> 'IMPORTAR_H2B'";
            fixture.execute("alter table " + table + " add constraint synthetic_7f_failure check(" + condition + ")");
            try {
                var failed = migrationRequest(ready);
                assertThat(migrationPost(http, server, admin, failed, 503).path("code").asString()).isEqualTo("MIGRATION_ROLLED_BACK");
                assertThat(migrationReceipt(http, server, admin, failed, 200).path("status").asString()).isEqualTo("FAILED");
                assertThat(List.of(judicialRows(fixture, "casos"), judicialRows(fixture, "demandados"),
                        judicialRows(fixture, "grupos"), judicialRows(fixture, "actuaciones"))).isEqualTo(before);
                assertThat(count(fixture, "historico7b.unidad_importada")).isZero();
                assertThat(count(fixture, "historico7b.actuacion_pendiente")).isZero();
            } finally {
                fixture.execute("alter table " + table + " drop constraint synthetic_7f_failure");
            }
        }
        var admin2 = actor(http, server, "admin2", password, workbook);
        var request = migrationRequest(ready);
        var concurrent = migrationRequest(migrationPlan(http, server, admin2));
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var one = pool.submit(() -> migrationSend(http, server, admin, request));
            var two = pool.submit(() -> migrationSend(http, server, admin2, concurrent));
            var a = one.get();
            var b = two.get();
            assertThat(List.of(a.statusCode(), b.statusCode())).as(a.body() + " " + b.body()).containsExactlyInAnyOrder(200, 409);
            boolean firstWon = a.statusCode() == 200;
            var receipt = JSON.readTree(firstWon ? a.body() : b.body());
            assertThat(receipt.path("actionsImported").asInt()).isOne();
            assertThat(receipt.path("actionsPending").asInt()).isEqualTo(4);
            assertThat(migrationPost(http, server, firstWon ? admin : admin2, firstWon ? request : concurrent, 200)).isEqualTo(receipt);
        }
        assertThat(fixture.queryForList("""
                select c.correlativo || ':' || coalesce(g.codigo,'-') || ':' || d.capital || ':' || d.saldo_sistema || ':' || d.monto_demanda
                from public.casos c join public.demandados d on d.caso_id=c.id left join public.grupos g on g.id=c.grupo_id
                where d.origen_datos='HISTORICO' order by c.correlativo,d.nombre
                """, String.class)).containsExactly("101:-:70.00:82.00:175.00", "101:-:30.00:33.00:80.00",
                "102:LAB-EXISTE:70.00:82.00:175.00", "102:LAB-EXISTE:30.00:33.00:80.00",
                "103:LAB-NUEVO:70.00:82.00:175.00", "103:LAB-NUEVO:30.00:33.00:80.00");
        assertThat(count(fixture, "historico7b.unidad_importada")).isEqualTo(3);
        verifyInitialFlags(fixture, 3, true);
        assertThat(fixture.queryForObject("select count(*) from historico7b.demandado_importado where evidencia is not null", Integer.class))
                .isEqualTo(6);
        assertThat(fixture.queryForObject("select valor_nuevo->>'demandados' from public.auditoria where accion='IMPORTAR_H2B'",
                String.class)).isEqualTo("6");
        for (int index = 0; index < before.size(); index++) {
            String table = List.of("casos", "demandados", "grupos", "actuaciones").get(index);
            var preserved = new HashSet<JsonNode>();
            JSON.readTree(judicialRows(fixture, table)).valueStream().forEach(preserved::add);
            assertThat(JSON.readTree(before.get(index)).valueStream().allMatch(preserved::contains)).as(table).isTrue();
        }
    }

    private static void assertBlocker(JsonNode plan, int unit, String blocker) {
        assertThat(plan.path("units").get(unit - 1).path("blockers").valueStream().map(JsonNode::asString)).contains(blocker);
    }

    private static void verifyInitialFlags(JdbcTemplate fixture, int units, boolean columnsPresent) {
        assertThat(fixture.queryForObject("""
                select count(*) from historico7b.caso_importado h join public.casos c on c.id=h.caso_id
                where c.archivado is false and c.transaccion is false and c.estado_id is null
                """, Integer.class)).isEqualTo(units);
        assertThat(fixture.queryForObject("""
                select count(*) from public.casos where correlativo=1 and archivado is true and transaccion is true
                """, Integer.class)).isOne();
        var audit = JSON.readTree(fixture.queryForObject(
                "select (valor_nuevo->'marcasJudiciales')::text from public.auditoria where accion='IMPORTAR_H2B'", String.class));
        assertThat(audit.size()).isEqualTo(units);
        audit.valueStream().forEach(unit -> {
            for (String field : List.of("archivado", "transaccion")) {
                assertThat(unit.path("valoresAplicados").path(field).asBoolean(true)).isFalse();
                var original = unit.path("marcas").path(field);
                if (columnsPresent) {
                    assertThat(original.path("original").asString()).isEqualTo("X");
                    assertThat(original.path("value").asBoolean()).isTrue();
                } else {
                    assertThat(original.path("cause").asString()).isEqualTo("COLUMN_ABSENT");
                }
            }
        });
    }

    private static void exerciseResolution(JdbcTemplate fixture, HttpClient http, URI server, Actor admin,
                                           Actor assistant, Actor beta) throws Exception {
        int actionsBefore = count(fixture, "public.actuaciones");
        String casesBefore = judicialRows(fixture, "casos");
        String defendantsBefore = judicialRows(fixture, "demandados");
        String queue = PATH + "/migracion-laboratorio/actuaciones-pendientes";
        assertThat(pendingRequest(http, server, admin, queue + "/revision", 200).path("enabled").asBoolean()).isTrue();
        var items = pendingRequest(http, server, assistant, queue, 200);
        var target = items.valueStream().filter(item -> item.path("reason").asString().equals("AUTHOR_UNKNOWN"))
                .findFirst().orElseThrow();
        UUID id = UUID.fromString(target.path("id").asString());
        int caseId = target.path("caseId").asInt();
        String detail = queue + "/" + id;
        String route = detail + "/revision";
        int author = fixture.queryForObject("select id from public.usuarios where correo='asesor@example.test'", Integer.class);
        int reviewer = fixture.queryForObject("select id from public.usuarios where correo='asistente@example.test'", Integer.class);
        var original = pendingRequest(http, server, admin, detail, 200);
        var orphan = pendingRequest(http, server, admin, queue, 200).valueStream()
                .filter(item -> item.path("reason").asString().equals("ASSOCIATION_UNVERIFIED")).findFirst().orElseThrow();
        String orphanRoute = queue + "/" + orphan.path("id").asString() + "/revision";
        assertThat(pendingRequest(http, server, admin, orphanRoute, 200).path("blocker").asString())
                .isEqualTo("PENDING_CASE_UNVERIFIED");
        resolutionPost(http, server, admin, orphanRoute, resolve(UUID.randomUUID()), 409);
        pendingRequest(http, server, assistant, orphanRoute, 404);
        pendingRequest(http, server, beta, route, 404);
        resolutionPost(http, server, beta, route, resolve(UUID.randomUUID()), 403);
        assertThat(pendingRequest(http, server, assistant, route, 200).path("blocker").asString())
                .isEqualTo("PENDING_AUTHOR_UNVERIFIED");
        resolutionPost(http, server, assistant, route, resolve(UUID.randomUUID()), 409);
        Map<String, Object> rejected = Map.of("requestId", UUID.randomUUID(), "decision", "RECHAZAR",
                "reason", "AUTORIA_INSUFICIENTE", "confirmed", true);
        var rejection = resolutionPost(http, server, assistant, route, rejected, 200);
        assertThat(rejection.path("actionId").isNull()).isTrue();
        assertThat(resolutionPost(http, server, assistant, route, rejected, 200)).isEqualTo(rejection);
        assertThat(pendingRequest(http, server, assistant, route, 200).path("resolved").asBoolean()).isFalse();

        var proof = UUID.randomUUID();
        int unrelated = fixture.queryForObject("select id from public.casos where sucursal_id=902 and correlativo=102", Integer.class);
        String register = """
                insert into historico7b.actuacion_acreditacion(origen,referencia,generacion,caso_id,caso_version,sucursal_id,
                 codigo_sucursal,autor_id,autor_version,prueba_vinculo,prueba_autoria,alcance)
                select p.origen,?,g.valor,c.id,c.version,s.id,s.codigo,u.id,u.version,repeat('a',64),repeat('b',64),'EXPEDIENTE'
                from historico7b.actuacion_pendiente p cross join historico7b.generacion g
                join public.casos c on c.id=? join public.sucursales s on s.id=c.sucursal_id
                join public.usuarios u on u.id=? where p.referencia=?
                """;
        fixture.update(register, proof, unrelated, author, id);
        resolutionPost(http, server, assistant, route, resolve(proof), 409);
        fixture.update("delete from historico7b.actuacion_acreditacion where referencia=?", proof);
        fixture.update(register, proof, caseId, author, id);
        var shown = pendingRequest(http, server, assistant, route, 200).path("proof");
        assertThat(shown.path("authorId").asInt()).isEqualTo(author);
        var fingerprint = shown.path("fingerprint").asString();
        Map<String, Object> rejectProof = Map.of("requestId", UUID.randomUUID(), "decision", "RECHAZAR",
                "reason", "EVIDENCIA_CONTRADICTORIA", "proofId", proof, "fingerprint", fingerprint, "confirmed", true);
        resolutionPost(http, server, assistant, route, rejectProof, 200);
        assertThat(resolutionPost(http, server, assistant, route, resolve(proof, fingerprint), 409).path("code").asString())
                .isEqualTo("PENDING_PROOF_REJECTED");
        fixture.update("update historico7b.actuacion_acreditacion set prueba_autoria=repeat('c',64) where referencia=?", proof);
        resolutionPost(http, server, assistant, route, resolve(proof, fingerprint), 409);
        var newFingerprint = pendingRequest(http, server, assistant, route, 200).path("proof").path("fingerprint").asString();
        resolutionPost(http, server, assistant, route, resolve(UUID.randomUUID()), 409);
        var noCsrf = new LinkedHashMap<>(assistant.cookies());
        noCsrf.remove("__Host-XSRF-TOKEN");
        assertThat(send(http, server, route, noCsrf, "application/json", JSON.writeValueAsBytes(resolve(proof))).statusCode())
                .isEqualTo(403);
        fixture.update("update historico7b.permiso set vigente=false where actor_id=?", reviewer);
        resolutionPost(http, server, assistant, route, resolve(proof), 403);
        fixture.update("update historico7b.permiso set vigente=true where actor_id=?", reviewer);

        fixture.execute("alter table public.auditoria add constraint synthetic_7e_audit_failure check(accion <> 'REVISAR_H2B') not valid");
        try { resolutionPost(http, server, assistant, route, resolve(proof, newFingerprint), 503); }
        finally { fixture.execute("alter table public.auditoria drop constraint synthetic_7e_audit_failure"); }
        assertThat(count(fixture, "public.actuaciones")).isEqualTo(actionsBefore);
        assertThat(count(fixture, "historico7b.actuacion_pendiente_evento")).isEqualTo(2);
        var one = resolve(proof, newFingerprint);
        var two = resolve(proof, newFingerprint);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> send(http, server, route, assistant.cookies(), "application/json", JSON.writeValueAsBytes(one)));
            var second = pool.submit(() -> send(http, server, route, admin.cookies(), "application/json", JSON.writeValueAsBytes(two)));
            var a = first.get();
            var b = second.get();
            assertThat(List.of(a.statusCode(), b.statusCode())).as(a.body() + " " + b.body()).containsExactlyInAnyOrder(200, 409);
            boolean assistantWon = a.statusCode() == 200;
            var event = JSON.readTree(assistantWon ? a.body() : b.body());
            assertThat(resolutionPost(http, server, assistantWon ? assistant : admin, route, assistantWon ? one : two, 200))
                    .isEqualTo(event);
            assertThat(event.path("authorId").asInt()).isEqualTo(author);
            assertThat(event.path("reviewerId").asInt()).isNotEqualTo(author);
            assertThat(fixture.queryForObject("select usuario_id from public.actuaciones where id=?", Integer.class,
                    event.path("actionId").asInt())).isEqualTo(author);
        }
        assertThat(count(fixture, "public.actuaciones")).isEqualTo(actionsBefore + 1);
        assertThat(count(fixture, "historico7b.actuacion_pendiente_evento")).isEqualTo(3);
        assertThat(judicialRows(fixture, "casos")).isEqualTo(casesBefore);
        assertThat(judicialRows(fixture, "demandados")).isEqualTo(defendantsBefore);
        assertThat(fixture.queryForObject("select count(*) from public.auditoria where accion='REVISAR_H2B'", Integer.class)).isEqualTo(3);
        assertThat(pendingRequest(http, server, assistant, route, 200).path("resolved").asBoolean()).isTrue();
        assertThat(pendingRequest(http, server, admin, detail, 200)).isEqualTo(original);
    }

    private static String judicialRows(JdbcTemplate fixture, String table) {
        return fixture.queryForObject("select coalesce(jsonb_agg(to_jsonb(t) order by t.id), '[]'::jsonb)::text from public." + table + " t",
                String.class);
    }

    private static Map<String, Object> resolve(UUID proof) {
        return resolve(proof, "0".repeat(64));
    }

    private static Map<String, Object> resolve(UUID proof, String fingerprint) {
        return Map.of("requestId", UUID.randomUUID(), "decision", "MIGRAR", "proofId", proof,
                "fingerprint", fingerprint, "confirmed", true);
    }

    private static JsonNode resolutionPost(HttpClient http, URI server, Actor actor, String route,
                                           Map<String, Object> command, int status) throws Exception {
        var result = send(http, server, route, actor.cookies(), "application/json", JSON.writeValueAsBytes(command));
        assertThat(result.statusCode()).as(result.body()).isEqualTo(status);
        return JSON.readTree(result.body());
    }

    private void verifyCommitRace(JdbcTemplate fixture, Path generation, String anchored,
                                  HttpClient http, URI server, Actor actor) throws Exception {
        var detail = get(http, server, actor, "/2");
        var proposal = post(http, server, actor, 2, command("PROPOSE", null, detail), 200);
        post(http, server, actor, 2, command("APPROVE", proposal, detail), 200);
        var request = migrationRequest(migrationPlan(http, server, actor));
        fixture.execute("""
                create function historico7b.prueba_commit_pausa() returns trigger language plpgsql as
                $$ begin perform pg_sleep(2.5); return new; end $$;
                create constraint trigger prueba_commit_pausa after insert on public.auditoria
                  deferrable initially deferred for each row when (new.accion='IMPORTAR_H2B')
                  execute function historico7b.prueba_commit_pausa();
                """);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var writing = executor.submit(() -> migrationPost(http, server, actor, request, 200));
            assertWaiting(fixture);
            var logout = executor.submit(() -> send(http, server, "/api/auth/logout", actor.cookies(), "application/json", new byte[0]));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> logout.get(250, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
            // An out-of-band file change bypasses the PostgreSQL close/drain protocol.
            Files.writeString(generation, anchored.substring(0, anchored.lastIndexOf('|') + 1) + UUID.randomUUID());
            assertThat(writing.get(15, TimeUnit.SECONDS).path("status").asString()).isEqualTo("COMPLETED");
            assertThat(logout.get(15, TimeUnit.SECONDS).statusCode()).isEqualTo(204);
            migrationReceipt(http, server, actor, request, 401);
            assertThat(count(fixture, "historico7b.caso_importado")).isEqualTo(3);
        } finally {
            Files.writeString(generation, anchored);
            fixture.execute("drop trigger prueba_commit_pausa on public.auditoria");
        }
    }

    private static void assertWaiting(JdbcTemplate fixture) throws InterruptedException {
        for (int attempt = 0; attempt < 60; attempt++) {
            if (Boolean.TRUE.equals(fixture.queryForObject("""
                    select exists(select 1 from pg_stat_activity where usename='historical7a_app' and wait_event='PgSleep')
                    """, Boolean.class))) return;
            Thread.sleep(40);
        }
        throw new AssertionError("La transaccion no alcanzo la insercion");
    }

    private static int count(JdbcTemplate fixture, String table) {
        return fixture.queryForObject("select count(*) from " + table, Integer.class);
    }

    private static String analysis(Actor actor) {
        return actor.path().replace("/correspondencias-agrupadas", "");
    }

    private static JsonNode migrationPlan(HttpClient http, URI server, Actor actor) throws Exception {
        var response = send(http, server, analysis(actor) + "/migracion-laboratorio", actor.cookies(), null, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    private static Map<String,Object> migrationRequest(JsonNode plan) {
        return Map.of("requestId", UUID.randomUUID(), "planId", plan.path("id").asString(),
                "sha256", plan.path("sha256").asString(), "confirmed", true);
    }

    private static java.net.http.HttpResponse<String> migrationSend(HttpClient http, URI server, Actor actor,
                                                                     Map<String,Object> request) throws Exception {
        return send(http, server, analysis(actor) + "/migracion-laboratorio", actor.cookies(), "application/json",
                JSON.writeValueAsBytes(request));
    }

    private static JsonNode migrationPost(HttpClient http, URI server, Actor actor, Map<String,Object> request, int status) throws Exception {
        var response = migrationSend(http, server, actor, request);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return JSON.readTree(response.body());
    }

    private static JsonNode migrationReceipt(HttpClient http, URI server, Actor actor, Map<String,Object> request, int status) throws Exception {
        var response = send(http, server, PATH + "/migracion-laboratorio/recibos/" + request.get("requestId"),
                actor.cookies(), null, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return JSON.readTree(response.body());
    }

    private void setup(PostgreSQLContainer pg, JdbcTemplate sql, String password) throws Exception {
        String ddl = Files.readString(Path.of("../database/DB_judicial.sql"))
                .replace("juzgado varchar(150),", "juzgado varchar(150), juzgado_id int REFERENCES juzgados(id), no_proceso varchar(50), transaccion boolean,")
                .replace("cancelado boolean not null default false,", "cancelado boolean,")
                .replace("demanda_presentada boolean not null default false,", "demanda_presentada boolean not null default true,")
                .replace("costas_procesales numeric(12,2) not null default 0", "costas_procesales numeric(12,2) not null default 500.00");
        var ddlFile = temporary.resolve("schema.sql");
        Files.writeString(ddlFile, """
                CREATE TABLE juzgados(id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,nombre varchar(150) NOT NULL UNIQUE);
                """ + ddl + """
                CREATE TABLE correlativos_sucursal(sucursal_id int PRIMARY KEY REFERENCES sucursales(id),siguiente bigint NOT NULL DEFAULT 351);
                """);
        install(pg, ddlFile);
        setupRegistry(pg, sql, password, true);
    }

    private static void setupRegistry(PostgreSQLContainer pg, JdbcTemplate sql, String password, boolean seedOrdinaryCourt) throws Exception {
        sql.execute("create role historical7a_app login password '" + password + "'");
        sql.update("insert into public.sucursales(id,codigo,nombre) overriding system value values (901,'A','Alfa'),(902,'B','Beta')");
        if (seedOrdinaryCourt) sql.update("insert into public.juzgados(id,nombre) overriding system value values (5,'Juzgado Alfa')");
        String hash = new BCryptPasswordEncoder().encode(password);
        for (var person : List.of(List.of("admin", "Admin", 901), List.of("asistente", "Asistente", 901),
                List.of("asesor", "Asesor legal", 901), List.of("beta", "Asesor legal", 902), List.of("admin2", "Admin", 901))) {
            sql.update("""
                    insert into public.usuarios(nombre,correo,contrasena_hash,rol_id,sucursal_id)
                    select ?,?,?,id,? from public.roles where nombre=?
                    """, person.get(0), person.get(0) + "@example.test", hash, person.get(2), person.get(1));
        }
        sql.update("insert into public.casos(sucursal_id,correlativo) values (901,1)");
        sql.update("insert into public.demandados(caso_id,nombre) select id,'Persona sintetica' from public.casos");
        sql.update("insert into public.actuaciones(caso_id,fecha,descripcion,usuario_id) select c.id, CURRENT_DATE,'Actuacion sintetica',u.id from public.casos c cross join public.usuarios u");
        install(pg, Path.of("../database/proposals/013_importaciones_registro_laboratorio.sql"));
        sql.execute("""
                grant select on public.usuarios, public.roles, public.sucursales, public.juzgados, public.estados,
                    public.oficiales, public.tipos_juicio, public.tipos_garantia to historical7a_app;
                grant update(nombre) on public.usuarios to historical7a_app;
                grant insert, select on public.auditoria to historical7a_app;
                grant usage on schema historico7a to historical7a_app;
                grant execute on function historico7a.bloquear(text) to historical7a_app;
                grant select on all tables in schema historico7a to historical7a_app;
                grant insert on historico7a.propuesta, historico7a.celda, historico7a.evento to historical7a_app;
                grant update(estado,version) on historico7a.propuesta to historical7a_app;
                """);
    }

    private static byte[] book(boolean migrationLab, boolean partiesLab) throws Exception {
        return book(migrationLab, partiesLab, "Original sintético");
    }

    private static byte[] book(boolean migrationLab, boolean partiesLab, String title) throws Exception {
        return HistoricalPreviewHttpTests.book(false, workbook -> {
            workbook.getProperties().getCoreProperties().setTitle(title);
            var summary = workbook.getSheetAt(0);
            summary.getRow(0).createCell(5).setCellValue("Juzgado");
            for (int row = 1; row <= (partiesLab ? 13 : 4); row++) {
                var item = row <= 2 ? summary.getRow(row) : summary.createRow(row);
                if (row > 2) {
                    item.createCell(0).setCellValue("00" + row);
                    item.createCell(1).setCellValue("SINT-" + row);
                    item.createCell(2);
                }
                item.getCell(2).setCellValue(row == 2 || (partiesLab && row == 10) ? "Beta" : "Alfa");
                item.createCell(5).setCellValue(!partiesLab && row == 4 ? "Juzgádo Alfa" : "Juzgado Alfa");
                if (migrationLab) {
                    item.getCell(0).setCellValue("00" + (100 + row));
                    if (row != 3 || partiesLab) item.getCell(4, org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK)
                            .setCellValue(partiesLab ? (row == 5 ? "Persona Alfa y otros" : "Persona Alfa y Persona Beta") :
                                    row == 1 ? "Persona Alfa" : row == 2 ? "Persona Beta" : "Persona Gamma");
                    String[] headers = {"Capital", "Gastos Adminitrativos", "Mora", "Gastos de Cobranza",
                            "Costas Procesales", "Edictos", "Tota a Cobrar", "No. de Proceso", "Demanda Presentada",
                            "Con Lugar", "Oficios Entregados por Juzgado", "Oficios de Bancos Presentado",
                            "Oficio de Salario Presentado", "Desistido"};
                    for (int col = 0; col < headers.length; col++)
                        summary.getRow(0).getCell(col + 6, org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK)
                                .setCellValue(headers[col]);
                    int[] amounts = {100, 10, 5, 4, 3, 2, 124};
                    for (int i = 0; i < amounts.length; i++) item.createCell(i + 6).setCellValue(amounts[i]);
                    item.createCell(13).setCellValue("PRO-0" + row);
                    for (int col = 14; col < 20; col++) item.createCell(col).setCellValue(false);
                    item.getCell(14).setCellValue("X");
                    if (row == 3 && !partiesLab) item.getCell(15).setCellValue("X");
                    if (partiesLab) {
                        summary.getRow(0).getCell(20, org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK)
                                .setCellValue("Archivado");
                        summary.getRow(0).getCell(22, org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK)
                                .setCellValue("Transacción");
                        item.createCell(20).setCellValue("X");
                        item.createCell(22).setCellValue("X");
                    }
                }
            }
            if (migrationLab) {
                var ficha = workbook.getSheetAt(1);
                var withoutAuthor = ficha.createRow(2);
                withoutAuthor.createCell(0).setCellValue("2020-11-20");
                withoutAuthor.createCell(1).setCellValue("  Actuación sintética pendiente de autoría  ");
                var formulaDate = ficha.createRow(3);
                formulaDate.createCell(0).setCellFormula("DATE(2020,11,21)");
                formulaDate.createCell(1).setCellValue("Fecha sintética en fórmula");
                var orphan = workbook.createSheet("Ficha sin vínculo");
                orphan.createRow(0).createCell(0).setCellValue("No. de expediente");
                orphan.getRow(0).createCell(1).setCellValue("Sucursal");
                orphan.createRow(1).createCell(0).setCellValue("SIN-COTEJO-01");
                orphan.getRow(1).createCell(1).setCellValue("Por acreditar");
                orphan.createRow(2).createCell(0).setCellValue("Fecha");
                orphan.getRow(2).createCell(1).setCellValue("Gestiones");
                orphan.createRow(3).createCell(0).setCellValue("2020-11-19");
                orphan.getRow(3).createCell(1).setCellValue("Actuación sintética huérfana");
                if (partiesLab) {
                    var competing = workbook.createSheet("Ficha en conflicto").createRow(0);
                    competing.createCell(0).setCellValue("Fecha");
                    competing.createCell(1).setCellValue("Gestiones");
                    summary.getRow(0).createCell(21).setCellValue("Fecha de actualización");
                    summary.getRow(13).createCell(3).setCellFormula("'Ficha sin vínculo'!A1");
                    summary.getRow(13).createCell(21).setCellFormula("'Ficha en conflicto'!B1");
                }
            }
        });
    }

    private static void setupMigration(PostgreSQLContainer pg, JdbcTemplate fixture, String generation) throws Exception {
        fixture.update("update public.casos set archivado=true,transaccion=true where correlativo=1");
        install(pg, Path.of("../database/proposals/014_importaciones_motor_h2b_laboratorio.sql"));
        install(pg, Path.of("../database/proposals/015_importaciones_actuaciones_pendientes_laboratorio.sql"));
        fixture.update("insert into public.correlativos_sucursal(sucursal_id,siguiente) values (901,351),(902,351)");
        fixture.update("insert into historico7b.generacion(valor,abierta) values (?::uuid,true)", generation);
        fixture.execute("""
                grant usage on schema historico7b to historical7a_app;
                grant execute on function historico7b.cercar(int) to historical7a_app;
                grant select on historico7b.permiso, historico7b.generacion, historico7b.autoria, historico7b.ejecucion,
                    historico7b.caso_importado, historico7b.demandado_importado, historico7b.actuacion_importada,
                    historico7b.actuacion_pendiente to historical7a_app;
                grant insert on historico7b.ejecucion, historico7b.caso_importado, historico7b.demandado_importado,
                    historico7b.actuacion_importada, historico7b.actuacion_pendiente to historical7a_app;
                grant select, insert on public.casos, public.demandados, public.actuaciones to historical7a_app;
                grant select on public.correlativos_sucursal to historical7a_app;
                """);
    }

    private static void setupResolution(PostgreSQLContainer pg, JdbcTemplate fixture) throws Exception {
        install(pg, Path.of("../database/proposals/016_importaciones_resolucion_pendientes_laboratorio.sql"));
        fixture.execute("""
                grant execute on function historico7b.cercar_actuacion(int) to historical7a_app;
                grant select on historico7b.actuacion_acreditacion to historical7a_app;
                grant select, insert on historico7b.actuacion_pendiente_evento to historical7a_app;
                """);
        fixture.execute("""
                insert into historico7b.permiso(actor_id,generacion,vigente)
                select u.id,g.valor,true from public.usuarios u cross join historico7b.generacion g
                where u.correo='asistente@example.test'
                """);
    }

    private static void setupParties(PostgreSQLContainer pg, JdbcTemplate fixture) throws Exception {
        install(pg, Path.of("../database/proposals/017_importaciones_integrantes_laboratorio.sql"));
        fixture.execute("""
                grant execute on function historico7b.cercar_integrantes() to historical7a_app;
                grant select on historico7b.unidad_acreditada, historico7b.integrante_acreditado to historical7a_app;
                grant insert on historico7b.unidad_importada to historical7a_app;
                grant select, insert on public.grupos to historical7a_app;
                """);
    }

    private static Map<String, Object> command(String operation, JsonNode existing, JsonNode detail) {
        var cells = detail.path("cells").valueStream().filter(cell -> cell.path("blockedReason").isNull())
                .map(cell -> cell.path("cellId").asString()).toList();
        var result = new LinkedHashMap<String, Object>(Map.of("operation", operation, "requestId", UUID.randomUUID(),
                "destinationId", detail.path("selectableDestinationId").asInt(), "cellIds", cells, "confirmed", true,
                "reason", "Motivo sintetico"));
        if (existing != null) {
            result.put("proposalId", existing.path("id").asString());
            result.put("version", existing.path("version").asInt());
        }
        return result;
    }

    private static Actor actor(HttpClient http, URI server, String name, String password, byte[] bytes) throws Exception {
        var cookies = new LinkedHashMap<String, String>();
        remember(send(http, server, "/api/auth/csrf", cookies, null, null), cookies);
        var login = send(http, server, "/api/auth/login", cookies, "application/json",
                JSON.writeValueAsBytes(Map.of("correo", name + "@example.test", "contrasena", password)));
        assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
        remember(login, cookies);
        var content = new ByteArrayOutputStream();
        content.write("--i7a\r\nContent-Disposition: form-data; name=\"file\"; filename=\"laboratorio.xlsx\"\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        content.write(bytes);
        content.write("\r\n--i7a--\r\n".getBytes(StandardCharsets.UTF_8));
        var response = send(http, server, PATH, cookies, "multipart/form-data; boundary=i7a", content.toByteArray());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return new Actor(cookies, PATH + "/" + JSON.readTree(response.body()).path("id").asString() + "/correspondencias-agrupadas");
    }

    private static JsonNode get(HttpClient http, URI server, Actor actor, String suffix) throws Exception {
        var response = send(http, server, actor.path() + suffix, actor.cookies(), null, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        return JSON.readTree(response.body());
    }

    private static java.net.http.HttpResponse<String> submit(HttpClient http, URI server, Actor actor,
                                                            int group, Map<String, Object> body) throws Exception {
        return send(http, server, actor.path() + "/" + group + "/decisiones", actor.cookies(), "application/json", JSON.writeValueAsBytes(body));
    }

    private static JsonNode post(HttpClient http, URI server, Actor actor, int group, Map<String, Object> body, int status) throws Exception {
        var response = submit(http, server, actor, group, body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return JSON.readTree(response.body());
    }

    private static PGSimpleDataSource source(String jdbc, String user, String password) {
        var source = new PGSimpleDataSource();
        source.setURL(jdbc);
        source.setUser(user);
        source.setPassword(password);
        return source;
    }

    private static void install(PostgreSQLContainer pg, Path sql) throws Exception {
        pg.copyFileToContainer(MountableFile.forHostPath(sql.toAbsolutePath()), "/tmp/i7a-install.sql");
        docker(pg, "psql", "-U", pg.getUsername(), "-d", pg.getDatabaseName(), "-X", "-v", "ON_ERROR_STOP=1", "-f", "/tmp/i7a-install.sql");
    }

    private static String dump(PostgreSQLContainer pg, String base) throws Exception {
        String dump = docker(pg, "pg_dump", "-U", pg.getUsername(), "--schema=public",
                "-T", "public.auditoria", "-T", "public.auditoria_id_seq", base);
        var output = new ArrayList<String>();
        var tuples = new ArrayList<String>();
        boolean inCopy = false;
        for (var line : dump.lines().toList()) {
            if (line.matches("^\\\\(?:un)?restrict .*")) continue;
            if (inCopy && !line.equals("\\.")) {
                tuples.add(line);
                continue;
            }
            if (inCopy) {
                tuples.sort(Comparator.naturalOrder());
                output.addAll(tuples);
                tuples.clear();
            }
            output.add(line);
            inCopy = line.startsWith("COPY ") && line.endsWith("FROM stdin;");
        }
        return String.join("\n", output);
    }

    private static String docker(PostgreSQLContainer pg, String... command) throws Exception {
        var result = pg.execInContainer(command);
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
        return result.getStdout();
    }
}
