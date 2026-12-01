package com.ffdl.webjudicial.concurrencia;

import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.casos.service.CasoService;
import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import com.ffdl.webjudicial.grupos.dto.GrupoDto;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.grupos.repository.GrupoRepository;
import com.ffdl.webjudicial.grupos.service.GrupoService;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import com.ffdl.webjudicial.documentos.dto.DocumentoActualizacionDto;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static com.ffdl.webjudicial.support.DocumentoFixtures.CATEGORIA_OTRO;
import static com.ffdl.webjudicial.support.DocumentoFixtures.pdf;

/** Cada trabajador usa una transaccion/conexion distinta en PostgreSQL de Testcontainers. */
@SpringBootTest
class ConcurrenciaTests {
    @TempDir static java.nio.file.Path almacenamientoDocumentos;

    @DynamicPropertySource
    static void almacenamiento(DynamicPropertyRegistry propiedades) {
        propiedades.add("app.documentos.storage-path", () -> almacenamientoDocumentos.toString());
    }

    @Autowired CasoService casos;
    @Autowired com.ffdl.webjudicial.correlativos.service.CorrelativoService correlativos;
    @Autowired DemandadoService demandados;
    @Autowired GrupoService grupos;
    @Autowired ActuacionService actuaciones;
    @Autowired DocumentoService documentos;
    @Autowired CasoRepository casoRepo;
    @Autowired DemandadoRepository demandadoRepo;
    @Autowired GrupoRepository grupoRepo;
    @Autowired com.ffdl.webjudicial.usuarios.service.UsuarioService administracion;
    @Autowired com.ffdl.webjudicial.casos.service.RegistroExpedienteService registro;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.ffdl.webjudicial.auditoria.service.AuditoriaService auditoriaService;
    @Autowired SucursalRepository sucursalRepo;
    @Autowired UsuarioRepository usuarioRepo;
    @Autowired RolRepository rolRepo;
    @Autowired PlatformTransactionManager manager;
    @Autowired JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager em;
    private int admin, operativo, sucursal, destinoSucursal, caso, otroCaso, demandado, grupo, otroGrupo;
    private ExecutorService workers;
    private String prefijoRegistro;

    @BeforeEach
    void preparar() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        workers = Executors.newFixedThreadPool(2);
        prefijoRegistro = "R" + UUID.randomUUID().toString().substring(0, 12);
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            String marca = UUID.randomUUID().toString().substring(0, 8);
            Sucursal a = sucursalRepo.save(new Sucursal("C" + marca, "Concurrencia"));
            Sucursal b = sucursalRepo.save(new Sucursal("D" + marca, "Destino"));
            sucursal = a.getId(); destinoSucursal = b.getId();
            grupo = grupoRepo.save(new Grupo("C" + marca, "Original")).getId();
            otroGrupo = grupoRepo.save(new Grupo("D" + marca, "Libre")).getId();
            Caso primero = new Caso(a, 1, LocalDate.of(2026, 1, 1));
        primero.setDemandaPresentada(false);
            primero.setGrupo(grupoRepo.findById(grupo).orElseThrow());
            caso = casoRepo.save(primero).getId();
            var segundo = new Caso(a, 2, primero.getFechaTrasladoJuridico()); segundo.setDemandaPresentada(false);
            otroCaso = casoRepo.save(segundo).getId();
            demandado = demandadoRepo.save(new Demandado(caso, "Prueba concurrente")).getId();
            admin = usuarioRepo.save(new Usuario("Admin pruebas", marca + "@example.test", "sin-login",
                    rolRepo.findByNombre("Admin").orElseThrow(), null)).getId();
            operativo = usuarioRepo.save(new Usuario("Operador pruebas", "o" + marca + "@example.test", "sin-login",
                    rolRepo.findByNombre("Asistente").orElseThrow(), a)).getId();
        });
    }

    @AfterEach
    void limpiar() throws Exception {
        workers.shutdownNow();
        assertThat(workers.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        SecurityContextHolder.clearContext();
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            jdbc.update("delete from auditoria where usuario_id in (?,?)", admin, operativo);
            jdbc.update("delete from actuaciones where caso_id in (select id from casos where sucursal_id in (?,?))", sucursal, destinoSucursal);
            jdbc.update("delete from documentos where caso_id in (select id from casos where sucursal_id in (?,?))", sucursal, destinoSucursal);
            jdbc.update("delete from demandados where caso_id in (select id from casos where sucursal_id in (?,?))", sucursal, destinoSucursal);
            jdbc.update("delete from casos where sucursal_id in (?,?)", sucursal, destinoSucursal);
            jdbc.update("delete from grupos where id in (?,?)", grupo, otroGrupo);
            jdbc.update("delete from grupos where codigo like ?", prefijoRegistro + "%");
            jdbc.update("delete from usuarios where id in (?,?)", admin, operativo);
            jdbc.update("delete from correlativos_sucursal where sucursal_id in (?,?)", sucursal, destinoSucursal);
            jdbc.update("delete from sucursales where id in (?,?)", sucursal, destinoSucursal);
        });
    }

    private int ejecutar(int actor, Runnable trabajo, Runnable antesCommit) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(Integer.toString(actor), null,
                List.of(new SimpleGrantedAuthority(actor == admin ? "ROLE_Admin" : "ROLE_Asistente"))));
        SecurityContextHolder.setContext(context);
        try {
            new TransactionTemplate(manager).executeWithoutResult(tx -> { trabajo.run(); antesCommit.run(); });
            return 200;
        } catch (ResponseStatusException e) {
            return e.getStatusCode().value();
        } catch (org.springframework.security.access.AccessDeniedException e) {
            return 403;
        } catch (org.springframework.dao.DataIntegrityViolationException | org.springframework.dao.OptimisticLockingFailureException e) {
            return 409;
        } finally { SecurityContextHolder.clearContext(); }
    }

    private static void esperar(CountDownLatch latch) {
        try { assertThat(latch.await(12, TimeUnit.SECONDS)).isTrue(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
    }

    private List<Integer> simultaneas(Runnable a, Runnable b) throws Exception {
        CountDownLatch listas = new CountDownLatch(2), inicio = new CountDownLatch(1);
        Future<Integer> primera = workers.submit(() -> ejecutar(admin, () -> { listas.countDown(); esperar(inicio); a.run(); }, () -> {}));
        Future<Integer> segunda = workers.submit(() -> ejecutar(admin, () -> { listas.countDown(); esperar(inicio); b.run(); }, () -> {}));
        esperar(listas); inicio.countDown();
        return List.of(primera.get(20, TimeUnit.SECONDS), segunda.get(20, TimeUnit.SECONDS));
    }

    private int esperarBloqueoYResolver(Runnable primera, int segundoActor, Runnable segunda) throws Exception {
        CountDownLatch bloqueada = new CountDownLatch(1), commit = new CountDownLatch(1);
        Future<Integer> a = workers.submit(() -> ejecutar(admin, primera, () -> { bloqueada.countDown(); esperar(commit); }));
        Future<Integer> b = null;
        try {
            esperar(bloqueada);
            b = workers.submit(() -> ejecutar(segundoActor, segunda, () -> {}));
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            boolean esperaObservada = false;
            while (System.nanoTime() < limite) {
                int esperando = jdbc.queryForObject("select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock'", Integer.class);
                if (esperando > 0) { esperaObservada = true; break; }
                Thread.sleep(20);
            }
            assertThat(esperaObservada).as("PostgreSQL debe observar una transaccion esperando el bloqueo").isTrue();
        } finally { commit.countDown(); }
        assertThat(a.get(15, TimeUnit.SECONDS)).isEqualTo(200);
        return b.get(15, TimeUnit.SECONDS);
    }

    private CasoDto casoDto(int sede, int correlativo, Integer grupoId, String juzgado, Long version) {
        return new CasoDto(null, sede, correlativo, grupoId, null, null, LocalDate.of(2026, 1, 1), null,
                juzgado, null, null, null, null, false, false, false, false, false, false, false, false, null, version);
    }

    private DemandadoDto demandadoDto(int padre, Long version) {
        return new DemandadoDto(null, padre, "Editado", null, null, null, null, null, null, null, null, null, null, version);
    }

    @Test
    void dosEdicionesDelMismoCasoNoPierdenCambios() throws Exception {
        var resultados = simultaneas(() -> casos.actualizar(caso, casoDto(sucursal, 1, grupo, "A", 0L)),
                () -> casos.actualizar(caso, casoDto(sucursal, 1, grupo, "B", 0L)));
        assertThat(resultados).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select version from casos where id=?", Long.class, caso)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from auditoria where tabla='casos' and registro_id=?", Integer.class, caso)).isEqualTo(1);
    }

    @Test
    void versionJpaDetectaEscriturasSimultaneasAunqueNoPasenPorElBloqueoDeServicio() throws Exception {
        CountDownLatch leidas = new CountDownLatch(2);
        Runnable editar = () -> {
            Caso entidad = em.find(Caso.class, caso);
            leidas.countDown(); esperar(leidas);
            entidad.setJuzgado(Thread.currentThread().getName());
        };
        assertThat(simultaneas(editar, editar)).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select version from casos where id=?", Long.class, caso)).isEqualTo(1L);
    }

    @Test
    void trasladoRevalidaSucursalDeEditorQueYaHabiaLeidoElCaso() throws Exception {
        int resultado = esperarBloqueoYResolver(() -> casos.actualizar(caso, casoDto(destinoSucursal, 1, grupo, null, 0L)),
                operativo, () -> casos.actualizar(caso, casoDto(sucursal, 1, grupo, "No guardar", 0L)));
        assertThat(resultado).isEqualTo(404);
        assertThat(jdbc.queryForObject("select sucursal_id from casos where id=?", Integer.class, caso)).isEqualTo(destinoSucursal);
    }

    private void relacionDocumento() {
        documentos.crear(pdf("Prueba.pdf"), caso, demandado, CATEGORIA_OTRO);
    }

    @Test
    void reasignarPrimeroImpideRegistrarDocumentoConCasoAnterior() throws Exception {
        int resultado = esperarBloqueoYResolver(() -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L)),
                admin, this::relacionDocumento);
        assertThat(resultado).isEqualTo(403);
        assertThat(jdbc.queryForObject("select caso_id from demandados where id=?", Integer.class, demandado)).isEqualTo(otroCaso);
        assertThat(jdbc.queryForObject("select count(*) from documentos where demandado_id=?", Integer.class, demandado)).isZero();
    }

    @Test
    void documentoPrimeroImpideReasignacion() throws Exception {
        int resultado = esperarBloqueoYResolver(this::relacionDocumento, admin,
                () -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L)));
        assertThat(resultado).isEqualTo(409);
        assertThat(jdbc.queryForObject("select caso_id from demandados where id=?", Integer.class, demandado)).isEqualTo(caso);
    }

    @Test
    void modificacionDeDocumentoTambienEsperaYRevalidaDemandado() throws Exception {
        var id = new java.util.concurrent.atomic.AtomicReference<Integer>();
        assertThat(ejecutar(admin, () -> id.set(documentos.crear(pdf("General.pdf"), caso, null,
                CATEGORIA_OTRO).id()), () -> {})).isEqualTo(200);
        int resultado = esperarBloqueoYResolver(() -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L)), admin,
                () -> documentos.actualizar(id.get(), new DocumentoActualizacionDto(caso, demandado, "Individual",
                        CATEGORIA_OTRO, 0L)));
        assertThat(resultado).isEqualTo(403);
        assertThat(jdbc.queryForObject("select demandado_id from documentos where id=?", Integer.class, id.get())).isNull();
    }

    @Test
    void altaDeActuacionYReasignacionConcurrentesConservanExpedientes() throws Exception {
        assertThat(simultaneas(
                () -> actuaciones.crear(new ActuacionDto(null, caso, demandado, LocalDate.now(), "M2", null, 0L)),
                () -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L))))
                .containsExactlyInAnyOrder(200, 200);
        assertThat(jdbc.queryForObject("select count(*) from actuaciones where caso_id=? and demandado_id is null",
                Integer.class, caso)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select caso_id from demandados where id=?", Integer.class, demandado))
                .isEqualTo(otroCaso);
    }

    @Test
    void correlativosConcurrentesAsignanNumerosDistintos() throws Exception {
        assertThat(simultaneas(() -> casos.crear(casoDto(sucursal, 99, null, "A", null)),
                () -> casos.crear(casoDto(sucursal, 99, null, "B", null)))).containsExactlyInAnyOrder(200, 200);
        assertThat(jdbc.queryForObject("select count(*) from casos where sucursal_id=? and correlativo in (351,352)", Integer.class, sucursal)).isEqualTo(2);
    }

    @Test
    void seleccionaElPrimerHuecoPorSucursalSinReusarNumerosDebajoDelContador() throws Exception {
        jdbc.update("insert into correlativos_sucursal(sucursal_id,siguiente) values (?,351)", sucursal);
        jdbc.update("insert into casos(sucursal_id,correlativo) values (?,351),(?,352),(?,354),(?,353)",
                sucursal, sucursal, sucursal, destinoSucursal);
        assertThat(ejecutar(operativo, () -> assertThat(correlativos.prever(sucursal)).isEqualTo(353),
                () -> {})).isEqualTo(200);
        assertThat(ejecutar(operativo, () -> casos.crear(casoDto(sucursal, 1, null, null, null)),
                () -> {})).isEqualTo(200);
        assertThat(ejecutar(operativo, () -> assertThat(correlativos.prever(sucursal)).isEqualTo(355),
                () -> {})).isEqualTo(200);
        assertThat(ejecutar(admin, () -> assertThat(correlativos.prever(destinoSucursal)).isEqualTo(351),
                () -> {})).isEqualTo(200);
    }

    @Test
    void ultimoCorrelativoSoloSeAsignaUnaVezYSuAgotamientoEsPorSucursal() throws Exception {
        int ultimo = Integer.MAX_VALUE;
        long agotado = (long) ultimo + 1;
        jdbc.update("insert into correlativos_sucursal(sucursal_id,siguiente) values (?,?),(?,?)",
                sucursal, ultimo, destinoSucursal, ultimo);
        assertThat(ejecutar(operativo, () -> assertThat(correlativos.prever(sucursal)).isEqualTo(ultimo),
                () -> {})).isEqualTo(200);
        assertThat(jdbc.queryForObject("select siguiente from correlativos_sucursal where sucursal_id=?", Long.class,
                sucursal)).isEqualTo(ultimo);

        assertThat(simultaneas(() -> casos.crear(casoDto(sucursal, 1, null, "Último A", null)),
                () -> casos.crear(casoDto(sucursal, 1, null, "Último B", null))))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(ejecutar(operativo, () -> correlativos.prever(sucursal), () -> {})).isEqualTo(409);
        assertThat(ejecutar(admin, () -> casos.crear(casoDto(destinoSucursal, 1, null, null, null)),
                () -> {})).isEqualTo(200);
        assertThat(jdbc.queryForList("""
                select sucursal_id from casos where correlativo=? and sucursal_id in (?,?) order by sucursal_id
                """, Integer.class, ultimo, sucursal, destinoSucursal)).containsExactly(sucursal, destinoSucursal);
        assertThat(jdbc.queryForList("select siguiente from correlativos_sucursal where sucursal_id in (?,?)",
                Long.class, sucursal, destinoSucursal)).containsExactly(agotado, agotado);
        assertThat(ejecutar(admin, () -> correlativos.configurar(sucursal,
                new com.ffdl.webjudicial.correlativos.dto.CorrelativoDto((long) ultimo - 1, agotado)),
                () -> {})).isEqualTo(409);
    }

    @Test
    void altaOrdinariaEsperaElCercoHistoricoYConservaAmbosNumeros() throws Exception {
        jdbc.update("insert into correlativos_sucursal(sucursal_id,siguiente) values (?,351)", sucursal);
        int resultado = esperarBloqueoYResolver(() -> {
            jdbc.execute("lock table correlativos_sucursal in share mode");
            jdbc.execute("lock table casos in share row exclusive mode");
            jdbc.update("insert into casos(sucursal_id,correlativo) values (?,350)", sucursal);
        }, operativo, () -> casos.crear(casoDto(sucursal, 350, null, null, null)));
        assertThat(resultado).isEqualTo(200);
        assertThat(jdbc.queryForList("select correlativo from casos where sucursal_id=? and correlativo>=350 order by correlativo",
                Integer.class, sucursal)).containsExactly(350, 351);
        assertThat(jdbc.queryForObject("select siguiente from correlativos_sucursal where sucursal_id=?",
                Long.class, sucursal)).isEqualTo(352L);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, Integer.MAX_VALUE})
    void trasladoConservaCorrelativoYDejaReservadoSuNumeroEnAmbasSucursales(int numero) {
        jdbc.update("update casos set correlativo=? where id=?", numero, otroCaso);
        assertThat(ejecutar(admin, () ->
                casos.actualizar(otroCaso, casoDto(destinoSucursal, numero, null, null, 0L)), () -> {})).isEqualTo(200);
        assertThat(jdbc.queryForObject("select correlativo from casos where id=?", Integer.class, otroCaso)).isEqualTo(numero);
        assertThat(jdbc.queryForObject("select sucursal_id from casos where id=?", Integer.class, otroCaso)).isEqualTo(destinoSucursal);
        long siguiente = (long) numero + 1;
        assertThat(jdbc.queryForList("select siguiente from correlativos_sucursal where sucursal_id in (?,?)",
                Long.class, sucursal, destinoSucursal)).containsExactly(siguiente, siguiente);
        if (numero == Integer.MAX_VALUE) {
            assertThat(ejecutar(admin, () -> correlativos.prever(sucursal), () -> {})).isEqualTo(409);
            assertThat(ejecutar(admin, () -> correlativos.prever(destinoSucursal), () -> {})).isEqualTo(409);
        }
    }

    @Test
    void trasladoElevadoRespetaUnaReservaHistoricaMayorEnDestino() {
        int historico = Integer.MAX_VALUE - 3;
        long reservado = Integer.MAX_VALUE - 1L;
        jdbc.update("update casos set correlativo=? where id=?", historico, otroCaso);
        jdbc.update("insert into correlativos_sucursal(sucursal_id,siguiente) values (?,?)", destinoSucursal, reservado);
        assertThat(ejecutar(admin, () -> casos.actualizar(otroCaso,
                casoDto(destinoSucursal, historico, null, null, 0L)), () -> {})).isEqualTo(200);
        assertThat(jdbc.queryForList("""
                select siguiente from correlativos_sucursal where sucursal_id in (?,?) order by sucursal_id
                """, Long.class, sucursal, destinoSucursal)).containsExactly(historico + 1L, reservado);
        assertThat(ejecutar(admin, () -> assertThat(correlativos.prever(destinoSucursal)).isEqualTo((int) reservado),
                () -> {})).isEqualTo(200);
    }

    @Test
    void unGrupoNoPuedeVincularseADosCasosSimultaneamente() throws Exception {
        assertThat(simultaneas(() -> casos.actualizar(caso, casoDto(sucursal, 1, otroGrupo, null, 0L)),
                () -> casos.actualizar(otroCaso, casoDto(sucursal, 2, otroGrupo, null, 0L))))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from casos where grupo_id=?", Integer.class, otroGrupo)).isEqualTo(1);
    }

    @Test
    void gruposYDemandadosRechazanFormulariosAntiguos() {
        assertThat(ejecutar(admin, () -> grupos.actualizar(grupo, new GrupoDto(null, "G" + grupo, "Nuevo", 0L)), () -> {})).isEqualTo(200);
        assertThat(ejecutar(admin, () -> grupos.actualizar(grupo, new GrupoDto(null, "G" + grupo, "Viejo", 0L)), () -> {})).isEqualTo(409);
        assertThat(ejecutar(admin, () -> demandados.actualizar(demandado, demandadoDto(caso, 0L)), () -> {})).isEqualTo(200);
        assertThat(ejecutar(admin, () -> demandados.actualizar(demandado, demandadoDto(caso, 0L)), () -> {})).isEqualTo(409);
    }

    @Test
    void exigirVersionNoPermiteModificarSinVersion() {
        assertThat(ejecutar(admin, () -> casos.actualizar(caso, casoDto(sucursal, 1, grupo, "No", null)), () -> {})).isEqualTo(400);
        assertThat(ejecutar(admin, () -> grupos.actualizar(grupo, new GrupoDto(null, "G" + grupo, "No", null)), () -> {})).isEqualTo(400);
        assertThat(ejecutar(admin, () -> demandados.actualizar(demandado, demandadoDto(caso, null)), () -> {})).isEqualTo(400);
    }

    @Test
    void falloPosteriorAEscrituraFinancieraRevierteDatosYVersionEnOtraTransaccion() {
        String consulta = "select nombre,capital,saldo_sistema,costas_procesales,version,caso_id from demandados where id=?";
        var anterior = new TransactionTemplate(manager).execute(tx -> jdbc.queryForMap(consulta, demandado));
        var transaccionFallida = new java.util.concurrent.atomic.AtomicLong();
        var formulario = new DemandadoDto(null, caso, "No conservar", null, new java.math.BigDecimal("100.00"),
                null, null, null, null, null, null, null, null, 0L);
        assertThatThrownBy(() -> ejecutar(admin, () -> demandados.actualizar(demandado, formulario), () -> {
            // saveAndFlush ya envio el UPDATE a PostgreSQL, aun sin commit.
            var escrito = jdbc.queryForMap(consulta, demandado);
            assertThat((java.math.BigDecimal) escrito.get("capital")).isEqualByComparingTo("100");
            assertThat((java.math.BigDecimal) escrito.get("saldo_sistema")).isEqualByComparingTo("100");
            assertThat((java.math.BigDecimal) escrito.get("costas_procesales")).isEqualByComparingTo("500");
            assertThat(((Number) escrito.get("version")).longValue()).isEqualTo(1);
            transaccionFallida.set(jdbc.queryForObject("select txid_current()", Long.class));
            throw new IllegalStateException("Fallo simulado despues de escritura financiera");
        })).isInstanceOf(IllegalStateException.class).hasMessage("Fallo simulado despues de escritura financiera");
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            assertThat(jdbc.queryForObject("select txid_current()", Long.class)).isNotEqualTo(transaccionFallida.get());
            assertThat(jdbc.queryForMap(consulta, demandado)).isEqualTo(anterior);
        });
    }

    @Test
    void auditoriaExigeTransaccionActivaSinCrearUnaIndependiente() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                Integer.toString(operativo), null, List.of(new SimpleGrantedAuthority("ROLE_Asistente"))));
        long cantidad = jdbc.queryForObject("select count(*) from auditoria", Long.class);
        var evento = new com.ffdl.webjudicial.auditoria.dto.AuditoriaDto(null, operativo, "MODIFICAR", "casos", caso,
                null, java.util.Map.of("juzgado", "No guardar"), null);
        assertThatThrownBy(() -> auditoriaService.crear(evento))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertThat(jdbc.queryForObject("select count(*) from auditoria", Long.class)).isEqualTo(cantidad);
    }

    @Test
    void intentoDeSuplantacionRevierteCambioDeNegocioYAuditoriaEnOtraTransaccion() {
        String consulta = "select no_expediente,version from casos where id=?";
        var anterior = new TransactionTemplate(manager).execute(tx -> jdbc.queryForMap(consulta, caso));
        long eventos = jdbc.queryForObject("select count(*) from auditoria", Long.class);
        int resultado = ejecutar(operativo, () -> {
            casos.actualizar(caso, casoDto(sucursal, 1, grupo, "No conservar", 0L));
            assertThat(jdbc.queryForObject("select version from casos where id=?", Long.class, caso)).isEqualTo(1L);
            auditoriaService.crear(new com.ffdl.webjudicial.auditoria.dto.AuditoriaDto(null, admin, "MODIFICAR",
                    "casos", caso, null, java.util.Map.of("juzgado", "Suplantado"), null));
        }, () -> {});
        assertThat(resultado).isEqualTo(403);
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            assertThat(jdbc.queryForMap(consulta, caso)).isEqualTo(anterior);
            assertThat(jdbc.queryForObject("select count(*) from auditoria", Long.class)).isEqualTo(eventos);
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"crearDemandado", "editarDemandado", "crearGrupo", "editarGrupo",
            "crearDocumento", "editarDocumento", "crearUsuario", "editarUsuario", "eliminarUsuario"})
    void falloDeAuditoriaRevierteCadaOperacionPendiente(String operacion) {
        Integer documento = new TransactionTemplate(manager).execute(tx -> {
            var doc = new com.ffdl.webjudicial.documentos.entity.Documento(caso, null, "Original", "/original", "application/pdf", 5, admin);
            em.persist(doc);
            return doc.getId();
        });
        var anterior = new TransactionTemplate(manager).execute(tx -> estadoOperaciones());
        com.ffdl.webjudicial.auditoria.service.AuditoriaService spy = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoriaService);
        org.mockito.Mockito.doAnswer(invocacion -> {
            invocacion.callRealMethod();
            em.flush();
            throw new IllegalStateException("Fallo de auditoria pendiente");
        }).when(spy).crear(org.mockito.ArgumentMatchers.any());
        Runnable trabajo = () -> {
            switch (operacion) {
                case "crearDemandado" -> demandados.crear(new DemandadoDto(null, caso, "Nuevo", null,
                        java.math.BigDecimal.TEN, null, null, null, null, null, null, null, null, null));
                case "editarDemandado" -> demandados.actualizar(demandado, demandadoDto(caso, 0L));
                case "crearGrupo" -> grupos.crear(new GrupoDto(null, prefijoRegistro, "Nuevo", null));
                case "editarGrupo" -> grupos.actualizar(grupo, new GrupoDto(null, prefijoRegistro, "Editado", 0L));
                case "crearDocumento" -> documentos.crear(pdf("Nuevo.pdf"), caso, null, CATEGORIA_OTRO);
                case "editarDocumento" -> documentos.actualizar(documento, new DocumentoActualizacionDto(caso, null, "Editado", CATEGORIA_OTRO, 0L));
                case "crearUsuario" -> administracion.crear(usuarioEntrada("nuevo-" + prefijoRegistro + "@example.test"));
                case "editarUsuario" -> administracion.actualizar(operativo, usuarioEntrada("editado-" + prefijoRegistro + "@example.test"));
                case "eliminarUsuario" -> administracion.eliminar(operativo, 0L);
            }
        };
        assertThatThrownBy(() -> ejecutar(admin, trabajo, () -> {})).isInstanceOf(IllegalStateException.class)
                .hasMessage("Fallo de auditoria pendiente");
        new TransactionTemplate(manager).executeWithoutResult(tx -> assertThat(estadoOperaciones()).isEqualTo(anterior));
    }

    private com.ffdl.webjudicial.usuarios.dto.UsuarioDto usuarioEntrada(String correo) {
        int rol = new TransactionTemplate(manager).execute(tx -> rolRepo.findByNombre("Asistente").orElseThrow().getId());
        return new com.ffdl.webjudicial.usuarios.dto.UsuarioDto(null, "Editado", correo, "Solo-pruebas-123!", rol, sucursal, true, null, 0L);
    }

    private java.util.Map<String, Object> estadoOperaciones() {
        return jdbc.queryForMap("select "
                + "(select jsonb_agg(to_jsonb(d) order by id)::text from demandados d) personas, "
                + "(select jsonb_agg(to_jsonb(g) order by id)::text from grupos g) grupos, "
                + "(select jsonb_agg(to_jsonb(d) order by id)::text from documentos d) documentos, "
                + "(select jsonb_agg(jsonb_build_array(id,nombre,correo,rol_id,sucursal_id,activo) order by id)::text from usuarios) usuarios, "
                + "(select count(*) from auditoria) eventos");
    }

    @Test
    void eliminacionConReferenciasConservaUsuarioYAuditoriaHistorica() {
        ejecutar(operativo, () -> auditoriaService.crear(new com.ffdl.webjudicial.auditoria.dto.AuditoriaDto(null,
                operativo, "CREAR", "casos", caso, null, java.util.Map.of("referencia", "Conservar"), null)), () -> {});
        long cantidad = jdbc.queryForObject("select count(*) from auditoria", Long.class);
        assertThat(ejecutar(admin, () -> administracion.eliminar(operativo, 0L), () -> {})).isEqualTo(409);
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            assertThat(usuarioRepo.existsById(operativo)).isTrue();
            assertThat(jdbc.queryForObject("select count(*) from auditoria", Long.class)).isEqualTo(cantidad);
            assertThat(jdbc.queryForObject("select count(*) from auditoria where usuario_id=?", Integer.class, operativo)).isEqualTo(1);
        });
    }

    private com.ffdl.webjudicial.casos.dto.RegistroCompletoDto registroDto(int correlativo, String codigo, boolean fallaFinanzas) {
        var persona = new com.ffdl.webjudicial.casos.dto.DemandadoRegistroDto(null, null, "Individual", null,
                new java.math.BigDecimal("100"), null, null, null, null, null, null);
        var invalido = new com.ffdl.webjudicial.casos.dto.DemandadoRegistroDto(null, null, "Desbordamiento", null,
                new java.math.BigDecimal("9999999999.99"), java.math.BigDecimal.ONE, null, null, null, null, null);
        return new com.ffdl.webjudicial.casos.dto.RegistroCompletoDto(casoDto(sucursal, correlativo, null, null, null),
                new com.ffdl.webjudicial.casos.dto.GrupoNuevoDto(null, codigo, "Nuevo"),
                fallaFinanzas ? List.of(persona, invalido) : List.of(persona));
    }

    private com.ffdl.webjudicial.casos.dto.VincularGrupoDto vinculo(String codigo) {
        return new com.ffdl.webjudicial.casos.dto.VincularGrupoDto(0L,
                new com.ffdl.webjudicial.casos.dto.GrupoNuevoDto(null, codigo, "Nuevo"));
    }

    private java.util.Map<String, Object> conteosRegistro() {
        return jdbc.queryForMap("select (select count(*) from casos) casos, (select count(*) from grupos) grupos, "
                + "(select count(*) from demandados) demandados, (select count(*) from auditoria) auditoria");
    }

    @Test
    void falloDelUltimoDemandadoRevierteCasoGrupoPrimerDemandadoYAuditoria() {
        var anterior = new TransactionTemplate(manager).execute(tx -> conteosRegistro());
        assertThat(ejecutar(operativo, () -> registro.registrar(registroDto(41, prefijoRegistro, true)), () -> {})).isEqualTo(400);
        new TransactionTemplate(manager).executeWithoutResult(tx -> assertThat(conteosRegistro()).isEqualTo(anterior));
    }

    @Test
    void falloDespuesDeAuditarRevierteRegistroCompleto() {
        var anterior = new TransactionTemplate(manager).execute(tx -> conteosRegistro());
        // Configurar el spy real sin invocar el interceptor MANDATORY fuera de una transaccion.
        com.ffdl.webjudicial.auditoria.service.AuditoriaService auditoriaSpy =
                org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoriaService);
        org.mockito.Mockito.doAnswer(invocacion -> {
            Object resultado = invocacion.callRealMethod();
            var evento = (com.ffdl.webjudicial.auditoria.dto.AuditoriaDto) invocacion.getArgument(0);
            if (evento.accion().equals("VINCULAR_GRUPO")) {
                em.flush();
                assertThat(jdbc.queryForObject("select count(*) from grupos where codigo=?", Integer.class, prefijoRegistro)).isEqualTo(1);
                throw new IllegalStateException("Fallo posterior a auditoria");
            }
            return resultado;
        }).when(auditoriaSpy).crear(org.mockito.ArgumentMatchers.any());
        assertThatThrownBy(() -> ejecutar(operativo, () -> registro.registrar(registroDto(41, prefijoRegistro, false)), () -> {}))
                .isInstanceOf(IllegalStateException.class).hasMessage("Fallo posterior a auditoria");
        new TransactionTemplate(manager).executeWithoutResult(tx -> assertThat(conteosRegistro()).isEqualTo(anterior));
    }

    @Test
    void vinculacionesSimultaneasSoloCreanUnGrupoSinHuerfanos() throws Exception {
        assertThat(simultaneas(() -> registro.vincular(otroCaso, vinculo(prefijoRegistro + "A")),
                () -> registro.vincular(otroCaso, vinculo(prefijoRegistro + "B")))).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from grupos where codigo like ?", Integer.class, prefijoRegistro + "%")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from casos where id=? and grupo_id is not null", Integer.class, otroCaso)).isEqualTo(1);
    }

    @Test
    void registrosConcurrentesConCodigoDuplicadoNoDejanCasosParciales() throws Exception {
        assertThat(simultaneas(() -> registro.registrar(registroDto(41, prefijoRegistro, false)),
                () -> registro.registrar(registroDto(42, prefijoRegistro, false)))).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from grupos where codigo=?", Integer.class, prefijoRegistro)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from casos where sucursal_id=? and correlativo = 351", Integer.class, sucursal)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from demandados where caso_id in (select id from casos where sucursal_id=? and correlativo = 351)", Integer.class, sucursal)).isEqualTo(1);
    }

    @Test
    void trasladoConcurrenteRevalidaSucursalAntesDeCrearGrupo() throws Exception {
        int resultado = esperarBloqueoYResolver(() -> casos.actualizar(otroCaso, casoDto(destinoSucursal, 2, null, null, 0L)),
                operativo, () -> registro.vincular(otroCaso, vinculo(prefijoRegistro)));
        assertThat(resultado).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from grupos where codigo=?", Integer.class, prefijoRegistro)).isZero();
    }

    @Test
    void edicionesFinancierasConcurrentesNoMezclanBasesNiDerivados() throws Exception {
        java.util.function.Function<String, DemandadoDto> formulario = capital -> new DemandadoDto(null, caso,
                "Finanzas", null, new java.math.BigDecimal(capital), null, null, new java.math.BigDecimal("999"),
                null, new java.math.BigDecimal("999"), null, null, null, 0L);
        assertThat(simultaneas(() -> demandados.actualizar(demandado, formulario.apply("100.00")),
                () -> demandados.actualizar(demandado, formulario.apply("200.00"))))
                .containsExactlyInAnyOrder(200, 409);
        var fila = jdbc.queryForMap("select capital,saldo_sistema,costas_procesales,version from demandados where id=?", demandado);
        var capital = (java.math.BigDecimal) fila.get("capital");
        assertThat((java.math.BigDecimal) fila.get("saldo_sistema")).isEqualByComparingTo(capital);
        assertThat((java.math.BigDecimal) fila.get("costas_procesales"))
                .isEqualByComparingTo(new java.math.BigDecimal("999"));
        assertThat(((Number) fila.get("version")).longValue()).isEqualTo(1);
    }
}
