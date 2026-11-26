package com.ffdl.webjudicial.legacy;

import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Estado.PROGRAMADA;
import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.EstadoSuspension.APROBADA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.ffdl.webjudicial.legacy.LegacyPurgaTests.Escenario;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Evento;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfSystemProperty(named = "legacy.ejecutor.laboratorio", matches = "true")
class LegacyEjecutorRestringidoTests {
    private static final String PURGAR = "SELECT legacy_4a.purgar_tramite(?)";

    private final LegacyPurgaTests datos = new LegacyPurgaTests();
    private final DriverManagerDataSource ejecutor = fuente("legacy_4a_ejecutor", "LEGACY_4A_EJECUTOR");
    private final DriverManagerDataSource fuenteFixture = fuente("legacy_purga_fixture", "LEGACY_PURGA_FIXTURE_PASSWORD");
    private final JdbcTemplate sql = new JdbcTemplate(ejecutor);
    private final JdbcTemplate fixture = new JdbcTemplate(fuenteFixture);
    private final LegacyDisposicionRepository disposicion = new LegacyDisposicionRepository(fuenteFixture);
    private final TransactionTemplate txFixture = new TransactionTemplate(new DataSourceTransactionManager(fuenteFixture));

    @BeforeEach
    void verificarInstancia() {
        assertThat(System.getProperty("legacy.purga.jdbc"))
                .matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy3c3a_[a-f0-9]{12}");
        datos.verificarDestino();
    }

    @Test
    void restringeIdentidadesPrivilegiosInvocacionYDatos() {
        var lote = datos.carga(100, true, true);
        var app = fuente("legacy_4a_app", "LEGACY_4A_APP");
        var evaluador = new JdbcTemplate(fuente("legacy_disposicion_eval", "LEGACY_EVALUADOR_PASSWORD"));
        new ApplicationContextRunner().withBean(javax.sql.DataSource.class, () -> app)
                .run(ctx -> denegado(() -> new JdbcTemplate(ctx.getBean(javax.sql.DataSource.class))
                        .queryForObject(PURGAR, UUID.class, lote.tramite())));
        denegado(() -> evaluador.queryForObject(PURGAR, UUID.class, lote.tramite()));
        denegado(() -> fixture.queryForObject(PURGAR, UUID.class, lote.tramite()));
        denegado(() -> evaluador.queryForObject("SELECT id FROM public.legacy_lote WHERE id=? FOR UPDATE",
                UUID.class, lote.lote()));
        denegado(() -> sql.execute("SET ROLE legacy_4a_propietario"));
        for (String tabla : List.of("legacy_lote","legacy_analisis","legacy_operacion_origen","legacy_incidencia",
                "legacy_revision","legacy_evento","legacy_disposicion","legacy_suspension",
                "casos","demandados","grupos","actuaciones","documentos","auditoria")) {
            denegado(() -> sql.execute("DELETE FROM public." + tabla + " WHERE false"));
        }
        denegado(() -> sql.execute("INSERT INTO public.legacy_evidencia_disposicion DEFAULT VALUES"));
        denegado(() -> sql.execute("SELECT nextval('public.casos_id_seq')"));
        denegado(() -> sql.execute("SELECT des_client,mon_aproba FROM public.legacy_operacion_origen WHERE false"));
        assertThat(sql.queryForObject("""
                SELECT p.prosecdef AND p.pronargs=1 AND p.provolatile='v'
                    AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
                    AND r.rolname='legacy_4a_propietario'
                    AND NOT (r.rolcanlogin OR r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolbypassrls OR r.rolreplication)
                    AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=r.oid OR roleid=r.oid)
                    AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=(SELECT oid FROM pg_roles WHERE rolname=session_user))
                    AND NOT EXISTS (
                        SELECT 1 FROM aclexplode(p.proacl) a WHERE a.privilege_type='EXECUTE'
                            AND a.grantee NOT IN (r.oid,(SELECT oid FROM pg_roles WHERE rolname='legacy_4a_ejecutor')))
                    AND NOT has_column_privilege(r.oid,'public.legacy_operacion_origen','des_client','SELECT')
                    AND NOT has_column_privilege(r.oid,'public.legacy_operacion_origen','mon_aproba','SELECT')
                    AND has_column_privilege(r.oid,'public.legacy_lote','id','UPDATE')
                    AND NOT has_column_privilege(r.oid,'public.legacy_lote','retener_hasta','UPDATE')
                    AND NOT EXISTS (
                        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname='public' AND (
                            (c.relkind='S' AND (has_sequence_privilege(r.oid,c.oid,'USAGE,UPDATE')
                                OR has_sequence_privilege(c.oid,'USAGE,UPDATE')))
                            OR (c.relkind IN ('r','p','v','m','f') AND (
                                has_table_privilege(c.oid,'INSERT,UPDATE,DELETE,TRUNCATE')
                                OR has_any_column_privilege(c.oid,'INSERT,UPDATE')
                                OR has_table_privilege(r.oid,c.oid,'TRUNCATE')
                                OR (c.relname NOT IN ('legacy_lote','legacy_analisis','legacy_operacion_origen',
                                        'legacy_incidencia','legacy_revision','legacy_evento')
                                    AND has_table_privilege(r.oid,c.oid,'DELETE'))
                                OR (c.relname <> 'legacy_lote' AND has_any_column_privilege(r.oid,c.oid,'UPDATE'))
                                OR (c.relname <> 'legacy_evidencia_disposicion'
                                    AND has_any_column_privilege(r.oid,c.oid,'INSERT'))))))
                FROM pg_proc p JOIN pg_roles r ON r.oid=p.proowner
                WHERE p.oid='legacy_4a.purgar_tramite(uuid)'::regprocedure
                """, Boolean.class)).isTrue();

        var noAutorizado = datos.carga(100, true, true, false);
        denegado(() -> purgar(noAutorizado));
        var vigente = datos.carga(80, true, true);
        assertThatThrownBy(() -> purgar(vigente)).hasMessageContaining("LAB_NO_ELEGIBLE");
        var pendiente = datos.carga(100, true, false);
        assertThatThrownBy(() -> purgar(pendiente)).hasMessageContaining("LAB_NO_ELEGIBLE");
        assertThat(purgar(lote)).isEqualTo(lote.clave());
        assertThat(datos.evidencias(lote)).isEqualTo(1);
    }

    @Test
    void revalidaSuspensionYRevisionDespuesDeEsperar() throws Exception {
        var suspendido = datos.carga(100, true, true);
        UUID suspension = UUID.randomUUID();
        disposicion.solicitar(suspension, suspendido.tramite(), 1, "REVISION_DE_EXCEPCION", disposicion.ahora(), null);
        assertThatThrownBy(() -> despuesDelBloqueo(suspendido,
                () -> disposicion.decidir(suspension, APROBADA, 2, disposicion.ahora())))
                .isInstanceOf(ExecutionException.class).rootCause().hasMessageContaining("LAB_SUSPENSION_ACTIVA");
        assertThat(datos.evidencias(suspendido)).isZero();
        disposicion.levantar(suspension, 2, disposicion.ahora());
        assertThat(purgar(suspendido)).isEqualTo(suspendido.clave());

        var porRevisar = datos.carga(100, true, false);
        UUID autorizacion = UUID.randomUUID();
        assertThat(despuesDelBloqueo(porRevisar, () -> {
            var instante = disposicion.ahora();
            disposicion.revisar(porRevisar.tramite(), 2, instante, PROGRAMADA, "CONFORME", instante);
            disposicion.registrar(autorizacion, new Evento(porRevisar.tramite(), null, 2, "REVISION_CONFORME",
                    null, null), instante);
        })).isEqualTo(porRevisar.clave());
        assertThat(fixture.queryForObject("SELECT autorizacion_ref FROM legacy_evidencia_disposicion WHERE lote_ref=?",
                UUID.class, porRevisar.lote())).isEqualTo(autorizacion);
    }

    @Test
    void confirmaSoloUnaVezYRecuperaRespuestaPerdida() throws Exception {
        var lote = datos.carga(100, true, true);
        var historial = datos.historial(lote.tramite());
        var preparados = new CountDownLatch(2);
        try (var hilos = Executors.newFixedThreadPool(2)) {
            var uno = hilos.submit(() -> {
                preparados.countDown();
                assertThat(preparados.await(5, TimeUnit.SECONDS)).isTrue();
                purgar(lote);
                throw new IllegalStateException("RESPUESTA_PERDIDA_SIMULADA");
            });
            var dos = hilos.submit(() -> {
                preparados.countDown();
                assertThat(preparados.await(5, TimeUnit.SECONDS)).isTrue();
                return purgar(lote);
            });
            assertThatThrownBy(() -> uno.get(15, TimeUnit.SECONDS)).rootCause().hasMessage("RESPUESTA_PERDIDA_SIMULADA");
            assertThat(dos.get(15, TimeUnit.SECONDS)).isEqualTo(lote.clave());
        }
        assertThat(purgar(lote)).isEqualTo(lote.clave());
        assertThat(datos.filas(lote)).containsOnly(0L);
        assertThat(datos.historial(lote.tramite())).isEqualTo(historial);
        assertThat(datos.evidencias(lote)).isEqualTo(1);
        assertThat(fixture.queryForMap("""
                SELECT ejecutor_tecnico, operaciones_eliminadas, eventos_preparacion_eliminados
                FROM legacy_evidencia_disposicion WHERE lote_ref=?
                """, lote.lote())).containsEntry("ejecutor_tecnico", "legacy_4a_ejecutor")
                .containsEntry("operaciones_eliminadas", 1L).containsEntry("eventos_preparacion_eliminados", 2L);
    }

    @Test
    void revierteErroresYDesconexionAntesDeConfirmar() throws Exception {
        var transaccion = new TransactionTemplate(new DataSourceTransactionManager(ejecutor));
        for (String tabla : List.of("legacy_analisis", "legacy_evidencia_disposicion")) {
            var lote = datos.carga(100, true, true);
            var antes = datos.historial(lote.tramite());
            assertThatThrownBy(() -> transaccion.execute(s -> {
                sql.queryForObject("SELECT set_config('legacy_test.fallo_purga', ?, true)", String.class, tabla);
                return purgar(lote);
            })).rootCause().isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("23514"));
            datos.assertQueSeRevirtio(lote, antes);
            assertThat(purgar(lote)).isEqualTo(lote.clave());
        }
        var lote = datos.carga(100, true, true);
        var antes = datos.historial(lote.tramite());
        try (var conexion = ejecutor.getConnection(); var llamada = conexion.prepareStatement(PURGAR)) {
            conexion.setAutoCommit(false);
            llamada.setObject(1, lote.tramite());
            try (var filas = llamada.executeQuery()) {
                assertThat(filas.next()).isTrue();
            }
            conexion.abort(Runnable::run);
            assertThatThrownBy(conexion::commit).isInstanceOf(SQLException.class);
        }
        datos.assertQueSeRevirtio(lote, antes);
        assertThat(purgar(lote)).isEqualTo(lote.clave());
    }

    @Test
    void consultaSoloAgregadosConfigurables() throws Exception {
        String consulta = Files.readString(Path.of("../database/tests/legacy_3c4a_observabilidad.sql"));
        var antes = fixture.queryForMap(consulta, 75, 2);
        datos.carga(80, false, false);
        datos.carga(100, true, false);
        var programado = datos.carga(100, true, true);
        var suspendido = datos.carga(100, true, true);
        UUID suspension = UUID.randomUUID();
        disposicion.solicitar(suspension, suspendido.tramite(), 1, "REVISION_DE_EXCEPCION", disposicion.ahora(), null);
        disposicion.decidir(suspension, APROBADA, 2, disposicion.ahora());
        var inconsistente = datos.carga(100, true, true);
        fixture.update("UPDATE legacy_disposicion SET revisada_en=revisada_en - interval '1 hour' WHERE id=?",
                inconsistente.tramite());
        var despues = fixture.queryForMap(consulta, 75, 2);
        assertThat(despues).containsOnlyKeys("en_ventana","vencidos_sin_revision","programados_pendientes",
                "suspendidos","inconsistentes","retrasados");
        for (String clave : List.of("en_ventana","vencidos_sin_revision","suspendidos","inconsistentes","retrasados"))
            assertThat((Long) despues.get(clave) - (Long) antes.get(clave)).as(clave).isEqualTo(1L);
        assertThat((Long) despues.get("programados_pendientes") - (Long) antes.get("programados_pendientes")).isEqualTo(3L);
        assertThat((Long) fixture.queryForMap(consulta, 90, 2).get("en_ventana")).isZero();
        assertThat(datos.evidencias(programado)).isZero();
    }

    private UUID despuesDelBloqueo(Escenario lote, Runnable cambio) throws Exception {
        try (var hilo = Executors.newSingleThreadExecutor()) {
            var futuro = txFixture.execute(estado -> {
                disposicion.bloquearLote(lote.lote());
                var pendiente = hilo.submit(() -> purgar(lote));
                await().pollInSameThread().atMost(Duration.ofSeconds(8)).until(() -> {
                    fixture.execute("SELECT pg_stat_clear_snapshot()");
                    return fixture.queryForObject("""
                            SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                WHERE usename='legacy_4a_ejecutor' AND datname=current_database()
                                AND cardinality(pg_blocking_pids(pid))>0)
                            """, Boolean.class);
                });
                cambio.run();
                return pendiente;
            });
            return futuro.get(12, TimeUnit.SECONDS);
        }
    }

    private UUID purgar(Escenario lote) {
        return sql.queryForObject(PURGAR, UUID.class, lote.tramite());
    }

    private static void denegado(org.assertj.core.api.ThrowableAssert.ThrowingCallable accion) {
        assertThatThrownBy(accion).rootCause().isInstanceOfSatisfying(SQLException.class,
                error -> assertThat(error.getSQLState()).isEqualTo("42501"));
    }

    private static DriverManagerDataSource fuente(String rol, String variable) {
        return new DriverManagerDataSource(System.getProperty("legacy.purga.jdbc"), rol, System.getenv(variable));
    }
}
