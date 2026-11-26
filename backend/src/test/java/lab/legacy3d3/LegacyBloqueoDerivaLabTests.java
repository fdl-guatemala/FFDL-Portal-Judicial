package lab.legacy3d3;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.legacy.config.LegacyPreparacionBloqueo;
import java.sql.SQLException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

@EnabledIfSystemProperty(named = "legacy.3e1.deriva", matches = "true")
class LegacyBloqueoDerivaLabTests {
    private static final String FUNCION = "legacy_privado.bloquear_lote_excel(integer,bytea)";
    private static final String ALTERAR = "ALTER FUNCTION " + FUNCION + " ";
    private DriverManagerDataSource fixture;
    private JdbcTemplate escritor;

    @BeforeEach
    void conectar() {
        String url = System.getenv("LEGACY_3D3_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy3d1_[a-f0-9]{12}");
        escritor = new JdbcTemplate(new DriverManagerDataSource(url, "legacy_writer",
                System.getenv("LEGACY_3B2_TEST_PASSWORD")));
        assertThat(escritor.queryForObject("""
                SELECT current_setting('server_version_num')::int / 10000=17
                    AND EXISTS (SELECT 1 FROM legacy_test.preparacion_api
                        WHERE testigo=?::uuid AND iniciado_en=pg_postmaster_start_time())
                """, Boolean.class, System.getenv("LEGACY_PREPARACION_API_LAB_MARKER"))).isTrue();
        fixture = new DriverManagerDataSource(url, "legacy_fixture", System.getenv("LEGACY_3D3_FIXTURE_PASSWORD"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("derivas")
    void rechazaDerivaYRevierteCadaEscenario(String nombre, String cambio) throws SQLException {
        assertThat(LegacyPreparacionBloqueo.verificado(escritor, "legacy_auth")).isTrue();
        try (var conexion = fixture.getConnection()) {
            conexion.setAutoCommit(false);
            var sql = new JdbcTemplate(new SingleConnectionDataSource(conexion, true));
            try {
                sql.execute(cambio);
                sql.execute("SET LOCAL SESSION AUTHORIZATION legacy_writer");
                assertThat(LegacyPreparacionBloqueo.verificado(sql, "legacy_auth")).as(nombre).isFalse();
            } finally {
                conexion.rollback();
            }
        }
        assertThat(LegacyPreparacionBloqueo.verificado(escritor, "legacy_auth")).isTrue();
    }

    static Stream<Arguments> derivas() {
        return Stream.of(
                Arguments.of("01 función inexistente", "DROP FUNCTION " + FUNCION),
                Arguments.of("02 firma incorrecta", recrear("actor integer", "actor bigint", "bigint")),
                Arguments.of("03 propietario incorrecto", ALTERAR + "OWNER TO legacy_fixture"),
                Arguments.of("04 dueño con LOGIN", "ALTER ROLE legacy_bloqueo_lote LOGIN"),
                Arguments.of("05 SECURITY INVOKER", ALTERAR + "SECURITY INVOKER"),
                Arguments.of("06 search_path eliminado", ALTERAR + "RESET search_path"),
                Arguments.of("07 search_path alterado", ALTERAR + "SET search_path TO public, pg_catalog"),
                Arguments.of("08 EXECUTE a PUBLIC", "GRANT EXECUTE ON FUNCTION " + FUNCION + " TO PUBLIC"),
                Arguments.of("09 EXECUTE a la conexión principal",
                        "GRANT EXECUTE ON FUNCTION " + FUNCION + " TO legacy_auth"),
                Arguments.of("10 escritor sin EXECUTE", "REVOKE EXECUTE ON FUNCTION " + FUNCION + " FROM legacy_writer"),
                Arguments.of("11 UPDATE directo", "GRANT UPDATE (id) ON public.legacy_lote TO legacy_writer"),
                Arguments.of("12 membresía del técnico", "GRANT legacy_bloqueo_lote TO legacy_auth"),
                Arguments.of("13 privilegios excesivos", "GRANT SELECT ON public.casos TO legacy_bloqueo_lote"),
                Arguments.of("15 proconfig completamente nulo", ALTERAR + "RESET ALL"),
                Arguments.of("16 rol principal inexistente por identidad", "ALTER ROLE legacy_auth RENAME TO otro_auth"),
                Arguments.of("17 retorno alterado", recrear("estado character varying", "estado text", "integer")),
                Arguments.of("18 cuerpo alterado con firma y ACL intactas", """
                        DO $$ BEGIN EXECUTE replace(pg_get_functiondef(
                            'legacy_privado.bloquear_lote_excel(integer,bytea)'::regprocedure),
                            'FOR UPDATE OF l', 'FOR SHARE OF l'); END $$
                        """),
                Arguments.of("19 membresía saliente del técnico", "GRANT legacy_auth TO legacy_bloqueo_lote"),
                Arguments.of("20 dueño con permiso administrativo", "ALTER ROLE legacy_bloqueo_lote CREATEDB"));
    }

    private static String recrear(String original, String cambio, String tipoActor) {
        return """
                DO $$
                DECLARE
                    definicion text := pg_get_functiondef('%s'::regprocedure);
                BEGIN
                    IF strpos(definicion, '%s') = 0 THEN RAISE EXCEPTION 'Definición de prueba inesperada'; END IF;
                    DROP FUNCTION %s;
                    EXECUTE replace(definicion, '%s', '%s');
                END $$;
                ALTER FUNCTION legacy_privado.bloquear_lote_excel(%s,bytea) OWNER TO legacy_bloqueo_lote;
                REVOKE EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(%s,bytea) FROM PUBLIC;
                GRANT EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(%s,bytea) TO legacy_writer
                """.formatted(FUNCION, original, FUNCION, original, cambio, tipoActor, tipoActor, tipoActor);
    }

    @Test
    void aceptaContratoExactoConEscritorAutenticado() {
        assertThat(LegacyPreparacionBloqueo.verificado(escritor, "legacy_auth")).isTrue();
    }
}
