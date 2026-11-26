package com.ffdl.webjudicial.legacy;

import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Estado.PROGRAMADA;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionPermisos.Facultad.*;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionService.Decision.APROBAR;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionService.Motivo.REVISION_DE_EXCEPCION;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionService.Resultado.CONFORME;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Evento;
import com.ffdl.webjudicial.legacy.service.LegacyDisposicionService;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso;
import java.math.BigDecimal;
import java.net.URI;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfSystemProperty(named = "legacy.purga.jdbc",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy3c3a_[a-f0-9]{12}")
class LegacyPurgaTests {
    record Escenario(UUID lote, long analisis, UUID tramite, UUID clave, UUID autorizacion) {}

    private final String url = System.getProperty("legacy.purga.jdbc");
    private final URI destino = URI.create(url.substring("jdbc:".length()));
    private final LegacyPurgaPrototipo.Entorno entorno = new LegacyPurgaPrototipo.Entorno(
            destino.getPath().substring(1), destino.getPort(), UUID.fromString(System.getenv("LEGACY_PURGA_TESTIGO")));
    private final DataSource fixtureDs = new DriverManagerDataSource(url, "legacy_purga_fixture",
            System.getenv("LEGACY_PURGA_FIXTURE_PASSWORD"));
    private final DataSource ejecutorDs = new DriverManagerDataSource(url, "legacy_purga_test",
            System.getenv("LEGACY_PURGA_EJECUTOR_PASSWORD"));
    private final JdbcTemplate fixture = new JdbcTemplate(fixtureDs);
    private final JdbcTemplate ejecutor = new JdbcTemplate(ejecutorDs);
    private final TransactionTemplate txFixture = new TransactionTemplate(new DataSourceTransactionManager(fixtureDs));
    private final TransactionTemplate txEjecutor = new TransactionTemplate(new DataSourceTransactionManager(ejecutorDs));
    private final LegacyDisposicionRepository disposicion = new LegacyDisposicionRepository(fixtureDs);
    private final LegacyPurgaPrototipo purga = new LegacyPurgaPrototipo(ejecutorDs, entorno, () -> {});

    @Test
    void eliminaContenidoYPermiteRecuperarElResultadoTrasRespuestaPerdida() {
        verificarDestino();
        var lote = carga(100, true, true);
        var intacto = carga(100, true, true);
        var antes = historial(lote.tramite());
        assertThatThrownBy(() -> {
            purga.purgar(lote.lote(), lote.clave());
            throw new IllegalStateException("Respuesta perdida después de confirmar");
        }).hasMessage("Respuesta perdida después de confirmar");
        var resultado = purga.purgar(lote.lote(), lote.clave());
        assertThat(resultado.autorizacion()).isEqualTo(lote.autorizacion());
        assertThat(resultado.politica()).isEqualTo("RETENCION_90D_V1");
        assertThat(resultado.ejecutor()).isEqualTo("legacy_purga_test");
        assertThat(resultado.confirmada().getOffset().getTotalSeconds()).isZero();
        assertThat(List.of(resultado.analisis(), resultado.operaciones(), resultado.incidencias(), resultado.revisiones(),
                resultado.eventos())).containsExactly(1L, 1L, 1L, 1L, 2L);
        assertThat(filas(lote)).containsOnly(0L);
        assertThat(filas(intacto)).containsExactly(1L, 1L, 1L, 1L, 1L, 2L);
        assertThat(historial(lote.tramite())).isEqualTo(antes);
        assertThat(fixture.queryForObject("SELECT lote_id IS NULL FROM legacy_disposicion WHERE id=?", Boolean.class,
                lote.tramite())).isTrue();
        assertThat(fixture.queryForObject("SELECT row_to_json(e)::text FROM legacy_evidencia_disposicion e WHERE lote_ref=?",
                String.class, lote.lote())).doesNotContain("Cliente Sintético", "CR-SINT", "821.2319", "sha256",
                        "2026-01-02", "xlsx");
        assertThatThrownBy(() -> purga.purgar(intacto.lote(), lote.clave()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Escenario");
    }

    @Test
    void rechazaDestinoIdentidadEscenarioVigenciaYTramitesPendientes() {
        verificarDestino();
        var vigente = carga(80, true, true);
        assertThatThrownBy(() -> purga.purgar(vigente.lote(), vigente.clave())).hasMessageContaining("vencimiento");
        var pendiente = carga(100, true, false);
        assertThatThrownBy(() -> purga.purgar(pendiente.lote(), pendiente.clave())).hasMessageContaining("pendiente");
        disposicion.registrarVencimiento(pendiente.tramite());
        assertThatThrownBy(() -> purga.purgar(pendiente.lote(), pendiente.clave())).hasMessageContaining("pendiente");
        var sinTramite = carga(100, false, false);
        assertThatThrownBy(() -> purga.purgar(sinTramite.lote(), sinTramite.clave())).hasMessageContaining("pendiente");
        var futura = carga(100, true, true);
        fixture.update("UPDATE legacy_disposicion SET programada_para=clock_timestamp()+interval '1 hour' WHERE id=?",
                futura.tramite());
        assertThatThrownBy(() -> purga.purgar(futura.lote(), futura.clave())).hasMessageContaining("pendiente");
        var noAutorizada = carga(100, true, true, false);
        assertThatThrownBy(() -> purga.purgar(noAutorizada.lote(), noAutorizada.clave())).hasMessageContaining("Escenario");
        var otroTestigo = new LegacyPurgaPrototipo.Entorno(entorno.base(), entorno.puerto(), UUID.randomUUID());
        assertThatThrownBy(() -> new LegacyPurgaPrototipo(ejecutorDs, otroTestigo, () -> {})
                .purgar(pendiente.lote(), pendiente.clave())).hasMessageContaining("Entorno");
        assertThatThrownBy(() -> new LegacyPurgaPrototipo(fixtureDs, entorno, () -> {})
                .purgar(pendiente.lote(), pendiente.clave())).hasMessageContaining("Entorno");
        assertThat(evidencias(pendiente)).isZero();
        comprobarPrivilegios();
    }

    @Test
    void serializaPurgaYTramitesConcurrentes() throws Exception {
        verificarDestino();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var doble = carga(100, true, true);
            var listos = new CountDownLatch(2);
            java.util.concurrent.Callable<LegacyPurgaPrototipo.Evidencia> intento = () -> {
                listos.countDown();
                assertThat(listos.await(5, TimeUnit.SECONDS)).isTrue();
                return purga.purgar(doble.lote(), doble.clave());
            };
            var primero = executor.submit(intento);
            var segundo = executor.submit(intento);
            assertThat(primero.get(15, TimeUnit.SECONDS)).isEqualTo(segundo.get(15, TimeUnit.SECONDS));
            assertThat(evidencias(doble)).isEqualTo(1);
        }

        var solicitada = carga(100, true, true);
        var actor = new AtomicInteger(1);
        var servicio = servicio(solicitada, actor);
        assertThat(enEspera(solicitada, () ->
                servicio.solicitar(solicitada.lote(), UUID.randomUUID(), REVISION_DE_EXCEPCION, null))).isNotNull();
        assertThat(evidencias(solicitada)).isEqualTo(1);

        var suspendida = carga(100, true, true);
        var servicioSuspension = servicio(suspendida, actor);
        UUID suspension = txFixture.execute(s -> servicioSuspension.solicitar(suspendida.lote(), UUID.randomUUID(),
                REVISION_DE_EXCEPCION, null));
        actor.set(2);
        assertThatThrownBy(() -> enEspera(suspendida, () ->
                servicioSuspension.decidir(suspendida.lote(), suspension, UUID.randomUUID(), APROBAR)))
                .isInstanceOf(ExecutionException.class).hasRootCauseMessage("Trámite pendiente, no autorizado o suspendido");
        assertThatThrownBy(() -> purga.purgar(suspendida.lote(), suspendida.clave())).hasMessageContaining("suspendido");
        assertThat(evidencias(suspendida)).isZero();
        assertThat(filas(suspendida)).containsExactly(1L, 1L, 1L, 1L, 1L, 2L);

        var porRevisar = carga(100, true, false);
        var servicioRevision = servicio(porRevisar, actor);
        UUID revision = UUID.randomUUID();
        var purgada = enEspera(porRevisar, () -> servicioRevision.revisar(porRevisar.lote(), revision, CONFORME));
        assertThat(purgada.autorizacion()).isEqualTo(revision);
        assertThat(evidencias(porRevisar)).isEqualTo(1);
    }

    @Test
    void revierteSiFallaElBorradoLaEvidenciaOSePierdeLaConexion() {
        verificarDestino();
        for (String tabla : List.of("legacy_analisis", "legacy_evidencia_disposicion")) {
            var lote = carga(100, true, true);
            var antes = historial(lote.tramite());
            assertThatThrownBy(() -> txEjecutor.execute(status -> {
                ejecutor.queryForObject("SELECT set_config('legacy_test.fallo_purga', ?, true)", String.class, tabla);
                return purga.purgar(lote.lote(), lote.clave());
            })).isInstanceOf(DataIntegrityViolationException.class).hasRootCauseInstanceOf(SQLException.class);
            assertQueSeRevirtio(lote, antes);
            assertThat(purga.purgar(lote.lote(), lote.clave())).isNotNull();
        }
        var lote = carga(100, true, true);
        var antes = historial(lote.tramite());
        var desconectada = new LegacyPurgaPrototipo(ejecutorDs, entorno, () -> {
            try {
                DataSourceUtils.getConnection(ejecutorDs).abort(Runnable::run);
            } catch (SQLException e) {
                throw new IllegalStateException("No se pudo simular el cierre JDBC", e);
            }
        });
        assertThatThrownBy(() -> desconectada.purgar(lote.lote(), lote.clave()))
                .hasRootCauseInstanceOf(SQLException.class);
        assertQueSeRevirtio(lote, antes);
        assertThat(purga.purgar(lote.lote(), lote.clave())).isNotNull();
    }

    private LegacyPurgaPrototipo.Evidencia enEspera(Escenario lote, Runnable cambio) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pendiente = txFixture.execute(status -> {
                disposicion.bloquearLote(lote.lote());
                var futuro = executor.submit(() -> purga.purgar(lote.lote(), lote.clave()));
                await().pollInSameThread().atMost(Duration.ofSeconds(8)).until(() -> {
                    fixture.execute("SELECT pg_stat_clear_snapshot()");
                    return fixture.queryForObject("""
                                SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                    WHERE usename='legacy_purga_test' AND datname=current_database()
                                    AND cardinality(pg_blocking_pids(pid))>0)
                                """, Boolean.class);
                });
                cambio.run();
                return futuro;
            });
            return pendiente.get(12, TimeUnit.SECONDS);
        }
    }

    private LegacyDisposicionService servicio(Escenario lote, AtomicInteger actor) {
        var acceso = mock(LegacyPreparacionAcceso.class);
        when(acceso.exigirAdminReal()).thenAnswer(invocacion -> actor.get());
        return new LegacyDisposicionService(acceso, (id, facultad, ref) -> ref.equals(lote.lote())
                && (id == 1 && facultad == PROPIETARIO || id == 2 && (facultad == REVISOR || facultad == APROBADOR)),
                disposicion);
    }

    Escenario carga(int antiguedad, boolean tramitar, boolean conforme) {
        return carga(antiguedad, tramitar, conforme, true);
    }

    Escenario carga(int antiguedad, boolean tramitar, boolean conforme, boolean permitirRetirarEventos) {
        return txFixture.execute(status -> {
            UUID lote = UUID.randomUUID();
            UUID tramite = UUID.randomUUID();
            UUID clave = UUID.randomUUID();
            UUID autorizacion = UUID.randomUUID();
            OffsetDateTime creado = disposicion.ahora().minusDays(antiguedad);
            OffsetDateTime limite = creado.plusDays(90);
            fixture.update("""
                    INSERT INTO legacy_lote(id,propietario_id,fuente,sha256,tamano_bytes,creado_en,retener_hasta)
                    VALUES (?,1,'EXCEL',sha256(convert_to(?, 'UTF8')),1,?,?)
                    """, lote, lote.toString(), creado, limite);
            long analisis = fixture.queryForObject("""
                    INSERT INTO legacy_analisis(lote_id,numero,version_lector,version_reglas,huella_configuracion,
                        actor_id,archivo_valido,total_filas,filas_v_elegibles,filas_v_invalidas,filas_f_excluidas,
                        filas_f_invalidas,filas_indicador_invalido)
                    VALUES (?,1,'TEST','TEST',sha256(convert_to('TEST','UTF8')),1,true,1,1,0,0,0,0) RETURNING id
                    """, Long.class, lote);
            fixture.update("""
                    INSERT INTO legacy_operacion_origen(analisis_id,fila_excel,validacion,cod_opera_original,
                        cod_opera_normalizado,des_client,mon_aproba,fch_ultpag,presencia)
                    VALUES (?,2,'ELIGIBLE','CR-SINT','CR-SINT','Cliente Sintético',?,DATE '2026-01-02','{}')
                    """, analisis, new BigDecimal("821.2319"));
            fixture.update("""
                    INSERT INTO legacy_incidencia(analisis_id,fila_excel,clase,severidad,codigo)
                    VALUES (?,2,'VALIDACION','WARNING','PRUEBA')
                    """, analisis);
            fixture.update("INSERT INTO legacy_revision(analisis_id,fila_excel,estado) VALUES (?,2,'BLOQUEADA')", analisis);
            fixture.update("""
                    INSERT INTO legacy_evento(lote_id,analisis_id,actor_id,accion) VALUES (?,?,1,'GUARDAR_LOTE')
                    """, lote, analisis);
            fixture.update("""
                    INSERT INTO legacy_evento(lote_id,analisis_id,fila_excel,actor_id,accion)
                    VALUES (?,?,2,1,'CONSULTAR_DETALLE')
                    """, lote, analisis);
            if (tramitar) {
                disposicion.abrir(tramite, lote, clave, creado.plusDays(75));
                disposicion.registrar(UUID.randomUUID(), new Evento(tramite, null, 2, "ABRIR", null, null),
                        creado.plusDays(75));
            }
            if (conforme) {
                disposicion.revisar(tramite, 2, creado.plusDays(76), PROGRAMADA, "CONFORME", limite);
                disposicion.registrar(autorizacion, new Evento(tramite, null, 2, "REVISION_CONFORME", null, null),
                        creado.plusDays(76));
            }
            fixture.update("INSERT INTO legacy_test.purga_autorizada VALUES (?,?,?)", lote, clave, permitirRetirarEventos);
            return new Escenario(lote, analisis, tramite, clave, autorizacion);
        });
    }

    void verificarDestino() {
        assertThat(fixture.queryForObject("""
                SELECT current_database()=? AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=?
                    AND session_user='legacy_purga_fixture' AND current_setting('server_version_num')::int / 10000=17
                    AND EXISTS (SELECT 1 FROM legacy_test.purga_entorno
                                WHERE testigo=? AND iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port())
                """, Boolean.class, entorno.base(), entorno.puerto(), entorno.testigo())).isTrue();
    }

    private void comprobarPrivilegios() {
        for (String sentencia : List.of("DELETE FROM public.casos WHERE false",
                "UPDATE public.demandados SET nombre='Sintetico' WHERE false",
                "DELETE FROM public.legacy_disposicion WHERE false",
                "DELETE FROM public.legacy_disposicion_evento WHERE false",
                "UPDATE public.legacy_evidencia_disposicion SET resultado=resultado WHERE false",
                "SELECT des_client, mon_aproba FROM public.legacy_operacion_origen WHERE false",
                "SELECT sha256 FROM public.legacy_lote WHERE false",
                "SELECT nextval('public.casos_id_seq')", "SELECT nextval('public.legacy_evento_id_seq')")) {
            assertThatThrownBy(() -> ejecutor.execute(sentencia)).as(sentencia).hasRootCauseInstanceOf(SQLException.class)
                    .rootCause().isInstanceOfSatisfying(SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo("42501"));
        }
    }

    void assertQueSeRevirtio(Escenario lote, List<String> historialAnterior) {
        assertThat(filas(lote)).containsExactly(1L, 1L, 1L, 1L, 1L, 2L);
        assertThat(evidencias(lote)).isZero();
        assertThat(historial(lote.tramite())).isEqualTo(historialAnterior);
        UUID loteAsociado = fixture.queryForObject("SELECT lote_id FROM legacy_disposicion WHERE id=?", UUID.class, lote.tramite());
        assertThat(loteAsociado).isEqualTo(lote.lote());
    }

    List<Long> filas(Escenario lote) {
        return fixture.queryForObject("""
                SELECT (SELECT count(*) FROM legacy_lote WHERE id=?),
                       (SELECT count(*) FROM legacy_analisis WHERE lote_id=?),
                       (SELECT count(*) FROM legacy_operacion_origen WHERE analisis_id=?),
                       (SELECT count(*) FROM legacy_incidencia WHERE analisis_id=?),
                       (SELECT count(*) FROM legacy_revision WHERE analisis_id=?),
                       (SELECT count(*) FROM legacy_evento WHERE lote_id=?)
                """, (rs, fila) -> List.of(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                rs.getLong(6)), lote.lote(), lote.lote(), lote.analisis(), lote.analisis(), lote.analisis(), lote.lote());
    }

    List<String> historial(UUID tramite) {
        return fixture.queryForList("""
                SELECT row_to_json(e)::text FROM legacy_disposicion_evento e WHERE disposicion_id=? ORDER BY comando_id
                """, String.class, tramite);
    }

    long evidencias(Escenario lote) {
        return fixture.queryForObject("SELECT count(*) FROM legacy_evidencia_disposicion WHERE lote_ref=?", Long.class,
                lote.lote());
    }
}
