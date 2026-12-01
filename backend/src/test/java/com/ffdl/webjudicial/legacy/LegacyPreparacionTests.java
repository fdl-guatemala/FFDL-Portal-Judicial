package com.ffdl.webjudicial.legacy;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConfig;
import com.ffdl.webjudicial.legacy.repository.LegacyEventoRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository;
import com.ffdl.webjudicial.legacy.service.*;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

class LegacyPreparacionTests {
    private static final Instant AHORA = Instant.parse("2026-11-23T12:00:00Z");
    private static final ThreadLocal<Map.Entry<String, String>> AJUSTE_FINANCIERO = new ThreadLocal<>();

    @Test
    void configuracionDeshabilitadaPorDefecto() {
        new ApplicationContextRunner().withUserConfiguration(LegacyPreparacionConfig.class)
                .withPropertyValues("legacy.preview.enabled=true")
                .run(context -> assertThat(context).doesNotHaveBean(LegacyPreparacionService.class)
                        .doesNotHaveBean(LegacyDisposicionService.class));
    }

    @Test
    @EnabledIfSystemProperty(named = "legacy.test.jdbc",
            matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/legacy(3b[23]|3c1)_[a-f0-9]{12}")
    void guardadoAisladoEnPostgres17() throws Exception {
        String url = System.getProperty("legacy.test.jdbc");
        var destino = java.net.URI.create(url.substring("jdbc:".length()));
        assertThat(destino.getPort()).isGreaterThan(1024).isNotIn(5432, 5433);
        var ds = new DriverManagerDataSource(url, "legacy_writer", System.getenv("LEGACY_3B2_TEST_PASSWORD"));
        var sql = new JdbcTemplate(ds);
        var principal = new DriverManagerDataSource(url, "legacy_auth", System.getenv("LEGACY_3D3_AUTH_PASSWORD"));
        var identidadSql = new JdbcTemplate(principal);
        assertThat(identidadSql.queryForObject("select current_user", String.class)).isEqualTo("legacy_auth");
        assertThat(sql.queryForObject("select current_database() || '|' || current_user || '|' || inet_server_port()",
                String.class)).isEqualTo(destino.getPath().substring(1) + "|legacy_writer|" + destino.getPort());
        assertThat(sql.queryForObject("show server_version", String.class)).startsWith("17.");
        assertThat(sql.queryForObject("""
                SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND c.relkind='r' AND c.relname NOT LIKE 'legacy_%'
                AND CASE WHEN c.relkind='r' THEN has_table_privilege(c.oid, 'INSERT,UPDATE,DELETE,TRUNCATE') ELSE false END
                """, Long.class)).isZero();
        assertThat(sql.queryForObject("""
                SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND c.relkind='S' AND c.relname NOT LIKE 'legacy_%'
                AND CASE WHEN c.relkind='S' THEN has_sequence_privilege(c.oid, 'USAGE,UPDATE') ELSE false END
                """, Long.class)).isZero();

        var reloj = mock(Clock.class);
        when(reloj.instant()).thenReturn(AHORA);
        var usuarios = mock(UsuarioRepository.class);
        var revocado = new AtomicBoolean();
        when(usuarios.findById(anyInt())).thenAnswer(call -> identidadSql.query("""
                SELECT u.id,u.activo,r.id AS rol_id,r.nombre FROM usuarios u JOIN roles r ON r.id=u.rol_id
                WHERE u.id=?
                """, (rs, i) -> {
            var usuario = mock(Usuario.class);
            var rol = mock(Rol.class);
            when(usuario.getId()).thenReturn(rs.getInt("id"));
            when(usuario.isActivo()).thenReturn(rs.getBoolean("activo"));
            when(usuario.getRol()).thenReturn(rol);
            when(rol.getId()).thenReturn(rs.getInt("rol_id"));
            when(rol.getNombre()).thenReturn(rs.getInt("id") == 1 && revocado.get()
                    ? "Auditoria" : rs.getString("nombre"));
            return usuario;
        }, call.<Integer>getArgument(0)).stream().findFirst());
        var identidad = new UsuarioSecurityService(usuarios);
        var sesiones = mock(SesionService.class);
        doCallRealMethod().when(sesiones).monitorContexto(any());
        when(sesiones.validar(any())).thenAnswer(call -> {
            var session = call.<jakarta.servlet.http.HttpSession>getArgument(0);
            if (!(session.getAttribute("actor") instanceof Integer actor))
                throw new BadCredentialsException("Sesion invalida");
            return new SesionResponse(identidad.porId(actor), AHORA.plusSeconds(3600), false);
        });
        var contextos = mock(VistaPreviaService.class);
        when(contextos.estado(any())).thenAnswer(call ->
                call.<jakarta.servlet.http.HttpSession>getArgument(0).getAttribute("contexto"));
        doCallRealMethod().when(contextos).exigirRevision(any(), any());
        doCallRealMethod().when(contextos).exigirContextoRealVigente(any(), any());
        var store = new LegacyPreviewStore(reloj, 24, 2_000_000);
        var reader = new LegacyExcelReader(new LegacyValidator());
        var preview = new LegacyPreviewService(reader, store, LegacyCaptura.sha256(new byte[]{1}));
        try (var ctx = new AnnotationConfigApplicationContext()) {
            ctx.getEnvironment().setActiveProfiles("legacy-preparacion-lab");
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("prueba",
                    Map.of("legacy.preview.enabled","true","legacy.preparacion.enabled","true")));
            ctx.register(Transacciones.class, LegacyPreparacionConfig.class);
            ctx.registerBean("dataSource", DataSource.class, () -> principal, bean -> bean.setPrimary(true));
            ctx.registerBean("legacyPreparacionDataSource", DataSource.class, () -> ds);
            ctx.registerBean("transactionManager", DataSourceTransactionManager.class,
                    () -> new DataSourceTransactionManager(principal));
            ctx.registerBean("legacyPreparacionTransactionManager", DataSourceTransactionManager.class,
                    () -> new DataSourceTransactionManager(ds) {
                        @Override
                        protected void prepareTransactionalConnection(java.sql.Connection conexion,
                                org.springframework.transaction.TransactionDefinition definicion) throws SQLException {
                            super.prepareTransactionalConnection(conexion, definicion);
                            var ajuste = AJUSTE_FINANCIERO.get();
                            if (ajuste == null) return;
                            try (var sentencia = conexion.prepareStatement("select set_config(?, ?, true)")) {
                                sentencia.setString(1, ajuste.getKey());
                                sentencia.setString(2, ajuste.getValue());
                                sentencia.execute();
                            }
                        }
                    }, bean -> bean.setPrimary(true));
            ctx.registerBean(JdbcTemplate.class, () -> identidadSql);
            ctx.registerBean(SesionService.class, () -> sesiones);
            ctx.registerBean(VistaPreviaService.class, () -> contextos);
            ctx.registerBean(LegacyPreviewStore.class, () -> store);
            ctx.registerBean("fallo", LegacyPreparacionService.class,
                    () -> new LegacyPreparacionService(ctx.getBean(LegacyPreparacionAcceso.class), store, new LegacyCapturaMapper(),
                            new LegacyPreparacionRepository(ds), new LegacyEventoRepository(ds) {
                                @Override public void registrarGuardado(UUID lote, long analisis, int actor) {
                                    super.registrarGuardado(lote, analisis, -1);
                                }
                            }, ctx.getBean(DataSourceTransactionManager.class)));
            var instante = new AtomicReference<OffsetDateTime>();
            ctx.registerBean("relojControlado", LegacyPreparacionService.class,
                    () -> new LegacyPreparacionService(ctx.getBean(LegacyPreparacionAcceso.class), store,
                            new LegacyCapturaMapper(), new LegacyPreparacionRepository(ds) {
                                @Override protected OffsetDateTime ahora() {
                                    return instante.get();
                                }
                            }, new LegacyEventoRepository(ds), ctx.getBean(DataSourceTransactionManager.class)));
            LegacyDisposicionEscenarios disposicion = new LegacyDisposicionEscenarios(ds);
            if (Boolean.getBoolean("legacy.test.disposicion")) disposicion.registrar(ctx);
            ctx.refresh();
            var servicio = ctx.getBean("legacyPreparacionService", LegacyPreparacionService.class);
            var fallo = ctx.getBean("fallo", LegacyPreparacionService.class);
            var archivo = xlsx("00017");
            var vista = preview.create(1, archivo);
            var otraVista = preview.create(1, archivo);
            assertThat(vista.totalRows()).isEqualTo(6);
            assertThat(List.of(vista.eligible(), vista.excluded(), vista.invalid())).containsExactly(1,1,4);
            var puerta = new CountDownLatch(2);
            UUID loteInicial;
            try (var executor = Executors.newFixedThreadPool(2)) {
                var uno = executor.submit(() -> guardarConcurrente(servicio, 1, vista.id(), puerta));
                var dos = executor.submit(() -> guardarConcurrente(servicio, 1, otraVista.id(), puerta));
                var primero = uno.get(20, TimeUnit.SECONDS);
                var segundo = dos.get(20, TimeUnit.SECONDS);
                assertThat(primero.loteId()).isEqualTo(segundo.loteId());
                assertThat(primero.analisisId()).isEqualTo(segundo.analisisId());
                assertThat(primero.nuevo()).isNotEqualTo(segundo.nuevo());
                loteInicial = primero.loteId();
            }
            autenticar(1, false);
            var fechasIniciales = fechas(sql, loteInicial);
            assertThat(Duration.between(fechasIniciales.getFirst(), fechasIniciales.getLast())).isEqualTo(Duration.ofDays(90));
            assertThat(servicio.guardar(otraVista.id()).nuevo()).isFalse();
            assertThat(fechas(sql, loteInicial)).isEqualTo(fechasIniciales);
            assertThat(total(sql, "legacy_evento")).isEqualTo(1);
            assertThat(total(sql, "legacy_operacion_origen")).isEqualTo(2);
            assertThat(total(sql, "legacy_revision")).isEqualTo(2);
            assertThat(sql.queryForMap("select * from legacy_analisis")).containsAllEntriesOf(Map.of(
                    "total_filas",6,"filas_v_elegibles",1,"filas_v_invalidas",1,"filas_f_excluidas",1,
                    "filas_f_invalidas",1,"filas_indicador_invalido",2));
            assertThat(sql.queryForObject("select errores_f->>'DUPLICATE_OR_AMBIGUOUS_CODE' from legacy_analisis",
                    String.class)).isEqualTo("1");
            assertThat(sql.queryForObject("select count(*) from legacy_incidencia where codigo='DUPLICATE_OR_AMBIGUOUS_CODE'",
                    Long.class)).isEqualTo(1);
            assertThat(sql.queryForMap("""
                    select cod_opera_original, cap_mora, mon_aproba, int_mora, des_client,
                           presencia->>'cap_mora' as cero, presencia->>'int_mora' as vacio,
                           presencia->>'codcre_mig' as columna, fecha.fch_ultpag as fecha,
                           presencia->>'fch_evento' as marcador
                    from legacy_operacion_origen fecha where fila_excel=2
                    """)).containsEntry("cap_mora",new BigDecimal("0.0000"))
                    .containsEntry("mon_aproba",new BigDecimal("125.1234567890123456789"))
                    .containsEntry("cod_opera_original","00017").containsEntry("int_mora",null)
                    .containsEntry("des_client","Cliente de prueba").containsEntry("cero","EXPLICIT_ZERO")
                    .containsEntry("vacio","EMPTY_CELL").containsEntry("columna","COLUMN_ABSENT")
                    .containsEntry("marcador","ABSENT_MARKER")
                    .containsEntry("fecha",java.sql.Date.valueOf("2026-11-23"));
            assertThat(sql.queryForObject("select presencia->>'monto_cuot' from legacy_operacion_origen where fila_excel=3",
                    String.class)).isEqualTo("INVALID");
            var invalido = preview.create(1, new MockMultipartFile("file", new byte[]{1}));
            assertThatThrownBy(() -> servicio.guardar(invalido.id())).isInstanceOfSatisfying(ResponseStatusException.class,
                    ex -> assertThat(ex.getStatusCode().value()).isEqualTo(422));
            autenticar(2, false);
            assertThatThrownBy(() -> servicio.guardar(vista.id())).isInstanceOfSatisfying(ResponseStatusException.class,
                    ex -> assertThat(ex.getStatusCode().value()).isEqualTo(404));
            autenticar(1, true);
            assertThatThrownBy(() -> servicio.guardar(vista.id())).isInstanceOf(AccessDeniedException.class);
            autenticar(3, false);
            assertThatThrownBy(() -> servicio.guardar(vista.id())).isInstanceOf(AccessDeniedException.class);
            autenticar(4, false);
            assertThatThrownBy(() -> servicio.guardar(vista.id())).isInstanceOf(DisabledException.class);
            autenticar(1, false);
            var vistaNueva = preview.create(1,xlsx("00018"));
            var antes = conteos(sql);
            assertThatThrownBy(() -> fallo.guardar(vistaNueva.id())).isInstanceOfSatisfying(ResponseStatusException.class,
                    ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
            assertThat(conteos(sql)).isEqualTo(antes);
            assertThat(servicio.guardar(vistaNueva.id()).nuevo()).isTrue();
            var sinCaptura = new LegacyPreviewService(reader, store).create(1, archivo);
            assertThat(sinCaptura.eligible()).isEqualTo(1);
            assertThatThrownBy(() -> servicio.guardar(sinCaptura.id())).isInstanceOf(ResponseStatusException.class);
            if (!destino.getPath().startsWith("/legacy3b2_")) {
                verificarPermisosJudiciales(sql);
                var logger = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
                var registro = new ListAppender<ILoggingEvent>();
                registro.start();
                logger.addAppender(registro);
                try {
                    verificarEscenariosAvanzados(servicio, preview, store, reader, sql, archivo, vista.id(), revocado);
                    assertThat(registro.list).allSatisfy(evento -> {
                        var causa = evento.getThrowableProxy();
                        assertThat(evento.getFormattedMessage() + (causa == null ? "" : ThrowableProxyUtil.asString(causa)))
                                .doesNotContain("Cliente de prueba", "125.1234567890123456789", "example.test");
                    });
                } finally {
                    logger.detachAppender(registro);
                    registro.stop();
                }
            }
            if (destino.getPath().startsWith("/legacy3c1_")) {
                verificarRetencion(ctx, servicio, preview, sql,
                        vista.id(), loteInicial, fechasIniciales, instante, revocado);
                verificarSesionInvalidada(ctx, usuarios, identidad, contextos, reloj);
            }
            if (Boolean.getBoolean("legacy.test.disposicion")) disposicion.verificar(ctx);
            when(reloj.instant()).thenReturn(AHORA.plusSeconds(1800));
            assertThatThrownBy(() -> servicio.guardar(vista.id())).isInstanceOfSatisfying(ResponseStatusException.class,
                    ex -> assertThat(ex.getStatusCode().value()).isEqualTo(404));
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    private static void verificarPermisosJudiciales(JdbcTemplate sql) {
        for (String tabla : List.of("casos", "demandados", "grupos", "actuaciones", "documentos", "auditoria")) {
            verificarPrivilegioDenegado(() -> sql.update("DELETE FROM public." + tabla + " WHERE false"));
        }
        verificarPrivilegioDenegado(() -> sql.queryForObject("select nextval('public.casos_id_seq')", Long.class));
    }

    private static void verificarPrivilegioDenegado(org.assertj.core.api.ThrowableAssert.ThrowingCallable accion) {
        assertThatThrownBy(accion).rootCause().isInstanceOfSatisfying(SQLException.class,
                error -> assertThat(error.getSQLState()).isEqualTo("42501"));
    }

    private static LegacyPreparacionService.Guardado guardarConcurrente(
            LegacyPreparacionService servicio, int propietario, UUID vista, CountDownLatch puerta)
            throws InterruptedException {
        autenticar(propietario, false);
        try {
            puerta.countDown();
            assertThat(puerta.await(5, TimeUnit.SECONDS)).isTrue();
            return servicio.guardar(vista);
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    private static void verificarEscenariosAvanzados(
            LegacyPreparacionService servicio, LegacyPreviewService preview,
            LegacyPreviewStore store, LegacyExcelReader reader, JdbcTemplate sql, MockMultipartFile archivo,
            UUID vistaOriginal, AtomicBoolean revocado) throws Exception {
        var loteOriginal = servicio.guardar(vistaOriginal);
        var distintoA = preview.create(1, xlsx("00021")).id();
        var distintoB = preview.create(1, xlsx("00022")).id();
        var otros = guardarEnParalelo(servicio, 1, distintoA, 1, distintoB);
        assertThat(otros).extracting(LegacyPreparacionService.Guardado::loteId).doesNotHaveDuplicates();
        assertThat(otros).allMatch(LegacyPreparacionService.Guardado::nuevo);
        assertThat(codigo(sql, otros.get(0))).isEqualTo("00021");
        assertThat(codigo(sql, otros.get(1))).isEqualTo("00022");

        var compartido = xlsx("00023");
        var primerPropietario = preview.create(1, compartido).id();
        var segundoPropietario = preview.create(2, compartido).id();
        var aislados = guardarEnParalelo(servicio, 1, primerPropietario, 2, segundoPropietario);
        assertThat(aislados).extracting(LegacyPreparacionService.Guardado::loteId).doesNotHaveDuplicates();
        assertThat(aislados).allMatch(LegacyPreparacionService.Guardado::nuevo);
        assertThat(evento(sql, aislados.get(0))).containsEntry("actor_id", 1);
        assertThat(evento(sql, aislados.get(1))).containsEntry("actor_id", 2);
        assertThat(sql.queryForList("""
                SELECT propietario_id FROM public.legacy_lote WHERE sha256=decode(?, 'hex')
                ORDER BY propietario_id
                """, Integer.class, LegacyCaptura.sha256(compartido.getBytes()))).containsExactly(1, 2);
        autenticar(1, false);
        verificarEstado(404, () -> preview.summary(1, segundoPropietario));
        verificarEstado(404, () -> servicio.guardar(segundoPropietario));

        var nuevaVersion = new LegacyPreviewService(reader, store, LegacyCaptura.sha256(new byte[]{2}))
                .create(1, archivo).id();
        var antes = conteos(sql);
        verificarEstado(409, () -> servicio.guardar(nuevaVersion));
        assertThat(conteos(sql)).isEqualTo(antes);
        assertThat(servicio.guardar(vistaOriginal).loteId()).isEqualTo(loteOriginal.loteId());
        assertThat(conteos(sql)).isEqualTo(antes);

        var pendiente = preview.create(1, xlsx("00024")).id();
        revocado.set(true);
        try {
            assertThatThrownBy(() -> servicio.guardar(pendiente)).isInstanceOf(AccessDeniedException.class);
        } finally {
            revocado.set(false);
        }
        autenticar(1, true);
        assertThatThrownBy(() -> servicio.guardar(pendiente)).isInstanceOf(AccessDeniedException.class);
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> servicio.guardar(pendiente)).isInstanceOf(AccessDeniedException.class);
        assertThat(conteos(sql)).isEqualTo(antes);
        autenticar(1, false);

        for (String tabla : List.of("legacy_operacion_origen", "legacy_revision", "legacy_incidencia", "legacy_evento")) {
            var conteosPrevios = conteos(sql);
            var vista = preview.create(1, xlsx("FALLO_" + tabla)).id();
            AJUSTE_FINANCIERO.set(Map.entry("legacy_test.fallo", tabla));
            try {
                verificarEstado(503, () -> servicio.guardar(vista));
            } finally {
                AJUSTE_FINANCIERO.remove();
            }
            assertThat(conteos(sql)).as("Rollback al insertar en %s", tabla).isEqualTo(conteosPrevios);
            var guardado = servicio.guardar(vista);
            assertThat(guardado.nuevo()).isTrue();
            assertThat(total(sql, "legacy_evento")).isEqualTo(conteosPrevios.getLast() + 1);
        }
        var auditados = sql.queryForList("select row_to_json(e)::text from public.legacy_evento e", String.class);
        assertThat(auditados).allSatisfy(evento -> assertThat(evento)
                .doesNotContain("Cliente de prueba", "125.1234567890123456789", "example.test"));
    }

    private static List<LegacyPreparacionService.Guardado> guardarEnParalelo(
            LegacyPreparacionService servicio, int propietarioA, UUID vistaA, int propietarioB, UUID vistaB)
            throws Exception {
        var puerta = new CountDownLatch(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var uno = executor.submit(() -> guardarConcurrente(servicio, propietarioA, vistaA, puerta));
            var dos = executor.submit(() -> guardarConcurrente(servicio, propietarioB, vistaB, puerta));
            return List.of(uno.get(20, TimeUnit.SECONDS), dos.get(20, TimeUnit.SECONDS));
        }
    }

    private static List<OffsetDateTime> fechas(JdbcTemplate sql, UUID lote) {
        return sql.queryForObject("SELECT creado_en, retener_hasta FROM legacy_lote WHERE id=?",
                (rs, row) -> List.of(rs.getObject(1, OffsetDateTime.class), rs.getObject(2, OffsetDateTime.class)), lote);
    }

    private static void verificarSesionInvalidada(AnnotationConfigApplicationContext ctx, UsuarioRepository usuarios,
            UsuarioSecurityService identidad, VistaPreviaService contextos, Clock reloj) {
        var registry = new SessionRegistryImpl();
        var sesiones = new SesionService(usuarios, identidad, reloj, registry,
                new HttpSessionSecurityContextRepository(), new SesionCookies(ctx.getEnvironment()));
        var acceso = new LegacyPreparacionAcceso(sesiones, contextos, ctx.getBean(JdbcTemplate.class));
        var request = new MockHttpServletRequest();
        var tx = new TransactionTemplate(ctx.getBean(DataSourceTransactionManager.class));
        try {
            var sesion = tx.execute(status -> sesiones.establecer(usuarios.findById(1).orElseThrow(), false,
                    request, new MockHttpServletResponse()));
            request.getSession(false).setAttribute("contexto", sesion.vistaPrevia());
            request.setAttribute(SesionFilter.SESION, sesion);
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            assertThat(acceso.exigirAdminReal()).isEqualTo(1);
            registry.getSessionInformation(request.getSession(false).getId()).expireNow();
            assertThatThrownBy(acceso::exigirAdminReal).isInstanceOf(BadCredentialsException.class);
        } finally {
            autenticar(1, false);
        }
    }

    private static void verificarRetencion(AnnotationConfigApplicationContext ctx, LegacyPreparacionService servicio,
            LegacyPreviewService preview, JdbcTemplate sql, UUID vista, UUID lote, List<OffsetDateTime> fechasIniciales,
            AtomicReference<OffsetDateTime> instante, AtomicBoolean revocado) throws Exception {
        var controlado = ctx.getBean("relojControlado", LegacyPreparacionService.class);
        var tx = new TransactionTemplate(ctx.getBean(DataSourceTransactionManager.class));
        var limite = fechasIniciales.getLast();
        var antes = conteos(sql);
        instante.set(limite.minusNanos(1_000));
        assertThat(controlado.guardar(vista).nuevo()).isFalse();
        instante.set(limite);
        verificarEstado(409, () -> controlado.guardar(vista));
        instante.set(limite.plusNanos(1_000));
        verificarEstado(409, () -> controlado.guardar(vista));
        assertThat(fechas(sql, lote)).isEqualTo(fechasIniciales);
        assertThat(conteos(sql)).isEqualTo(antes);
        assertThat(sql.queryForObject("SELECT estado FROM legacy_lote WHERE id=?", String.class, lote))
                .isEqualTo("VIGENTE");

        var horas = new java.util.ArrayList<Duration>();
        for (String zona : List.of("America/New_York", "Pacific/Auckland")) {
            var otro = preview.create(1, xlsx(zona)).id();
            List<OffsetDateTime> fd;
            AJUSTE_FINANCIERO.set(Map.entry("TimeZone", zona));
            try {
                fd = fechas(sql, servicio.guardar(otro).loteId());
            } finally {
                AJUSTE_FINANCIERO.remove();
            }
            horas.add(Duration.between(fd.getFirst(), fd.getLast()));
        }
        assertThat(horas).containsExactly(Duration.ofHours(2160), Duration.ofHours(2160));

        var sinFecha = preview.create(1, xlsx("SIN_FECHA")).id();
        var loteSinFecha = servicio.guardar(sinFecha).loteId();
        sql.update("UPDATE legacy_lote SET retener_hasta=NULL WHERE id=?", loteSinFecha);
        verificarEstado(409, () -> servicio.guardar(sinFecha));
        assertThat(sql.queryForObject("SELECT retener_hasta IS NULL FROM legacy_lote WHERE id=?", Boolean.class,
                loteSinFecha)).isTrue();

        var request = autenticar(1, false);
        request.getSession().removeAttribute("actor");
        assertThatThrownBy(() -> servicio.guardar(vista)).isInstanceOf(BadCredentialsException.class);
        request = autenticar(1, false);
        request.getSession().setAttribute("contexto", VistaPreviaDto.inactiva(true, "nueva-revision"));
        request.addHeader(VistaPreviaService.REVISION, "nueva-revision");
        verificarEstado(409, () -> servicio.guardar(vista));
        autenticar(1, false);

        antes = conteos(sql);
        try {
            var resultado = guardarTrasBloqueo(tx, sql, servicio, vista, lote, () -> revocado.set(true));
            assertThat(resultado).isInstanceOf(AccessDeniedException.class);
        } finally {
            revocado.set(false);
        }
        instante.set(limite.minusNanos(1_000));
        var resultado = guardarTrasBloqueo(tx, sql, controlado, vista, lote, () -> instante.set(limite));
        verificarEstado(409, () -> { throw resultado; });
        assertThat(conteos(sql)).isEqualTo(antes);
        assertThat(fechas(sql, lote)).isEqualTo(fechasIniciales);
    }

    private static Throwable guardarTrasBloqueo(TransactionTemplate tx, JdbcTemplate sql,
            LegacyPreparacionService servicio, UUID vista, UUID lote, Runnable mientrasEspera) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var futuro = tx.execute(status -> {
                sql.queryForObject("SELECT id FROM legacy_lote WHERE id=? FOR UPDATE", UUID.class, lote);
                var pendiente = executor.submit(() -> guardarConcurrente(servicio, 1, vista, new CountDownLatch(1)));
                await().pollInSameThread().atMost(Duration.ofSeconds(8)).until(() -> {
                    sql.execute("SELECT pg_stat_clear_snapshot()");
                    return sql.queryForObject("""
                            SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                WHERE pid <> pg_backend_pid() AND usename=current_user AND wait_event_type='Lock'
                                  AND pg_backend_pid()=ANY(pg_blocking_pids(pid)))
                            """, Boolean.class);
                });
                mientrasEspera.run();
                return pendiente;
            });
            return org.junit.jupiter.api.Assertions.assertThrows(ExecutionException.class,
                    () -> futuro.get(10, TimeUnit.SECONDS)).getCause();
        }
    }

    private static String codigo(JdbcTemplate sql, LegacyPreparacionService.Guardado guardado) {
        return sql.queryForObject("""
                SELECT cod_opera_original FROM public.legacy_operacion_origen WHERE analisis_id=? AND fila_excel=2
                """, String.class, guardado.analisisId());
    }

    private static Map<String, Object> evento(JdbcTemplate sql, LegacyPreparacionService.Guardado guardado) {
        var evento = sql.queryForMap("""
                SELECT actor_id,lote_id,analisis_id,accion FROM public.legacy_evento WHERE lote_id=?
                """, guardado.loteId());
        assertThat(evento).containsEntry("analisis_id", guardado.analisisId()).containsEntry("accion", "GUARDAR_LOTE");
        return evento;
    }

    static void verificarEstado(int estado, org.assertj.core.api.ThrowableAssert.ThrowingCallable operacion) {
        assertThatThrownBy(operacion).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode().value()).isEqualTo(estado);
            assertThat(ex.getMessage()).doesNotContain("Cliente de prueba", "125.1234567890123456789");
        });
    }

    static MockHttpServletRequest autenticar(int id, boolean simulado) {
        var auth = UsernamePasswordAuthenticationToken.authenticated(Integer.toString(id), null, List.of());
        var vista = simulado ? new VistaPreviaDto(true,true,1,"Admin",null,"prueba") : VistaPreviaDto.inactiva(false, "0");
        auth.setDetails(vista);
        SecurityContextHolder.getContext().setAuthentication(auth);
        var request = new MockHttpServletRequest();
        request.getSession().setAttribute("actor", id);
        request.getSession().setAttribute("contexto", vista);
        request.setAttribute(SesionFilter.SESION, new SesionResponse(
                new UsuarioAutenticadoDto(id, null, null, 1, "Admin", null),
                AHORA.plusSeconds(3600), false, vista));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private static long total(JdbcTemplate sql, String tabla) {
        return sql.queryForObject("select count(*) from " + tabla, Long.class);
    }

    private static List<Long> conteos(JdbcTemplate sql) {
        return List.of("legacy_lote","legacy_analisis","legacy_operacion_origen","legacy_incidencia",
                "legacy_revision","legacy_evento").stream().map(t -> total(sql,t)).toList();
    }

    static MockMultipartFile xlsx(String codigo) throws Exception {
        var columnas = LegacyValidator.COLUMNS.stream().filter(c -> !c.equals("codcre_mig")).toList();
        var datos = List.of(Map.of("cod_opera",codigo,"en_ejecuc","V","cap_mora","0,0000",
                        "mon_aproba","125.1234567890123456789","des_client","Cliente de prueba",
                        "fch_ultpag","2026-11-23","fch_evento","--"),
                Map.of("cod_opera","DUP","en_ejecuc","V","monto_cuot","incorrecto"),
                Map.of("cod_opera","dup","en_ejecuc","F"),
                Map.of("cod_opera","F1","en_ejecuc","F"),
                Map.of("cod_opera","I1","en_ejecuc","v"),
                Map.of("cod_opera","I2"));
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var hoja = workbook.createSheet();
            var cabecera = hoja.createRow(0);
            for (int col = 0; col < columnas.size(); col++) cabecera.createCell(col).setCellValue(columnas.get(col));
            for (int index = 0; index < datos.size(); index++) {
                var fila = hoja.createRow(index + 1);
                for (int col = 0; col < columnas.size(); col++) {
                    String valor = datos.get(index).get(columnas.get(col));
                    if (valor != null) fila.createCell(col).setCellValue(valor);
                }
            }
            workbook.write(bytes);
            return new MockMultipartFile("file","sintetico.xlsx","application/octet-stream",bytes.toByteArray());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transacciones {}
}
