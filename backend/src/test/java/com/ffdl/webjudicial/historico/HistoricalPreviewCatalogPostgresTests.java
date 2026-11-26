package com.ffdl.webjudicial.historico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ffdl.webjudicial.historico.dto.HistoricalPreview.*;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewCatalogs;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "FFDL_IMPORTACIONES5A_JDBC",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]{4,5}/importaciones5a_[a-f0-9]{12}")
class HistoricalPreviewCatalogPostgresTests {
    private static final String ORIGIN = "85ffb8ca-7e49-417b-b363-655e8f7a8b4f";

    @Test
    void pruebaHuellasCambiosYLimitesDeContinuidadEnCatalogosSinteticos() throws Exception {
        String jdbc = System.getenv("FFDL_IMPORTACIONES5A_JDBC");
        Path root = Path.of(System.getenv("FFDL_IMPORTACIONES5A_ROOT")).toRealPath();
        assertThat(root.getFileName().toString()).matches("importaciones5a-pg-[a-f0-9]{12}");
        var pid = Files.readAllLines(root.resolve("cluster/postmaster.pid"));
        int port = Integer.parseInt(pid.get(3));
        assertThat(port).isBetween(1025, 65535).isNotIn(5432, 5433);
        assertThat(jdbc).isEqualTo("jdbc:postgresql://127.0.0.1:" + port + "/importaciones5a_"
                + root.getFileName().toString().substring("importaciones5a-pg-".length()));
        var fixture = new JdbcTemplate(dataSource(jdbc, "legacy_fixture", "FFDL_IMPORTACIONES5A_OWNER_PASSWORD"));
        assertThat(fixture.queryForObject("show data_directory", String.class)).satisfies(directory ->
                assertThat(Path.of(directory).toAbsolutePath().normalize()).isEqualTo(root.resolve("cluster")));
        assertThat(fixture.queryForObject("select current_setting('server_version_num')::int / 10000", Integer.class))
                .isEqualTo(17);

        var reader = dataSource(jdbc, "historical_reader", "FFDL_IMPORTACIONES5A_READER_PASSWORD");
        var select = new JdbcTemplate(reader);
        assertThat(select.queryForObject("select session_user", String.class)).isEqualTo("historical_reader");
        assertThat(select.queryForObject("select has_table_privilege(current_user, 'public.estados', 'UPDATE')", Boolean.class)).isFalse();
        var service = new HistoricalPreviewCatalogs(reader, Clock.systemUTC(), ORIGIN);
        var manager = new DataSourceTransactionManager(reader);
        manager.setEnforceReadOnly(true);
        var transaction = new TransactionTemplate(manager);
        transaction.setReadOnly(true);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        var initial = capture(transaction, service, select);
        var again = capture(transaction, service, select);
        assertThat(again.info().catalogs()).hasSize(5).isEqualTo(initial.info().catalogs());
        assertThat(again.info().queriedAt()).isAfter(initial.info().queriedAt());
        assertThat(again.info().originRef()).isEqualTo(UUID.fromString(ORIGIN));
        var state = initial.candidate("estados", 9001).orElseThrow();
        assertThat(state.finalState()).isFalse();
        var reference = new SourceValue(new Position(1, 2, 5), "STRING", "Estado Alfa");
        var match = initial.compare("estados", CatalogStatus.PENDING, reference);
        assertThat(match.status()).isEqualTo(ComparisonStatus.LITERAL);
        assertThat(match.applicability()).isEqualTo(CatalogApplicability.BLOCKED_UNVERIFIED_CONTINUITY);

        try {
            fixture.update("update public.estados set nombre='Estado Beta' where id=9001");
            var renamed = capture(transaction, service, select);
            assertThat(renamed.info().catalogs()).isNotEqualTo(initial.info().catalogs());
            assertThat(renamed.candidate("estados", 9001).orElseThrow().name()).isEqualTo("Estado Beta");
            assertThat(renamed.compare("estados", CatalogStatus.PENDING, reference).status()).isEqualTo(ComparisonStatus.NO_MATCH);

            fixture.update("update public.estados set nombre='Estado Alfa', es_final=true where id=9001");
            var changed = capture(transaction, service, select);
            assertThat(changed.candidate("estados", 9001).orElseThrow().fingerprint()).isNotEqualTo(state.fingerprint());
            assertThat(changed.info().catalogs()).isNotEqualTo(initial.info().catalogs());

            fixture.update("update public.estados set es_final=false where id=9001");
            var reverted = capture(transaction, service, select);
            assertThat(reverted.info().catalogs()).isEqualTo(initial.info().catalogs());
            assertThat(reverted.info().continuity()).isEqualTo(CatalogContinuity.UNVERIFIED);

            fixture.update("insert into public.estados(id,nombre,es_final) overriding system value values (9002,'Estado ALFA',false)");
            var ambiguous = capture(transaction, service, select).compare("estados", CatalogStatus.PENDING, reference);
            assertThat(ambiguous.applicability()).isEqualTo(CatalogApplicability.AMBIGUOUS);
            assertThat(ambiguous.exactMatch()).isTrue();
            assertThat(ambiguous.evidence()).extracting(CatalogCandidate::id).containsExactly(9001, 9002);
            fixture.update("delete from public.estados where id in (9001,9002)");
            var deleted = capture(transaction, service, select);
            assertThat(deleted.candidate("estados", 9001)).isEmpty();
            assertThat(deleted.info().catalogs()).isNotEqualTo(initial.info().catalogs());

            fixture.update("insert into public.estados(id,nombre,es_final) overriding system value values (9001,'Estado Alfa',false)");
            var recreated = capture(transaction, service, select);
            assertThat(recreated.info().catalogs()).isEqualTo(initial.info().catalogs());
            assertThat(recreated.candidate("estados", 9001)).contains(state);
            assertThat(recreated.compare("estados", CatalogStatus.PENDING, reference).applicability())
                    .isEqualTo(CatalogApplicability.BLOCKED_UNVERIFIED_CONTINUITY);
        } finally {
            fixture.update("delete from public.estados where id=9002");
            fixture.update("insert into public.estados(id,nombre,es_final) overriding system value values (9001,'Estado Alfa',false) "
                    + "on conflict(id) do update set nombre=excluded.nombre,es_final=excluded.es_final");
        }
        assertThatThrownBy(() -> select.update("update public.estados set es_final=true where id=9001"))
                .isInstanceOf(DataAccessException.class);
    }

    private static HistoricalPreviewCatalogs.Snapshot capture(TransactionTemplate transaction,
                                                               HistoricalPreviewCatalogs service, JdbcTemplate select) {
        return transaction.execute(status -> {
            assertThat(select.queryForObject("show transaction_read_only", String.class)).isEqualTo("on");
            assertThat(select.queryForObject("show transaction_isolation", String.class)).isEqualTo("repeatable read");
            return service.snapshot();
        });
    }

    private static PGSimpleDataSource dataSource(String jdbc, String user, String passwordVariable) {
        var source = new PGSimpleDataSource();
        source.setURL(jdbc);
        source.setUser(user);
        source.setPassword(System.getenv(passwordVariable));
        return source;
    }
}
