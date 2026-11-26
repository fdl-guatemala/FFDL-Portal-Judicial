package lab.legacy3d3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfSystemProperty(named = "legacy.3d6.bloqueo", matches = "true")
class LegacyBloqueoLoteLabTests {
    private static final String FUNCION = """
            SELECT id FROM legacy_privado.bloquear_lote_excel(?,pg_catalog.decode(?,'hex'))
            """;
    private static final String DIRECTO = "SELECT id FROM public.legacy_lote WHERE id=? FOR UPDATE";
    private static final String INSERTAR = """
            INSERT INTO public.legacy_lote(id,propietario_id,fuente,sha256,tamano_bytes)
            VALUES (?,1,'EXCEL',pg_catalog.decode(?,'hex'),1)
            """;
    private JdbcTemplate escritor;
    private JdbcTemplate fixture;
    private JdbcTemplate principal;
    private TransactionTemplate transaccionEscritor;
    private TransactionTemplate transaccionFixture;

    @BeforeEach
    void conectar() {
        String url = System.getenv("LEGACY_3D3_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy3d1_[a-f0-9]{12}");
        var ds = new DriverManagerDataSource(url, "legacy_writer", System.getenv("LEGACY_3B2_TEST_PASSWORD"));
        escritor = new JdbcTemplate(ds);
        fixture = new JdbcTemplate(new DriverManagerDataSource(url, "legacy_fixture",
                System.getenv("LEGACY_3D3_FIXTURE_PASSWORD")));
        principal = new JdbcTemplate(new DriverManagerDataSource(url, "legacy_auth",
                System.getenv("LEGACY_3D3_AUTH_PASSWORD")));
        assertThat(escritor.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM legacy_test.preparacion_api
                    WHERE testigo=?::uuid AND iniciado_en=pg_postmaster_start_time())
                    AND current_setting('server_version_num')::int / 10000=17
                    AND session_user='legacy_writer'
                """, Boolean.class, System.getenv("LEGACY_PREPARACION_API_LAB_MARKER"))).isTrue();
        transaccionEscritor = new TransactionTemplate(new JdbcTransactionManager(ds));
        transaccionFixture = new TransactionTemplate(new JdbcTransactionManager(fixture.getDataSource()));
    }

    @Test
    void mataElPermisoDirectoYRechazaIdentidadesNoAutorizadas() {
        UUID lote = UUID.randomUUID();
        assertSqlState("42501", () -> escritor.queryForList(DIRECTO, lote));
        assertSqlState("42501", () -> escritor.update("UPDATE public.legacy_lote SET id=? WHERE false", lote));
        assertSqlState("42501", () -> escritor.execute("SET ROLE legacy_bloqueo_lote"));
        assertSqlState("42501", () -> escritor.execute("CREATE TABLE legacy_privado.inesperada (id int)"));
        assertSqlState("42501", () -> principal.queryForList(FUNCION, 1, "12".repeat(32)));
        transaccionFixture.executeWithoutResult(status -> {
            fixture.execute("SET LOCAL ROLE legacy_writer");
            assertSqlState("42501", () -> fixture.queryForList(FUNCION, 1, "12".repeat(32)));
            status.setRollbackOnly();
        });
        assertThat(escritor.queryForList(FUNCION, 0, "12".repeat(32))).isEmpty();
        assertThat(escritor.queryForList(FUNCION, 1, "12")).isEmpty();
    }

    @Test
    void conservaElBloqueoHastaCommitORollbackYComparteElBloqueoDeRevision() {
        UUID lote = UUID.randomUUID();
        String huella = lote.toString().replace("-", "").repeat(2);
        fixture.update(INSERTAR, lote, huella);
        try {
            for (boolean revertir : new boolean[]{false, true}) {
                transaccionEscritor.executeWithoutResult(status -> {
                    int pid = escritor.queryForObject("SELECT pg_backend_pid()", Integer.class);
                    assertThat(escritor.queryForList(FUNCION, 2, huella)).isEmpty();
                    assertThat(escritor.queryForObject(FUNCION, UUID.class, 1, huella)).isEqualTo(lote);
                    assertThat(escritor.queryForObject("SELECT pg_backend_pid()", Integer.class)).isEqualTo(pid);
                    transaccionFixture.executeWithoutResult(revision -> {
                        fixture.execute("SET LOCAL lock_timeout='150ms'");
                        assertSqlState("55P03", () -> fixture.queryForList(DIRECTO, lote));
                        revision.setRollbackOnly();
                    });
                    if (revertir) status.setRollbackOnly();
                });
                assertThat(fixture.queryForObject(DIRECTO, UUID.class, lote)).isEqualTo(lote);
            }
            transaccionFixture.executeWithoutResult(revision -> {
                assertThat(fixture.queryForObject(DIRECTO, UUID.class, lote)).isEqualTo(lote);
                assertSqlState("55P03", () -> escritor.queryForList(FUNCION, 1, huella));
            });
            assertThat(escritor.queryForObject(FUNCION, UUID.class, 1, huella)).isEqualTo(lote);
        } finally {
            fixture.update("DELETE FROM public.legacy_lote WHERE id=?", lote);
        }
    }

    @Test
    void permiteBloquearUnAltaPropiaYRevertirlaSinResiduos() {
        UUID lote = UUID.randomUUID();
        String huella = lote.toString().replace("-", "").repeat(2);
        transaccionEscritor.executeWithoutResult(status -> {
            escritor.update(INSERTAR, lote, huella);
            assertThat(escritor.queryForObject(FUNCION, UUID.class, 1, huella)).isEqualTo(lote);
            assertThat(fixture.queryForList(DIRECTO, lote)).isEmpty();
            status.setRollbackOnly();
        });
        assertThat(fixture.queryForList(DIRECTO, lote)).isEmpty();
        assertThat(escritor.queryForList(FUNCION, 1, huella)).isEmpty();
    }

    private static void assertSqlState(String esperado, Runnable operacion) {
        Throwable error = catchThrowable(operacion::run);
        assertThat(error).hasRootCauseInstanceOf(SQLException.class);
        while (error.getCause() != null) error = error.getCause();
        assertThat(((SQLException) error).getSQLState()).isEqualTo(esperado);
    }
}
