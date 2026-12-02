package com.ffdl.webjudicial.legacy.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.ffdl.webjudicial.auth.dto.*;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionBloqueo;
import com.ffdl.webjudicial.legacy.repository.*;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.*;
import org.springframework.web.context.request.*;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Siempre crea PostgreSQL desechable; no acepta URL externa ni usa el volumen Compose. */
class LegacyCarteraTests {
    static PostgreSQLContainer pg;
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate fixture;
    static DataSource authDs, writerDs;
    static final AtomicReference<Runnable> eventoHook = new AtomicReference<>(() -> {});
    static final AtomicReference<Runnable> cercoHook = new AtomicReference<>(() -> {});
    static final String CONFIG = LegacyCaptura.sha256(new byte[]{1});
    LegacyPreparacionService servicio;
    LegacyPreviewService preview;
    int sucursal, otra, admin, asistente, asesor;

    @BeforeAll static void iniciar() throws Exception {
        pg = new PostgreSQLContainer("postgres:17-alpine").withDatabaseName("m42_aislado")
                .withUsername("fixture").withPassword(UUID.randomUUID().toString()).withReuse(false)
                .withInitScript("test-db/schema.sql");
        pg.start();
        assertThat(pg.getMappedPort(5432)).isNotIn(5432,5433);
        var ds = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
        fixture = new JdbcTemplate(ds);
        try (var c = ds.getConnection()) {
            ScriptUtils.executeSqlScript(c, new FileSystemResource(Path.of("../database/data.sql")));
            fixture.execute(java.nio.file.Files.readString(Path.of("../database/tests/m42_cartera_acl.sql")));
        }
        String password = UUID.randomUUID().toString();
        fixture.execute("ALTER ROLE legacy_auth PASSWORD '"+password+"'");
        fixture.execute("ALTER ROLE legacy_writer PASSWORD '"+password+"'");
        fixture.execute("REVOKE TEMP ON DATABASE m42_aislado FROM PUBLIC");
        authDs = new DriverManagerDataSource(pg.getJdbcUrl(),"legacy_auth",password);
        writerDs = new DriverManagerDataSource(pg.getJdbcUrl(),"legacy_writer",password);
        context = new AnnotationConfigApplicationContext(Config.class);
    }
    @AfterAll static void cerrar() { if(context!=null) context.close(); if(pg!=null) pg.stop(); }

    @Configuration(proxyBeanMethods=false) @EnableTransactionManagement
    static class Config {
        @Bean @Primary org.springframework.transaction.PlatformTransactionManager transactionManager() { return new DataSourceTransactionManager(authDs); }
        @Bean(name="legacyPreparacionTransactionManager") DataSourceTransactionManager financiero() {
            return new DataSourceTransactionManager(writerDs);
        }
        @Bean SesionService sesiones() {
            var sesiones = mock(SesionService.class);
            when(sesiones.monitorContexto(any())).thenAnswer(c -> c.getArgument(0));
            when(sesiones.validar(any())).thenAnswer(c -> identidad((Integer)((jakarta.servlet.http.HttpSession)c.getArgument(0)).getAttribute("actor")));
            return sesiones;
        }
        @Bean LegacyPreparacionAcceso acceso(SesionService sesiones) {
            return new LegacyPreparacionAcceso(sesiones,mock(VistaPreviaService.class),new JdbcTemplate(authDs)) {
                @Override @Transactional(transactionManager="transactionManager", propagation=Propagation.MANDATORY)
                public void exigirCarteraParaConfirmar(Cartera esperado) {
                    super.exigirCarteraParaConfirmar(esperado); cercoHook.get().run();
                }
            };
        }
        @Bean LegacyPreviewStore vistas() { return new LegacyPreviewStore(Clock.systemUTC(),500,64*1024*1024); }
        @Bean LegacyPreviewService preview(LegacyPreviewStore store) {
            return new LegacyPreviewService(new LegacyExcelReader(new LegacyValidator()),store,CONFIG);
        }
        @Bean LegacyPreparacionService servicio(LegacyPreparacionAcceso acceso, LegacyPreviewStore store) {
            var eventos = new LegacyEventoRepository(writerDs) {
                @Override public Publicado registrarPublicacion(LegacyPreparacionRepository.Publicacion anterior,
                        UUID solicitud, UUID lote, long analisis, int actor) {
                    var result = super.registrarPublicacion(anterior,solicitud,lote,analisis,actor);
                    eventoHook.get().run(); return result;
                }
            };
            return new LegacyPreparacionService(acceso,store,new LegacyCapturaMapper(),
                    new LegacyPreparacionRepository(writerDs),eventos,new DataSourceTransactionManager(writerDs));
        }
    }

    @BeforeEach void preparar() {
        servicio=context.getBean(LegacyPreparacionService.class); preview=context.getBean(LegacyPreviewService.class);
        eventoHook.set(() -> {}); cercoHook.set(() -> {});
        sucursal=branch(); otra=branch(); admin=actor("Admin",null);
        asistente=actor("Asistente",sucursal); asesor=actor("Asesor legal",sucursal);
    }
    @AfterEach void limpiarContexto() { RequestContextHolder.resetRequestAttributes(); SecurityContextHolder.clearContext(); }
    static int branch() { return fixture.queryForObject("INSERT INTO sucursales(codigo,nombre) VALUES (?, 'Sintética') RETURNING id",
            Integer.class,UUID.randomUUID().toString().substring(0,8)); }
    static int actor(String rol,Integer sucursal) {
        return fixture.queryForObject("""
                INSERT INTO usuarios(nombre,correo,contrasena_hash,rol_id,sucursal_id)
                SELECT 'Sintético',?,'sin-login',id,? FROM roles WHERE nombre=? RETURNING id
                """,Integer.class,UUID.randomUUID()+"@example.test",sucursal,rol);
    }
    static SesionResponse identidad(int actor) {
        return fixture.queryForObject("""
                SELECT u.*,r.nombre AS rol FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.id=?
                """, (r,n) -> {
            if (!r.getBoolean("activo")) throw new org.springframework.security.authentication.BadCredentialsException("Revocado");
            return new SesionResponse(new UsuarioAutenticadoDto(actor,"Sintético","s@example.test",r.getInt("rol_id"),
                    r.getString("rol"),r.getObject("sucursal_id",Integer.class)), Instant.now().plusSeconds(600),false);
        },actor);
    }
    static MockHttpSession login(int actor) {
        var session=new MockHttpSession(); session.setAttribute("actor",actor);
        var request=new MockHttpServletRequest(); request.setSession(session);
        request.setAttribute(SesionFilter.SESION,identidad(actor));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(""+actor,null,List.of()));
        return session;
    }
    static byte[] xlsx(String... codigos) throws Exception {
        try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
            var sheet=wb.createSheet("Cartera"); var head=sheet.createRow(0);
            var columnas=List.of("cod_opera","des_client","cap_vencid","ga_enmora","ga_vencido","int_morato");
            for(int c=0;c<columnas.size();c++) head.createCell(c).setCellValue(columnas.get(c));
            for(int n=0;n<codigos.length;n++) {
                var row=sheet.createRow(n+1); var vals=List.of(codigos[n],"Persona sintética","10.001","20.002","0","40.004");
                for(int c=0;c<vals.size();c++) row.createCell(c).setCellValue(vals.get(c));
            }
            wb.write(out);return out.toByteArray();
        }
    }
    LegacyPreparacionService.Guardado guardar(int actor,int sucursal,byte[] bytes) {
        var sesion=login(actor);
        var acceso=context.getBean(LegacyPreparacionAcceso.class).exigirCartera(sucursal);
        var vista=preview.create(actor,new MockMultipartFile("file","sintetico.xlsx",null,bytes),sesion.getId(),acceso.sucursal());
        return servicio.guardarDesdeSesion(vista.id(),sesion.getId());
    }
    LegacyPreparacionService.Publicar comando(int sucursal,LegacyPreparacionService.Guardado g,long version) {
        return new LegacyPreparacionService.Publicar(sucursal,UUID.randomUUID(),g.loteId(),g.analisisId(),version);
    }
    long count(String tabla) { return fixture.queryForObject("SELECT count(*) FROM "+tabla,Long.class); }

    @Test void cuatroImportesReutilizacionYSeparacionDeSucursales() throws Exception {
        byte[] archivo=xlsx("0001"); var a=guardar(admin,sucursal,archivo);
        var b=guardar(asistente,sucursal,archivo); var c=guardar(admin,otra,archivo);
        assertThat(b.loteId()).isEqualTo(a.loteId()); assertThat(b.nuevo()).isFalse();
        assertThat(c.loteId()).isNotEqualTo(a.loteId());
        assertThat(fixture.queryForMap("SELECT cap_vencid,ga_enmora,ga_vencido,int_morato,en_ejecuc FROM legacy_operacion_origen WHERE analisis_id=?",a.analisisId()))
                .containsEntry("cap_vencid",new java.math.BigDecimal("10.001"))
                .containsEntry("ga_enmora",new java.math.BigDecimal("20.002"))
                .containsEntry("ga_vencido",java.math.BigDecimal.ZERO)
                .containsEntry("int_morato",new java.math.BigDecimal("40.004")).containsEntry("en_ejecuc",null);
        assertThat(fixture.queryForObject("SELECT cod_opera_original FROM legacy_operacion_origen WHERE analisis_id=?",String.class,a.analisisId())).isEqualTo("0001");
        login(asesor); servicio.publicar(comando(sucursal,a,0));
        assertThat(servicio.publicacion(sucursal).loteId()).isEqualTo(a.loteId());
        assertThatThrownBy(() -> servicio.publicacion(otra)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> servicio.publicar(comando(otra,c,0))).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test void sustitucionCompletaReintentoTardioYErrorNoPublicable() throws Exception {
        var a=guardar(admin,sucursal,xlsx("A","B")); var b=guardar(admin,sucursal,xlsx("C"));
        var first=comando(sucursal,a,0); var second=comando(sucursal,b,1);
        var r=servicio.publicar(first); servicio.publicar(second);
        assertThat(servicio.publicar(first)).isEqualTo(r);
        assertThat(servicio.publicacion(sucursal).loteId()).isEqualTo(b.loteId());
        assertThat(servicio.publicacion(sucursal).version()).isEqualTo(2);
        assertThatThrownBy(() -> servicio.publicar(new LegacyPreparacionService.Publicar(sucursal,first.solicitudId(),b.loteId(),b.analisisId(),0L)))
                .isInstanceOf(ResponseStatusException.class);
        var invalido=guardar(admin,sucursal,xlsx(""));
        assertThatThrownBy(() -> servicio.publicar(comando(sucursal,invalido,2))).isInstanceOf(ResponseStatusException.class);
        assertThat(servicio.publicacion(sucursal).loteId()).isEqualTo(b.loteId());
    }

    @Test void duplicadosSeConservanBloqueadosYSePublicanSinGanador() throws Exception {
        var g=guardar(admin,sucursal,xlsx("a"," A ","0002")); servicio.publicar(comando(sucursal,g,0));
        assertThat(fixture.queryForObject("SELECT count(*) FROM legacy_revision WHERE analisis_id=? AND estado='BLOQUEADA'",Integer.class,g.analisisId())).isEqualTo(2);
        assertThat(fixture.queryForObject("SELECT count(*) FROM legacy_incidencia WHERE analisis_id=? AND codigo='DUPLICATE_OR_AMBIGUOUS_CODE'",Integer.class,g.analisisId())).isEqualTo(2);
        assertThat(fixture.queryForObject("SELECT count(*) FROM legacy_operacion_origen WHERE analisis_id=? AND validacion='ELIGIBLE'",Integer.class,g.analisisId())).isEqualTo(1);
    }

    @Test void concurrentesPrimeraPublicacionMismaSucursal() throws Exception {
        var a=guardar(admin,sucursal,xlsx("A")); var b=guardar(admin,sucursal,xlsx("B"));
        // El guardado reserva la fila. Retirarla simula primera publicación sin fila previa.
        fixture.update("DELETE FROM legacy_publicacion_cartera WHERE sucursal_id=?",sucursal);
        var barrera=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<Integer> uno=() -> concurrente(barrera,admin,comando(sucursal,a,0));
            Callable<Integer> dos=() -> concurrente(barrera,admin,comando(sucursal,b,0));
            var x=pool.submit(uno);var y=pool.submit(dos);
            assertThat(List.of(x.get(15,TimeUnit.SECONDS),y.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }
        login(admin); assertThat(servicio.publicacion(sucursal).version()).isEqualTo(1);
    }
    int concurrente(CyclicBarrier barrera,int actor,LegacyPreparacionService.Publicar comando) throws Exception {
        login(actor); barrera.await(5,TimeUnit.SECONDS);
        try { servicio.publicar(comando);return 200; }
        catch(ResponseStatusException ex) {return ex.getStatusCode().value();}
        finally { limpiarContexto(); }
    }

    @Test void sucursalesPublicanIndependientemente() throws Exception {
        var a=guardar(admin,sucursal,xlsx("IGUAL"));var b=guardar(admin,otra,xlsx("IGUAL"));
        var barrera=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var x=pool.submit(() -> concurrente(barrera,admin,comando(sucursal,a,0)));
            var y=pool.submit(() -> concurrente(barrera,admin,comando(otra,b,0)));
            assertThat(x.get(15,TimeUnit.SECONDS)).isEqualTo(200);assertThat(y.get(15,TimeUnit.SECONDS)).isEqualTo(200);
        }
    }

    @Test void falloAuditoriaReviertePunteroEventoYVersion() throws Exception {
        var a=guardar(admin,sucursal,xlsx("A")); servicio.publicar(comando(sucursal,a,0));
        var b=guardar(admin,sucursal,xlsx("B"));long eventos=count("legacy_evento");
        eventoHook.set(() -> {throw new org.springframework.dao.DataIntegrityViolationException("fallo sintético");});
        assertThatThrownBy(() -> servicio.publicar(comando(sucursal,b,1))).isInstanceOf(ResponseStatusException.class);
        assertThat(count("legacy_evento")).isEqualTo(eventos);
        assertThat(servicio.publicacion(sucursal).loteId()).isEqualTo(a.loteId());
        assertThat(servicio.publicacion(sucursal).version()).isEqualTo(1);
    }

    @Test void cambioSucursalYRevocacionAntesDelCercoRevierte() throws Exception {
        var a=guardar(asistente,sucursal,xlsx("A"));
        eventoHook.set(() -> fixture.update("UPDATE usuarios SET sucursal_id=? WHERE id=?",otra,asistente));
        assertThatThrownBy(() -> servicio.publicar(comando(sucursal,a,0))).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        login(admin);assertThat(servicio.publicacion(sucursal).version()).isZero();
        fixture.update("UPDATE usuarios SET sucursal_id=? WHERE id=?",sucursal,asistente);
        login(asistente); eventoHook.set(() -> fixture.update("UPDATE usuarios SET activo=false WHERE id=?",asistente));
        assertThatThrownBy(() -> servicio.publicar(comando(sucursal,a,0))).isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
        login(admin);assertThat(servicio.publicacion(sucursal).version()).isZero();
    }

    @Test void expiracionNoRetrocedeYReintentosNoRenuevanRetencion() throws Exception {
        byte[] archivo=xlsx("A");var a=guardar(admin,sucursal,archivo);var cmd=comando(sucursal,a,0);
        var resultado=servicio.publicar(cmd);
        var fecha=fixture.queryForObject("SELECT retener_hasta FROM legacy_lote WHERE id=?",OffsetDateTime.class,a.loteId());
        guardar(asesor,sucursal,archivo);
        assertThat(fixture.queryForObject("SELECT retener_hasta FROM legacy_lote WHERE id=?",OffsetDateTime.class,a.loteId())).isEqualTo(fecha);
        fixture.update("UPDATE legacy_lote SET creado_en=clock_timestamp()-interval '100 days',retener_hasta=clock_timestamp()-interval '1 day' WHERE id=?",a.loteId());
        login(admin); assertThat(servicio.publicacion(sucursal).loteId()).isNull();
        assertThat(servicio.publicar(cmd)).isEqualTo(resultado);
        assertThatThrownBy(() -> servicio.publicar(comando(sucursal,a,1))).isInstanceOf(ResponseStatusException.class);
        // Ensaya la retirada con permisos de columna mínimos, conservando PUBLICAR_CARTERA.
        try (var conexion = fixture.getDataSource().getConnection()) {
            conexion.createStatement().execute("SET ROLE m42_purga");
            var purga = new JdbcTemplate(new SingleConnectionDataSource(conexion,true));
            assertThat(purga.queryForObject("SELECT has_column_privilege('public.legacy_operacion_origen','des_client','SELECT')",Boolean.class)).isFalse();
        purga.update("DELETE FROM legacy_evento WHERE lote_id=? AND accion<>'PUBLICAR_CARTERA'",a.loteId());
        purga.update("DELETE FROM legacy_incidencia WHERE analisis_id=?",a.analisisId());
        purga.update("DELETE FROM legacy_revision WHERE analisis_id=?",a.analisisId());
        purga.update("DELETE FROM legacy_operacion_origen WHERE analisis_id=?",a.analisisId());
        purga.update("DELETE FROM legacy_analisis WHERE id=?",a.analisisId());
        purga.update("DELETE FROM legacy_lote WHERE id=?",a.loteId());
        }
        assertThat(servicio.publicar(cmd)).isEqualTo(resultado);
        assertThat(servicio.publicacion(sucursal).version()).isEqualTo(1);
        assertThat(servicio.publicacion(sucursal).loteId()).isNull();
    }

    @Test void expiracionConcurrenteDelCandidatoSeRevalidaTrasEsperarElBloqueo() throws Exception {
        var g=guardar(admin,sucursal,xlsx("A"));var cmd=comando(sucursal,g,0);
        try(var conexion=java.sql.DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var pool=Executors.newSingleThreadExecutor()) {
            conexion.setAutoCommit(false);
            try(var stmt=conexion.prepareStatement("UPDATE legacy_lote SET estado='EXPIRADO' WHERE id=?")) {
                stmt.setObject(1,g.loteId());stmt.executeUpdate();
            }
            var futuro=pool.submit(() -> {login(admin);try {servicio.publicar(cmd);return 200;}
                catch(ResponseStatusException ex){return ex.getStatusCode().value();}finally{limpiarContexto();}});
            try {
                long limite=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);boolean esperando=false;
                while(System.nanoTime()<limite) {
                    esperando=Boolean.TRUE.equals(fixture.queryForObject("""
                            SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE usename='legacy_writer'
                                AND wait_event_type='Lock' AND query LIKE '%bloquear_lote_cartera%')
                            """,Boolean.class));
                    if(esperando) break;
                    Thread.sleep(10);
                }
                assertThat(esperando).isTrue();
            } finally {conexion.commit();}
            assertThat(futuro.get(8,TimeUnit.SECONDS)).isEqualTo(409);
        }
        login(admin);assertThat(servicio.publicacion(sucursal).version()).isZero();
    }

    @Test void cercoDeCuentaRetieneLaRevocacionHastaCerrarLaPublicacion() throws Exception {
        var g=guardar(asistente,sucursal,xlsx("A")); var cmd=comando(sucursal,g,0);
        var entrada=new CountDownLatch(1);var liberar=new CountDownLatch(1);
        cercoHook.set(() -> {
            entrada.countDown();
            try { if (!liberar.await(8,TimeUnit.SECONDS)) throw new IllegalStateException("Cerco sin liberación"); }
            catch(InterruptedException e) { Thread.currentThread().interrupt();throw new IllegalStateException(e); }
        });
        try(var pool=Executors.newFixedThreadPool(2)) {
            var publicando=pool.submit(() -> { login(asistente);try {return servicio.publicar(cmd);}finally{limpiarContexto();} });
            assertThat(entrada.await(5,TimeUnit.SECONDS)).isTrue();
            var revocando=pool.submit(() -> fixture.update("UPDATE usuarios SET activo=false WHERE id=?",asistente));
            try {
                long limite=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);boolean bloqueo=false;
                while(System.nanoTime()<limite) {
                    bloqueo=Boolean.TRUE.equals(fixture.queryForObject("""
                            SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE datname=current_database()
                                AND query LIKE 'UPDATE usuarios SET activo=false%' AND wait_event_type='Lock')
                            """,Boolean.class));
                    if(bloqueo) break;
                    Thread.sleep(10);
                }
                assertThat(bloqueo).isTrue(); assertThat(revocando).isNotDone();
            } finally { liberar.countDown(); }
            assertThat(publicando.get(8,TimeUnit.SECONDS).version()).isEqualTo(1);
            assertThat(revocando.get(8,TimeUnit.SECONDS)).isEqualTo(1);
        } finally { liberar.countDown(); cercoHook.set(() -> {}); }
        login(admin); assertThat(servicio.publicacion(sucursal).version()).isEqualTo(1);
    }

    @Test void excelAnteriorConservaIndicadorPropietarioEIdempotencia() throws Exception {
        byte[] bytes;
        try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
            var sheet=wb.createSheet();var head=sheet.createRow(0);var row=sheet.createRow(1);
            for(int c=0;c<LegacyValidator.COLUMNS.size();c++) {
                String col=LegacyValidator.COLUMNS.get(c);head.createCell(c).setCellValue(col);
                row.createCell(c).setCellValue(col.equals("cod_opera")?"0001":col.equals("en_ejecuc")?"V":
                    LegacyValidator.AMOUNTS.contains(col)?"0":"");
            }
            wb.write(out);bytes=out.toByteArray();
        }
        var sesion=login(admin);
        var v=preview.create(admin,new MockMultipartFile("file","anterior.xlsx",null,bytes),sesion.getId());
        var g=servicio.guardarDesdeSesion(v.id(),sesion.getId());
        assertThat(servicio.guardarDesdeSesion(v.id(),sesion.getId()).loteId()).isEqualTo(g.loteId());
        assertThat(servicio.listar(0,50).lotes()).extracting(com.ffdl.webjudicial.legacy.dto.LegacyPreparacionHttp.Lote::id).contains(g.loteId());
        assertThat(fixture.queryForObject("SELECT en_ejecuc FROM legacy_operacion_origen WHERE analisis_id=?",String.class,g.analisisId())).isEqualTo("V");
        login(asistente); assertThatThrownBy(() -> servicio.guardar(v.id())).isInstanceOf(ResponseStatusException.class);
    }

    @Test void identidadFinancieraRestringidaYClavesForaneasDeSucursal() throws Exception {
        var sql=new JdbcTemplate(writerDs);
        assertThat(LegacyPreparacionBloqueo.verificado(sql,"legacy_auth")).isTrue();
        assertThat(sql.queryForObject("SELECT has_any_column_privilege('public.legacy_lote','UPDATE')",Boolean.class)).isFalse();
        fixture.execute("GRANT UPDATE(sucursal_id) ON legacy_publicacion_cartera TO legacy_writer");
        try { assertThat(LegacyPreparacionBloqueo.verificado(sql,"legacy_auth")).isFalse(); }
        finally { fixture.execute("REVOKE UPDATE(sucursal_id) ON legacy_publicacion_cartera FROM legacy_writer"); }
        var definicion=fixture.queryForObject("SELECT pg_get_functiondef('legacy_privado.bloquear_lote_cartera(integer,uuid)'::regprocedure)",String.class);
        fixture.execute(definicion.replace("RETURN QUERY", "PERFORM 1; RETURN QUERY"));
        try { assertThat(LegacyPreparacionBloqueo.verificado(sql,"legacy_auth")).isFalse(); }
        finally { fixture.execute(definicion); }
        assertThat(LegacyPreparacionBloqueo.verificado(sql,"legacy_auth")).isTrue();
        assertThatThrownBy(() -> sql.update("UPDATE usuarios SET activo=false WHERE id=?",admin)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        var g=guardar(admin,sucursal,xlsx("A"));
        assertThatThrownBy(() -> fixture.update("INSERT INTO legacy_publicacion_cartera(sucursal_id,lote_id,analisis_id) VALUES (?,?,?)",otra,g.loteId(),g.analisisId()))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        for(var rol:List.of("Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones")) {
            login(actor(rol,sucursal));
            assertThatThrownBy(() -> servicio.publicacion(sucursal)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }
    }
}
