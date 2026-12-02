package com.ffdl.webjudicial.legacy.service;

import static org.assertj.core.api.Assertions.*;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.casos.service.*;
import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import com.ffdl.webjudicial.legacy.dto.LegacyCartera;
import jakarta.persistence.EntityManagerFactory;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** JPA y servicios reales, identidades judicial/financiera separadas y PostgreSQL desechable. */
class LegacyProcedenciaTests {
    static LocalContainerEntityManagerFactoryBean fabrica;
    static EntityManagerFactory em;
    LegacyCarteraTests lab;
    DemandadoService demandados;
    LegacyPreparacionService servicio;
    int caso;

    @BeforeAll static void iniciar() throws Exception {
        LegacyCarteraTests.iniciar();
        LegacyCarteraTests.context.close();
        var sql=LegacyCarteraTests.fixture;
        sql.execute("GRANT SELECT ON casos, demandados, auditoria, grupos TO legacy_auth");
        sql.execute("GRANT INSERT, UPDATE ON demandados, auditoria TO legacy_auth");
        sql.execute("GRANT UPDATE(id) ON casos TO legacy_auth");
        sql.execute("GRANT USAGE ON SEQUENCE demandados_id_seq, auditoria_id_seq TO legacy_auth");
        fabrica=new LocalContainerEntityManagerFactoryBean();
        fabrica.setDataSource(LegacyCarteraTests.authDs);
        fabrica.setPackagesToScan("com.ffdl.webjudicial");
        fabrica.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        fabrica.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","validate",
                "hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
        fabrica.afterPropertiesSet();em=fabrica.getObject();
        LegacyCarteraTests.context=new AnnotationConfigApplicationContext(Config.class);
    }
    @AfterAll static void cerrar() {
        if(LegacyCarteraTests.context!=null) LegacyCarteraTests.context.close();
        if(fabrica!=null) fabrica.destroy();
        if(LegacyCarteraTests.pg!=null) LegacyCarteraTests.pg.stop();
    }
    @Configuration(proxyBeanMethods=false) @EnableTransactionManagement(proxyTargetClass=true)
    @EnableJpaRepositories(basePackageClasses={
        com.ffdl.webjudicial.demandados.repository.DemandadoRepository.class,
        com.ffdl.webjudicial.casos.repository.CasoRepository.class,
        com.ffdl.webjudicial.grupos.repository.GrupoRepository.class,
        com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository.class,
        com.ffdl.webjudicial.usuarios.repository.UsuarioRepository.class})
    @Import({DemandadoService.class,AccesoExpedientes.class,UsuarioSecurityService.class,
        RelacionesExpediente.class,BloqueosExpediente.class,AuditoriaService.class})
    static class Config extends LegacyCarteraTests.Config {
        @Bean DataSource dataSource() {return LegacyCarteraTests.authDs;}
        @Bean EntityManagerFactory entityManagerFactory() {return em;}
        @Bean(destroyMethod="") jakarta.persistence.EntityManager entityManager() {
            return SharedEntityManagerCreator.createSharedEntityManager(em);
        }
        @Override @Bean @Primary public PlatformTransactionManager transactionManager() {
            var tx=new JpaTransactionManager(em);tx.setDataSource(LegacyCarteraTests.authDs);return tx;
        }
    }
    @BeforeEach void preparar() {
        lab=new LegacyCarteraTests();lab.preparar();servicio=lab.servicio;
        demandados=LegacyCarteraTests.context.getBean(DemandadoService.class);
        caso=LegacyCarteraTests.fixture.queryForObject("INSERT INTO casos(sucursal_id,correlativo) VALUES (?,1) RETURNING id",Integer.class,lab.sucursal);
    }
    @AfterEach void limpiar() {lab.limpiarContexto();}
    LegacyCartera.Sugerencia publicar(String... codigos) throws Exception {
        var g=lab.guardar(lab.admin,lab.sucursal,LegacyCarteraTests.xlsx(codigos));
        servicio.publicar(lab.comando(lab.sucursal,g,servicio.publicacion(lab.sucursal).version()));
        return servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,codigos[0]));
    }
    DemandadoDto datos(String token,String nombre) {
        return new DemandadoDto(null,caso,nombre,null,null,null,null,null,null,null,null,null,null,null,token);
    }
    void codigo(ResponseStatusException ex,int esperado) {assertThat(ex.getStatusCode().value()).isEqualTo(esperado);}

    @Test void busquedaExactaPrecisionAltaCorregidaYFuenteIntacta() throws Exception {
        var s=publicar("0001");
        assertThat(s.capVencid()).isEqualTo("10.001");assertThat(s.gaEnmora()).isEqualTo("20.002");
        assertThat(s.gaVencido()).isEqualTo("0");assertThat(s.intMorato()).isEqualTo("40.004");
        assertThat(s.codOpera()).isEqualTo("0001");
        assertThatThrownBy(() -> servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"000"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,404));
        var creado=demandados.crear(datos(s.procedenciaCartera().toString(),"Nombre corregido"));
        assertThat(creado.nombre()).isEqualTo("Nombre corregido");assertThat(creado.origenDatos()).isEqualTo("CARTERA");
        assertThat(creado.referenciaOrigen()).isEqualTo("0001");assertThat(creado.capital()).isEqualByComparingTo("0");
        assertThat(creado.gastosAdministrativos()).isEqualByComparingTo("0");assertThat(creado.mora()).isEqualByComparingTo("0");
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT valor_nuevo->'procedenciaCartera'->>'nombreCorregido' FROM auditoria WHERE tabla='demandados' AND registro_id=?",String.class,creado.id())).isEqualTo("true");
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT des_client FROM legacy_operacion_origen WHERE cod_opera_normalizado='0001' AND analisis_id=(SELECT analisis_id FROM legacy_publicacion_cartera WHERE sucursal_id=?)",String.class,lab.sucursal)).isEqualTo("Persona sintética");
        assertThat(creado.procedenciaCartera()).isNull();
    }
    @Test void sugerenciaYCorreccionesFinancierasSeAuditanSinReescribirLaFuenteNiElPasado() throws Exception {
        var suggestion=publicar("0001");
        assertThat(suggestion.importesSugeridos().capital()).isEqualTo("10.001");
        assertThat(suggestion.importesSugeridos().gastosAdministrativos()).isEqualTo("20.002");
        assertThat(suggestion.importesSugeridos().mora()).isEqualTo("40.004");
        var created=demandados.crear(new DemandadoDto(null,caso,"Corregido M46",null,
                new java.math.BigDecimal("10.00"),new java.math.BigDecimal("30.00"),new java.math.BigDecimal("40.00"),
                null,null,null,new java.math.BigDecimal("3.00"),null,null,null,suggestion.procedenciaCartera().toString()));
        assertThat(created.costasProcesales()).isEqualByComparingTo("500.00");
        assertThat(created.gastosCobranza()).isEqualByComparingTo("350.00");
        assertThat(created.montoDemanda()).isEqualByComparingTo("933.00");
        String audit=LegacyCarteraTests.fixture.queryForObject("SELECT valor_nuevo::text FROM auditoria WHERE tabla='demandados' AND registro_id=?",String.class,created.id());
        var meta=tools.jackson.databind.json.JsonMapper.builder().build().readTree(audit).get("procedenciaCartera");
        assertThat(meta.get("versionAsignacion").asString()).isEqualTo("CARTERA-1");
        assertThat(new java.math.BigDecimal(meta.get("importesSugeridos").get("capital").asString())).isEqualByComparingTo("10.001");
        assertThat(new java.math.BigDecimal(meta.get("importesGuardados").get("gastosAdministrativos").asString())).isEqualByComparingTo("30.00");
        assertThat(new java.math.BigDecimal(meta.get("diferencias").get("capital").asString())).isEqualByComparingTo("-0.001");
        assertThat(new java.math.BigDecimal(meta.get("diferencias").get("gastosAdministrativos").asString())).isEqualByComparingTo("9.998");
        assertThat(new java.math.BigDecimal(meta.get("diferencias").get("mora").asString())).isEqualByComparingTo("-0.004");
        var next=lab.guardar(lab.admin,lab.sucursal,LegacyCarteraTests.xlsx("NUEVA"));
        servicio.publicar(lab.comando(lab.sucursal,next,1));
        assertThat(demandados.obtener(created.id())).isEqualTo(created);
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT valor_nuevo::text FROM auditoria WHERE tabla='demandados' AND registro_id=?",String.class,created.id())).isEqualTo(audit);
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT o.cap_vencid FROM legacy_operacion_origen o JOIN legacy_analisis a ON a.id=o.analisis_id JOIN legacy_lote l ON l.id=a.lote_id WHERE o.cod_opera_normalizado='0001' AND l.sucursal_id=?",java.math.BigDecimal.class,lab.sucursal)).isEqualByComparingTo("10.001");
    }
    @Test void versionDeAsignacionAnteriorObligaAConsultarDeNuevo() throws Exception {
        publicar("0001");
        var acceso=LegacyCarteraTests.context.getBean(LegacyPreparacionAcceso.class);
        var store=LegacyCarteraTests.context.getBean(LegacyPreviewStore.class);
        var fila=new com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository(LegacyCarteraTests.writerDs).buscarCartera(lab.sucursal,"0001");
        var old=store.referenciar(lab.admin,acceso.sesionId(),acceso.revisionContexto(),fila,"REGLA-ANTERIOR");
        assertThatThrownBy(()->demandados.crear(datos(old.toString(),"Obsoleto")))
                .isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT count(*) FROM demandados WHERE caso_id=?",Integer.class,caso)).isZero();
    }

    @Test void permisosAislamientoYRespuestasUniformes() throws Exception {
        publicar("A");
        for(String rol:List.of("Admin","Asistente","Asesor legal")) {
            int actor=rol.equals("Admin")?lab.admin:LegacyCarteraTests.actor(rol,lab.sucursal);
            LegacyCarteraTests.login(actor);
            assertThat(servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal," a ")).nombre()).isEqualTo("Persona sintética");
        }
        LegacyCarteraTests.login(lab.asistente);
        for(String c:List.of("A","INEXISTENTE"))
            assertThatThrownBy(()->servicio.buscarCartera(new LegacyCartera.Buscar(lab.otra,c))).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(()->servicio.buscarCartera(new LegacyCartera.Buscar(null,"A%"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,404));
        for(String rol:List.of("Gerente de sucursal","Gerencia general","Auditoria","Jefe de operaciones")) {
            LegacyCarteraTests.login(LegacyCarteraTests.actor(rol,lab.sucursal));
            assertThatThrownBy(()->servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"A"))).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }
    }
    @Test void duplicadosEIneligiblesNoTienenGanador() throws Exception {
        var g=lab.guardar(lab.admin,lab.sucursal,LegacyCarteraTests.xlsx("A"," a ","B"));
        servicio.publicar(lab.comando(lab.sucursal,g,0));
        assertThatThrownBy(()->servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"A"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,404));
        LegacyCarteraTests.fixture.update("UPDATE legacy_revision SET estado='BLOQUEADA' WHERE analisis_id=?",g.analisisId());
        assertThatThrownBy(()->servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"B"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,404));
    }
    @Test void expiracionYSustitucionRequierenConsultarDeNuevo() throws Exception {
        var a=publicar("A");
        var anterior=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        var b=lab.guardar(lab.admin,lab.sucursal,LegacyCarteraTests.xlsx("B"));
        servicio.publicar(lab.comando(lab.sucursal,b,1));
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(anterior);
        assertThatThrownBy(()->demandados.crear(datos(a.procedenciaCartera().toString(),"Viejo"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
        var s=servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"B"));
        LegacyCarteraTests.fixture.update("UPDATE legacy_lote SET creado_en=now()-interval '100 days',retener_hasta=now()-interval '1 day' WHERE id=?",b.loteId());
        assertThatThrownBy(()->servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"B"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,404));
        assertThatThrownBy(()->demandados.crear(datos(s.procedenciaCartera().toString(),"Expirado"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT count(*) FROM demandados WHERE caso_id=?",Integer.class,caso)).isZero();
    }
    @Test void referenciaLigadaASesionUsuarioContextoYCaso() throws Exception {
        var s=publicar("A");
        var token=s.procedenciaCartera().toString();
        LegacyCarteraTests.login(lab.admin); // Nueva sesión del mismo usuario.
        assertThatThrownBy(()->demandados.crear(datos(token,"Ajeno"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
        LegacyCarteraTests.login(lab.asistente);
        assertThatThrownBy(()->demandados.crear(datos(token,"Ajeno"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
        var otroToken=servicio.buscarCartera(new LegacyCartera.Buscar(null,"A"));
        var req=((org.springframework.web.context.request.ServletRequestAttributes)org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()).getRequest();
        LegacyCarteraTests.context.publishEvent(new com.ffdl.webjudicial.auth.service.VistaPreviaService.ContextoCambiado(req.getSession().getId()));
        assertThatThrownBy(()->demandados.crear(datos(otroToken.procedenciaCartera().toString(),"Contexto"))).isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
    }
    @Test void bloqueoDePublicacionDuraHastaCommitJudicial() throws Exception {
        var s=publicar("A");
        var g=lab.guardar(lab.admin,lab.sucursal,LegacyCarteraTests.xlsx("B"));
        // Guardar renueva la sesión: consultar de nuevo para obtener una referencia de esa sesión.
        s=servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"A"));
        var entrada=new CountDownLatch(1);var liberar=new CountDownLatch(1);var token=s.procedenciaCartera().toString();
        LegacyCarteraTests.cercoHook.set(()->{
            entrada.countDown();
            try {if(!liberar.await(8,TimeUnit.SECONDS)) throw new IllegalStateException("Sin liberación");}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
        });
        // Conservar la sesión a la que pertenece la referencia en el hilo del alta.
        var atributos=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        var seguridad=org.springframework.security.core.context.SecurityContextHolder.getContext();
        try(var pool=Executors.newFixedThreadPool(2)) {
            var alta=pool.submit(()->{org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(atributos);
                org.springframework.security.core.context.SecurityContextHolder.setContext(seguridad);
                try{return demandados.crear(datos(token,"Nombre"));}finally{lab.limpiarContexto();}});
            assertThat(entrada.await(5,TimeUnit.SECONDS)).isTrue();
            var publicando=pool.submit(()->{LegacyCarteraTests.login(lab.admin);try{return servicio.publicar(lab.comando(lab.sucursal,g,1));}finally{lab.limpiarContexto();}});
            try {
                long limite=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);boolean esperando=false;
                while(System.nanoTime()<limite){
                    esperando=Boolean.TRUE.equals(LegacyCarteraTests.fixture.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE usename='legacy_writer' AND wait_event_type='Lock')",Boolean.class));
                    if(esperando)break;Thread.sleep(10);
                }
                assertThat(esperando).isTrue();assertThat(publicando).isNotDone();
            }finally{liberar.countDown();LegacyCarteraTests.cercoHook.set(()->{});}
            assertThat(alta.get(8,TimeUnit.SECONDS).referenciaOrigen()).isEqualTo("A");
            assertThat(publicando.get(8,TimeUnit.SECONDS).version()).isEqualTo(2);
        }finally{liberar.countDown();LegacyCarteraTests.cercoHook.set(()->{});}
    }
    @Test void sustitucionQueGanaMientrasElAltaEsperaObligaANuevaConsulta() throws Exception {
        var s=publicar("A");
        var atributos=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        var autenticacion=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var g=lab.guardar(lab.admin,lab.sucursal,LegacyCarteraTests.xlsx("B"));
        var entrada=new CountDownLatch(1);var liberar=new CountDownLatch(1);
        LegacyCarteraTests.eventoHook.set(()->{
            entrada.countDown();
            try{if(!liberar.await(8,TimeUnit.SECONDS))throw new IllegalStateException("Sin liberación");}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
        });
        try(var pool=Executors.newFixedThreadPool(2)) {
            var publicando=pool.submit(()->{LegacyCarteraTests.login(lab.admin);try{return servicio.publicar(lab.comando(lab.sucursal,g,1));}finally{lab.limpiarContexto();}});
            assertThat(entrada.await(5,TimeUnit.SECONDS)).isTrue();
            var alta=pool.submit(()->{
                org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(atributos);
                var seguridad=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();seguridad.setAuthentication(autenticacion);
                org.springframework.security.core.context.SecurityContextHolder.setContext(seguridad);
                try{demandados.crear(datos(s.procedenciaCartera().toString(),"Obsoleto"));return 200;}
                catch(ResponseStatusException e){return e.getStatusCode().value();}finally{lab.limpiarContexto();}
            });
            try{
                long limite=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);boolean esperando=false;
                while(System.nanoTime()<limite){
                    esperando=Boolean.TRUE.equals(LegacyCarteraTests.fixture.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE usename='legacy_writer' AND query LIKE '%FOR SHARE%' AND wait_event_type='Lock')",Boolean.class));
                    if(esperando)break;Thread.sleep(10);
                }
                assertThat(esperando).isTrue();
            }finally{liberar.countDown();}
            assertThat(publicando.get(8,TimeUnit.SECONDS).version()).isEqualTo(2);
            assertThat(alta.get(8,TimeUnit.SECONDS)).isEqualTo(409);
        }finally{liberar.countDown();LegacyCarteraTests.eventoHook.set(()->{});}
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT count(*) FROM demandados WHERE caso_id=?",Integer.class,caso)).isZero();
    }

    @Test void revocacionYSucursalDistintaImpidenConsumirLaReferencia() throws Exception {
        var s=publicar("A");
        var otroCaso=LegacyCarteraTests.fixture.queryForObject("INSERT INTO casos(sucursal_id,correlativo) VALUES (?,1) RETURNING id",Integer.class,lab.otra);
        int original=caso;caso=otroCaso;
        assertThatThrownBy(()->demandados.crear(datos(s.procedenciaCartera().toString(),"Otro destino")))
                .isInstanceOfSatisfying(ResponseStatusException.class,e->codigo(e,409));
        caso=original;
        LegacyCarteraTests.fixture.update("UPDATE usuarios SET activo=false WHERE id=?",lab.admin);
        assertThatThrownBy(()->demandados.crear(datos(s.procedenciaCartera().toString(),"Revocado")))
                .isInstanceOf(org.springframework.security.authentication.DisabledException.class);
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT count(*) FROM demandados WHERE caso_id IN (?,?)",Integer.class,caso,otroCaso)).isZero();
    }

    @Test void rollbackDeAuditoriaYCompatibilidadManual() throws Exception {
        var s=publicar("A");
        var tx=new TransactionTemplate(LegacyCarteraTests.context.getBean("transactionManager",PlatformTransactionManager.class));
        assertThatThrownBy(()->tx.execute(status->{demandados.crear(datos(s.procedenciaCartera().toString(),"Rollback"));throw new IllegalStateException("Fallo posterior de auditoría sintético");})).isInstanceOf(IllegalStateException.class);
        assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT count(*) FROM demandados WHERE caso_id=?",Integer.class,caso)).isZero();
        var manual=demandados.crear(datos(null,"Manual"));assertThat(manual.origenDatos()).isEqualTo("MANUAL");
        var nuevo=demandados.crear(datos(s.procedenciaCartera().toString(),"Reintento"));assertThat(nuevo.referenciaOrigen()).isEqualTo("A");
    }
    @Test void falloRealDeAuditoriaRevierteYLiberaLaProteccion() throws Exception {
        var s=publicar("A");
        LegacyCarteraTests.fixture.execute("""
                CREATE FUNCTION public.m43_fallar_auditoria() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'Fallo sintético de auditoría M4.3'; END $$;
                CREATE TRIGGER m43_fallar_auditoria BEFORE INSERT ON public.auditoria
                FOR EACH ROW WHEN (NEW.tabla='demandados' AND NEW.valor_nuevo->>'nombre'='FALLAR_M43')
                EXECUTE FUNCTION public.m43_fallar_auditoria();
                """);
        try {
            assertThatThrownBy(()->demandados.crear(datos(s.procedenciaCartera().toString(),"FALLAR_M43")))
                    .isInstanceOf(RuntimeException.class);
            assertThat(LegacyCarteraTests.fixture.queryForObject("SELECT count(*) FROM demandados WHERE caso_id=?",Integer.class,caso)).isZero();
        } finally {
            LegacyCarteraTests.fixture.execute("DROP TRIGGER m43_fallar_auditoria ON public.auditoria; DROP FUNCTION public.m43_fallar_auditoria()");
        }
        var creado=demandados.crear(datos(s.procedenciaCartera().toString(),"Reintento tras auditoría"));
        assertThat(creado.origenDatos()).isEqualTo("CARTERA");
    }

    @Test void altasMultiplesCompartenProteccionSinBloquearseEntreSi() throws Exception {
        publicar("A","B");
        var a=servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"A"));
        var b=servicio.buscarCartera(new LegacyCartera.Buscar(lab.sucursal,"B"));
        var tx=new TransactionTemplate(LegacyCarteraTests.context.getBean("transactionManager",PlatformTransactionManager.class));
        var ids=tx.execute(status->demandados.crearParaCaso(caso,List.of(datos(a.procedenciaCartera().toString(),"Uno"),datos(b.procedenciaCartera().toString(),"Dos"))));
        assertThat(ids).hasSize(2);
    }
}
