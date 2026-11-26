package com.ffdl.webjudicial.legacy;

import static com.ffdl.webjudicial.legacy.LegacyPreparacionTests.autenticar;
import static com.ffdl.webjudicial.legacy.LegacyPreparacionTests.verificarEstado;
import static com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository.Estado.*;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionService.Decision.*;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionService.Motivo.*;
import static com.ffdl.webjudicial.legacy.service.LegacyDisposicionService.Resultado.*;
import static org.assertj.core.api.Assertions.*;

import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository;
import com.ffdl.webjudicial.legacy.service.LegacyDisposicionService;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.server.ResponseStatusException;

final class LegacyDisposicionEscenarios {
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2026-09-01T08:00:00Z");
    private static final OffsetDateTime DIA_75 = INICIO.plusDays(75);
    private static final OffsetDateTime DIA_90 = INICIO.plusDays(90);

    private final DataSource ds;
    private final JdbcTemplate sql;
    private final AtomicReference<OffsetDateTime> reloj = new AtomicReference<>(DIA_75);
    private final AtomicReference<UUID> loteAutorizado = new AtomicReference<>();

    LegacyDisposicionEscenarios(DataSource ds) {
        this.ds = ds;
        this.sql = new JdbcTemplate(ds);
    }

    void registrar(AnnotationConfigApplicationContext ctx) {
        ctx.registerBean("disposicionAutorizada", LegacyDisposicionService.class,
                () -> new LegacyDisposicionService(ctx.getBean(LegacyPreparacionAcceso.class),
                        (actor, facultad, lote) -> lote.equals(loteAutorizado.get()) && switch (facultad) {
                            // Se permite intentar con el actor incorrecto para probar la validación de propietario.
                            case PROPIETARIO -> actor == 1 || actor == 2;
                            // El actor 1 permite verificar el bloqueo de autoaprobación aun con esta facultad.
                            case APROBADOR -> actor == 2 || actor == 1;
                            case REVISOR -> actor == 2 || actor == 4;
                            case EJECUTOR -> false;
                        }, new LegacyDisposicionRepository(ds) {
                            @Override public OffsetDateTime ahora() { return reloj.get(); }
                        }));
    }

    void verificar(AnnotationConfigApplicationContext ctx) throws Exception {
        var servicio = ctx.getBean("disposicionAutorizada", LegacyDisposicionService.class);
        var porDefecto = ctx.getBean("legacyDisposicionService", LegacyDisposicionService.class);
        UUID lote = lote();
        loteAutorizado.set(lote);
        autenticar(2, false);
        assertThatThrownBy(() -> porDefecto.abrir(lote)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> servicio.identificar(lote())).isInstanceOf(AccessDeniedException.class);
        reloj.set(DIA_75.minusNanos(1_000));
        assertThat(servicio.identificar(lote).enVentana()).isFalse();
        verificarEstado(409, () -> servicio.abrir(lote));
        reloj.set(DIA_75);
        assertThat(servicio.identificar(lote).enVentana()).isTrue();

        var abiertas = paralelo(2, () -> servicio.abrir(lote));
        assertThat(abiertas.getFirst()).isEqualTo(abiertas.getLast());
        var tramite = abiertas.getFirst();
        assertThat(tramite.estado()).isEqualTo(PENDIENTE_REVISION);
        assertThat(eventos(tramite.id(), "ABRIR")).isEqualTo(1);
        UUID ejecucion = sql.queryForObject("SELECT clave_ejecucion FROM legacy_disposicion WHERE id=?", UUID.class,
                tramite.id());
        UUID revision = UUID.randomUUID();
        servicio.revisar(lote, revision, CONFORME);
        servicio.revisar(lote, revision, CONFORME);
        assertThat(servicio.identificar(lote).tramite().estado()).isEqualTo(PROGRAMADA);
        assertThat(servicio.identificar(lote).tramite().programadaPara()).isEqualTo(DIA_90);
        assertThat(eventos(tramite.id(), "REVISION_CONFORME")).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT clave_ejecucion FROM legacy_disposicion WHERE id=?", UUID.class,
                tramite.id())).isEqualTo(ejecucion);

        verificarSuspensiones(servicio, lote, tramite.id());

        autenticar(2, true);
        assertThatThrownBy(() -> servicio.abrir(lote)).isInstanceOf(AccessDeniedException.class);
        autenticar(4, false);
        assertThatThrownBy(() -> servicio.abrir(lote)).isInstanceOf(DisabledException.class);
        autenticar(3, false);
        assertThatThrownBy(() -> servicio.abrir(lote)).isInstanceOf(AccessDeniedException.class);

        autenticar(2, false);
        UUID vencido = lote();
        loteAutorizado.set(vencido);
        reloj.set(DIA_90.minusNanos(1_000));
        var pendiente = servicio.abrir(vencido);
        assertThat(servicio.identificar(vencido).vencidaSinRevision()).isFalse();
        reloj.set(DIA_90);
        assertThat(servicio.identificar(vencido).vencidaSinRevision()).isTrue();
        assertThat(servicio.abrir(vencido).estado()).isEqualTo(PENDIENTE_DISPOSICION);
        servicio.abrir(vencido);
        assertThat(eventos(pendiente.id(), "VENCIDA_SIN_REVISION")).isEqualTo(1);
        servicio.revisar(vencido, UUID.randomUUID(), OBSERVADA);
        assertThat(servicio.identificar(vencido).vencidaSinRevision()).isTrue();
        reloj.set(DIA_90.plusMinutes(1));
        servicio.revisar(vencido, UUID.randomUUID(), CONFORME);
        assertThat(servicio.identificar(vencido).tramite().programadaPara()).isEqualTo(reloj.get());
        OffsetDateTime retencion = sql.queryForObject("SELECT retener_hasta FROM legacy_lote WHERE id=?",
                (rs, fila) -> rs.getObject(1, OffsetDateTime.class), vencido);
        assertThat(retencion).isEqualTo(DIA_90);

        verificarRollback(ctx, servicio);
        assertThatThrownBy(() -> sql.update("UPDATE legacy_disposicion_evento SET actor_id=actor_id"))
                .rootCause().isInstanceOfSatisfying(SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo("55000"));
        assertThat(sql.queryForList("SELECT row_to_json(e)::text FROM legacy_disposicion_evento e", String.class))
                .allSatisfy(evento -> assertThat(evento).doesNotContain("des_client", "cod_opera", "125.123456789"));
    }

    private void verificarSuspensiones(LegacyDisposicionService servicio, UUID lote, UUID tramite) throws Exception {
        verificarEstado(404, () -> servicio.solicitar(lote, UUID.randomUUID(), REVISION_DE_EXCEPCION, null));
        autenticar(1, false);
        UUID denegada = UUID.randomUUID();
        assertThat(servicio.solicitar(lote, denegada, REVISION_DE_EXCEPCION, null)).isEqualTo(denegada);
        assertThat(servicio.solicitar(lote, denegada, REVISION_DE_EXCEPCION, null)).isEqualTo(denegada);
        verificarEstado(409, () -> servicio.solicitar(lote, denegada, ORDEN_DE_CONSERVACION, null));
        assertThatThrownBy(() -> servicio.decidir(lote, denegada, UUID.randomUUID(), APROBAR))
                .isInstanceOf(AccessDeniedException.class);
        autenticar(2, false);
        assertThat(servicio.identificar(lote).suspensionActiva()).isFalse();
        servicio.decidir(lote, denegada, UUID.randomUUID(), DENEGAR);
        assertThat(estado(denegada)).isEqualTo("DENEGADA");

        autenticar(1, false);
        UUID aprobada = servicio.solicitar(lote, UUID.randomUUID(), ORDEN_DE_CONSERVACION, DIA_90);
        UUID independiente = servicio.solicitar(lote, UUID.randomUUID(), REVISION_DE_EXCEPCION, null);
        assertThat(estado(aprobada)).isEqualTo("SOLICITADA");
        autenticar(2, false);
        UUID aprobacion = UUID.randomUUID();
        var decisiones = paralelo(2, () -> {
            servicio.decidir(lote, aprobada, aprobacion, APROBAR);
            return true;
        });
        assertThat(decisiones).containsExactly(true, true);
        assertThat(estado(aprobada)).isEqualTo("APROBADA");
        assertThat(eventos(tramite, "APROBAR_SUSPENSION")).isEqualTo(1);
        verificarEstado(409, () -> servicio.decidir(lote, aprobada, UUID.randomUUID(), APROBAR));
        servicio.decidir(lote, independiente, UUID.randomUUID(), APROBAR);
        reloj.set(DIA_90.plusDays(1));
        assertThat(servicio.identificar(lote).suspensionActiva()).isTrue();
        UUID cierre = UUID.randomUUID();
        servicio.levantar(lote, aprobada, cierre);
        servicio.levantar(lote, aprobada, cierre);
        assertThat(estado(aprobada)).isEqualTo("LEVANTADA");
        assertThat(eventos(tramite, "LEVANTAR_SUSPENSION")).isEqualTo(1);
        assertThat(servicio.identificar(lote).suspensionActiva()).isTrue();
        servicio.levantar(lote, independiente, UUID.randomUUID());
        assertThat(servicio.identificar(lote).suspensionActiva()).isFalse();
    }

    private void verificarRollback(AnnotationConfigApplicationContext ctx, LegacyDisposicionService servicio) {
        UUID lote = lote();
        loteAutorizado.set(lote);
        var tx = new TransactionTemplate(ctx.getBean(DataSourceTransactionManager.class));
        verificarEstado(503, () -> tx.execute(status -> {
            sql.queryForObject("SELECT set_config('legacy_test.fallo', 'legacy_disposicion_evento', true)", String.class);
            return servicio.abrir(lote);
        }));
        assertThat(servicio.identificar(lote).tramite()).isNull();
        var tramite = servicio.abrir(lote);
        assertThat(eventos(tramite.id(), "ABRIR")).isEqualTo(1);
        UUID revision = UUID.randomUUID();
        verificarEstado(503, () -> tx.executeWithoutResult(status -> {
            sql.queryForObject("SELECT set_config('legacy_test.fallo', 'legacy_disposicion_evento', true)", String.class);
            servicio.revisar(lote, revision, CONFORME);
        }));
        assertThat(servicio.identificar(lote).tramite().estado()).isEqualTo(PENDIENTE_DISPOSICION);
        assertThat(eventos(tramite.id(), "REVISION_CONFORME")).isZero();
        servicio.revisar(lote, revision, CONFORME);
        assertThat(eventos(tramite.id(), "REVISION_CONFORME")).isEqualTo(1);
    }

    private UUID lote() {
        UUID id = UUID.randomUUID();
        sql.update("""
                INSERT INTO legacy_lote (id,propietario_id,fuente,sha256,tamano_bytes,creado_en,retener_hasta)
                VALUES (?,1,'EXCEL',decode(replace(?,'-','') || replace(?,'-',''),'hex'),1,?,?)
                """, id, id.toString(), id.toString(), INICIO, DIA_90);
        return id;
    }

    private long eventos(UUID tramite, String accion) {
        return sql.queryForObject("SELECT count(*) FROM legacy_disposicion_evento WHERE disposicion_id=? AND accion=?",
                Long.class, tramite, accion);
    }

    private String estado(UUID suspension) {
        return sql.queryForObject("SELECT estado FROM legacy_suspension WHERE id=?", String.class, suspension);
    }

    private static <T> List<T> paralelo(int actor, Callable<T> accion) throws Exception {
        var preparados = new CountDownLatch(2);
        Callable<T> concurrente = () -> {
            autenticar(actor, false);
            try {
                preparados.countDown();
                assertThat(preparados.await(5, TimeUnit.SECONDS)).isTrue();
                return accion.call();
            } finally {
                SecurityContextHolder.clearContext();
                RequestContextHolder.resetRequestAttributes();
            }
        };
        try (var executor = Executors.newFixedThreadPool(2)) {
            var primero = executor.submit(concurrente);
            var segundo = executor.submit(concurrente);
            return List.of(primero.get(15, TimeUnit.SECONDS), segundo.get(15, TimeUnit.SECONDS));
        }
    }
}
