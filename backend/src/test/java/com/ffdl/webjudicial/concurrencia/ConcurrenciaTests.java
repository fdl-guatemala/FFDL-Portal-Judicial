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
import com.ffdl.webjudicial.documentos.dto.DocumentoDto;
import com.ffdl.webjudicial.documentos.service.DocumentoService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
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
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

/** Cada trabajador usa una transaccion/conexion distinta en PostgreSQL de Testcontainers. */
@SpringBootTest
class ConcurrenciaTests {
    @Autowired CasoService casos;
    @Autowired DemandadoService demandados;
    @Autowired GrupoService grupos;
    @Autowired ActuacionService actuaciones;
    @Autowired DocumentoService documentos;
    @Autowired CasoRepository casoRepo;
    @Autowired DemandadoRepository demandadoRepo;
    @Autowired GrupoRepository grupoRepo;
    @Autowired SucursalRepository sucursalRepo;
    @Autowired UsuarioRepository usuarioRepo;
    @Autowired RolRepository rolRepo;
    @Autowired PlatformTransactionManager manager;
    @Autowired JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager em;
    private int admin, operativo, sucursal, destinoSucursal, caso, otroCaso, demandado, grupo, otroGrupo;
    private ExecutorService workers;

    @BeforeEach
    void preparar() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        workers = Executors.newFixedThreadPool(2);
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            String marca = UUID.randomUUID().toString().substring(0, 8);
            Sucursal a = sucursalRepo.save(new Sucursal("C" + marca, "Concurrencia"));
            Sucursal b = sucursalRepo.save(new Sucursal("D" + marca, "Destino"));
            sucursal = a.getId(); destinoSucursal = b.getId();
            grupo = grupoRepo.save(new Grupo("C" + marca, "Original")).getId();
            otroGrupo = grupoRepo.save(new Grupo("D" + marca, "Libre")).getId();
            Caso primero = new Caso(a, 1, LocalDate.of(2026, 1, 1));
            primero.setGrupo(grupoRepo.findById(grupo).orElseThrow());
            caso = casoRepo.save(primero).getId();
            otroCaso = casoRepo.save(new Caso(a, 2, primero.getFechaTrasladoJuridico())).getId();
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
            jdbc.update("delete from usuarios where id in (?,?)", admin, operativo);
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
        return new CasoDto(null, sede, correlativo, grupoId, null, null, LocalDate.of(2026, 1, 1), juzgado,
                null, null, null, null, null, false, false, false, false, false, false, false, false, null, version);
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

    private void relacion(boolean documento) {
        if (documento) documentos.crear(new DocumentoDto(null, caso, demandado, "Prueba", "/prueba", "application/pdf", 1, null, null));
        else actuaciones.crear(new ActuacionDto(null, caso, demandado, LocalDate.now(), "Prueba", null));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reasignarPrimeroImpideRegistrarRelacionConCasoAnterior(boolean documento) throws Exception {
        int resultado = esperarBloqueoYResolver(() -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L)),
                admin, () -> relacion(documento));
        assertThat(resultado).isEqualTo(403);
        assertThat(jdbc.queryForObject("select caso_id from demandados where id=?", Integer.class, demandado)).isEqualTo(otroCaso);
        assertThat(jdbc.queryForObject("select count(*) from " + (documento ? "documentos" : "actuaciones") + " where demandado_id=?", Integer.class, demandado)).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void relacionPrimeroImpideReasignacion(boolean documento) throws Exception {
        int resultado = esperarBloqueoYResolver(() -> relacion(documento), admin,
                () -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L)));
        assertThat(resultado).isEqualTo(409);
        assertThat(jdbc.queryForObject("select caso_id from demandados where id=?", Integer.class, demandado)).isEqualTo(caso);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void modificacionDeRelacionTambienEsperaYRevalidaDemandado(boolean documento) throws Exception {
        var id = new java.util.concurrent.atomic.AtomicReference<Integer>();
        assertThat(ejecutar(admin, () -> {
            if (documento) id.set(documentos.crear(new DocumentoDto(null, caso, null, "General", "/prueba", "application/pdf", 1, null, null)).id());
            else id.set(actuaciones.crear(new ActuacionDto(null, caso, null, LocalDate.now(), "General", null)).id());
        }, () -> {})).isEqualTo(200);
        int resultado = esperarBloqueoYResolver(() -> demandados.actualizar(demandado, demandadoDto(otroCaso, 0L)), admin, () -> {
            if (documento) documentos.actualizar(id.get(), new DocumentoDto(null, caso, demandado, "Individual", "/prueba", "application/pdf", 1, null, null));
            else actuaciones.actualizar(id.get(), new ActuacionDto(null, caso, demandado, LocalDate.now(), "Individual", null));
        });
        assertThat(resultado).isEqualTo(403);
        assertThat(jdbc.queryForObject("select demandado_id from " + (documento ? "documentos" : "actuaciones") + " where id=?", Integer.class, id.get())).isNull();
    }

    @Test
    void correlativosConcurrentesSoloPermitenUnaCreacion() throws Exception {
        assertThat(simultaneas(() -> casos.crear(casoDto(sucursal, 99, null, "A", null)),
                () -> casos.crear(casoDto(sucursal, 99, null, "B", null)))).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from casos where sucursal_id=? and correlativo=99", Integer.class, sucursal)).isEqualTo(1);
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
}
