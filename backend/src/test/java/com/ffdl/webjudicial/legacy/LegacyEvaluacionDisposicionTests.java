package com.ffdl.webjudicial.legacy;

import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Estado.PROGRAMADA;
import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.EstadoSuspension.APROBADA;
import static com.ffdl.webjudicial.legacy.service.LegacyEvaluacionDisposicion.Codigo.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Evento;
import com.ffdl.webjudicial.legacy.service.LegacyEvaluacionDisposicion;
import com.ffdl.webjudicial.legacy.service.LegacyEvaluacionDisposicion.Codigo;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.URI;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfSystemProperty(named = "legacy.purga.jdbc",
        matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy3c3a_[a-f0-9]{12}")
class LegacyEvaluacionDisposicionTests {
    private static final UUID PURGADO = UUID.fromString("00000000-0000-4000-a000-000000000001");

    private record Lote(UUID id, OffsetDateTime creado, OffsetDateTime limite) {}

    private final String url = System.getProperty("legacy.purga.jdbc");
    private final DriverManagerDataSource fuente = fuente(LegacyEvaluacionDisposicion.ROL_TECNICO,
            "LEGACY_EVALUADOR_PASSWORD");
    private final DriverManagerDataSource fuenteFixture = fuente("legacy_purga_fixture", "LEGACY_PURGA_FIXTURE_PASSWORD");
    private final JdbcTemplate fixture = new JdbcTemplate(fuenteFixture);
    private final LegacyDisposicionRepository disposiciones = new LegacyDisposicionRepository(fuenteFixture);
    private final SimpleMeterRegistry metricas = new SimpleMeterRegistry();
    private final LegacyEvaluacionDisposicion evaluador = new LegacyEvaluacionDisposicion(fuente, metricas);

    @Test
    void evaluaRetencionProgramacionRevisionYReferencias() {
        verificarDestino();
        comprobar(UUID.randomUUID(), LOTE_NO_ENCONTRADO);
        comprobar(lote(80, 90).id(), NO_VENCIDO);
        comprobar(lote(100, null).id(), SIN_PLAZO_RETENCION);
        comprobar(lote(100, 89).id(), ERROR_INTEGRIDAD);
        comprobar(lote(100, 90).id(), SIN_TRAMITE);
        Lote pendiente = lote(100, 90);
        abrir(pendiente);
        comprobar(pendiente.id(), SIN_REVISION);
        Lote futuro = lote(100, 90);
        programar(futuro, disposiciones.ahora().plusHours(2), true);
        comprobar(futuro.id(), NO_PROGRAMADO);
        Lote inconsistente = lote(100, 90);
        programar(inconsistente, inconsistente.limite(), false);
        comprobar(inconsistente.id(), ERROR_INTEGRIDAD);
        Lote listo = lote(100, 90);
        programar(listo, listo.limite(), true);
        comprobar(listo.id(), ELEGIBLE);
        comprobar(PURGADO, YA_PURGADO);
        assertThat(metricas.find("legacy.disposicion.evaluaciones").tag("resultado", "ELEGIBLE").counter().count())
                .isEqualTo(1);
        assertThat(metricas.getMeters()).allSatisfy(medidor ->
                assertThat(medidor.getId().getTags()).hasSize(1));
    }

    @Test
    void rechazaIdentidadesSinPermisosYProtegeColumnasYTablas() {
        verificarDestino();
        assertThat(new LegacyEvaluacionDisposicion(fuente("legacy_eval_sin_permisos", "LEGACY_EVAL_SIN_PERMISOS_PASSWORD"),
                null).evaluar(PURGADO).codigo()).isEqualTo(SIN_AUTORIZACION);
        assertThat(new LegacyEvaluacionDisposicion(fuenteFixture, null).evaluar(PURGADO).codigo())
                .isEqualTo(SIN_AUTORIZACION);
        var sql = new JdbcTemplate(fuente);
        for (String sentencia : List.of("SELECT sha256 FROM public.legacy_lote WHERE false",
                "SELECT cod_opera_original, des_client, mon_aproba FROM public.legacy_operacion_origen WHERE false",
                "SELECT * FROM public.usuarios WHERE false", "DELETE FROM public.legacy_lote WHERE false",
                "INSERT INTO public.legacy_evidencia_disposicion DEFAULT VALUES",
                "DELETE FROM public.casos WHERE false", "DELETE FROM public.demandados WHERE false",
                "DELETE FROM public.grupos WHERE false", "DELETE FROM public.actuaciones WHERE false",
                "DELETE FROM public.documentos WHERE false", "DELETE FROM public.auditoria WHERE false",
                "SELECT nextval('public.casos_id_seq')")) {
            assertThatThrownBy(() -> sql.execute(sentencia)).as(sentencia).rootCause()
                    .isInstanceOfSatisfying(SQLException.class, error -> assertThat(error.getSQLState()).isEqualTo("42501"));
        }
    }

    @Test
    void observaSuspensionesConfirmadasSinEscribirNiReutilizarEvaluaciones() throws Exception {
        verificarDestino();
        Lote lote = lote(100, 90);
        UUID tramite = programar(lote, lote.limite(), true);
        UUID solicitud = UUID.randomUUID();
        disposiciones.solicitar(solicitud, tramite, 1, "REVISION_DE_EXCEPCION", disposiciones.ahora(), null);
        comprobar(lote.id(), ELEGIBLE);
        var transaccion = new TransactionTemplate(new DataSourceTransactionManager(fuenteFixture));
        try (var hilos = Executors.newFixedThreadPool(2)) {
            transaccion.executeWithoutResult(estado -> {
                disposiciones.bloquearLote(lote.id());
                disposiciones.decidir(solicitud, APROBADA, 2, disposiciones.ahora());
                var primera = hilos.submit(() -> evaluador.evaluar(lote.id()));
                var segunda = hilos.submit(() -> evaluador.evaluar(lote.id()));
                try {
                    assertThat(primera.get(8, TimeUnit.SECONDS).codigo()).isEqualTo(ELEGIBLE);
                    assertThat(segunda.get(8, TimeUnit.SECONDS).codigo()).isEqualTo(ELEGIBLE);
                } catch (Exception error) {
                    throw new AssertionError("Las consultas deben usar el último estado confirmado", error);
                }
            });
            var primera = hilos.submit(() -> evaluador.evaluar(lote.id()));
            var segunda = hilos.submit(() -> evaluador.evaluar(lote.id()));
            assertThat(primera.get(8, TimeUnit.SECONDS).codigo()).isEqualTo(SUSPENSION_ACTIVA);
            assertThat(segunda.get(8, TimeUnit.SECONDS).codigo()).isEqualTo(SUSPENSION_ACTIVA);
        }
        disposiciones.levantar(solicitud, 2, disposiciones.ahora());
        comprobar(lote.id(), ELEGIBLE);
        assertThat(fixture.queryForObject("SELECT count(*) FROM legacy_disposicion_evento WHERE disposicion_id=?",
                Long.class, tramite)).isEqualTo(1);
        assertThat(fixture.queryForObject("SELECT count(*) FROM legacy_evidencia_disposicion WHERE lote_ref=?",
                Long.class, lote.id())).isZero();
        assertThat(fixture.queryForObject("SELECT estado FROM legacy_lote WHERE id=?", String.class, lote.id()))
                .isEqualTo("VIGENTE");
    }

    private void comprobar(UUID lote, Codigo codigo) {
        var resultado = evaluador.evaluar(lote);
        assertThat(resultado.codigo()).isEqualTo(codigo);
        assertThat(resultado.evaluadoEn()).isNotNull();
    }

    private Lote lote(int antiguedad, Integer diasRetencion) {
        UUID id = UUID.randomUUID();
        OffsetDateTime creado = disposiciones.ahora().minusDays(antiguedad);
        OffsetDateTime limite = diasRetencion == null ? null : creado.plusDays(diasRetencion);
        fixture.update("""
                INSERT INTO legacy_lote(id,propietario_id,fuente,sha256,tamano_bytes,creado_en,retener_hasta)
                VALUES (?,1,'EXCEL',sha256(convert_to(?, 'UTF8')),1,?,?)
                """, id, id.toString(), creado, limite);
        return new Lote(id, creado, limite);
    }

    private UUID abrir(Lote lote) {
        UUID tramite = UUID.randomUUID();
        disposiciones.abrir(tramite, lote.id(), UUID.randomUUID(), lote.creado().plusDays(75));
        return tramite;
    }

    private UUID programar(Lote lote, OffsetDateTime programada, boolean incluirEvento) {
        UUID tramite = abrir(lote);
        OffsetDateTime revisada = lote.creado().plusDays(76);
        disposiciones.revisar(tramite, 2, revisada, PROGRAMADA, "CONFORME", programada);
        if (incluirEvento)
            disposiciones.registrar(UUID.randomUUID(), new Evento(tramite, null, 2, "REVISION_CONFORME", null, null),
                    revisada);
        return tramite;
    }

    private DriverManagerDataSource fuente(String rol, String variable) {
        return new DriverManagerDataSource(url, rol, System.getenv(variable));
    }

    private void verificarDestino() {
        URI destino = URI.create(url.substring("jdbc:".length()));
        int puerto = destino.getPort();
        assertThat(puerto).isGreaterThan(1024).isNotIn(5432, 5433);
        assertThat(fixture.queryForObject("""
                SELECT current_database()=? AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=?
                    AND session_user='legacy_purga_fixture' AND current_setting('server_version_num')::int / 10000=17
                    AND EXISTS (SELECT 1 FROM legacy_test.purga_entorno
                                WHERE testigo=? AND iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port())
                """, Boolean.class, destino.getPath().substring(1), puerto,
                UUID.fromString(System.getenv("LEGACY_PURGA_TESTIGO")))).isTrue();
    }
}
