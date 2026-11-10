package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import com.ffdl.webjudicial.catalogos.CatalogoCondicion;
import com.ffdl.webjudicial.oficiales.dto.OficialDto;
import com.ffdl.webjudicial.oficiales.service.OficialService;
import com.ffdl.webjudicial.tiposjuicio.dto.TipoJuicioDto;
import com.ffdl.webjudicial.tiposjuicio.service.TipoJuicioService;
import com.ffdl.webjudicial.tiposgarantia.dto.TipoGarantiaDto;
import com.ffdl.webjudicial.tiposgarantia.service.TipoGarantiaService;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Sin transacción de test: se verifica la reversión real al salir del servicio. */
// Libera el pool de este contexto adicional al finalizar sus pruebas.
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
class CatalogosTransaccionTests {
    @Autowired OficialService oficiales;
    @Autowired com.ffdl.webjudicial.juzgados.service.JuzgadoService juzgados;
    @Autowired TipoJuicioService juicios;
    @Autowired TipoGarantiaService garantias;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired CasoRepository casos;
    @Autowired AuditoriaRepository eventos;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager manager;
    @Autowired com.ffdl.webjudicial.correlativos.service.CorrelativoService correlativos;
    @Autowired com.ffdl.webjudicial.casos.service.CasoService casosService;
    @MockitoSpyBean AuditoriaService auditoria;

    private Integer usuarioId;
    private Integer sucursalId;
    private Integer casoCreado;
    private record Registro(String tabla, int id) {}
    private final java.util.List<Registro> registros = new java.util.ArrayList<>();

    @AfterEach void limpiar() {
        SecurityContextHolder.clearContext();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            // Solo fixtures propios del PostgreSQL temporal, nunca tablas completas.
            if (casoCreado != null) casos.deleteById(casoCreado);
            em.flush();
            if (usuarioId != null) em.createQuery("delete from Auditoria a where a.usuario.id = :id")
                    .setParameter("id", usuarioId).executeUpdate();
            for (var registro : registros) em.createNativeQuery("delete from " + registro.tabla() + " where id = :id")
                    .setParameter("id", registro.id()).executeUpdate();
            if (usuarioId != null) usuarios.deleteById(usuarioId);
            em.flush();
            if (sucursalId != null) {
                em.createNativeQuery("delete from correlativos_sucursal where sucursal_id=:id").setParameter("id", sucursalId).executeUpdate();
                sucursales.deleteById(sucursalId);
            }
        });
    }

    private Sucursal autenticar() {
        return new TransactionTemplate(manager).execute(status -> {
            var sucursal = sucursales.saveAndFlush(new Sucursal(UUID.randomUUID().toString().substring(0, 8), "Transaccion"));
            var usuario = usuarios.saveAndFlush(new Usuario("Prueba", UUID.randomUUID() + "@example.test", "sin-login",
                    roles.findByNombre("Admin").orElseThrow(), sucursal));
            usuarioId = usuario.getId();
            sucursalId = sucursal.getId();
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    usuario.getId().toString(), null, List.of()));
            return sucursal;
        });
    }
    private int crear(String catalogo, String nombre) {
        int id = switch (catalogo) {
            case "juzgados" -> juzgados.crear(new com.ffdl.webjudicial.juzgados.dto.JuzgadoDto(null, nombre)).id();
            case "oficiales" -> oficiales.crear(new OficialDto(null, nombre)).id();
            case "tipos_juicio" -> juicios.crear(new TipoJuicioDto(null, nombre)).id();
            default -> garantias.crear(new TipoGarantiaDto(null, nombre)).id();
        };
        registros.add(new Registro(catalogo, id));
        return id;
    }
    private void editar(String catalogo, int id, String anterior, String nuevo) {
        String etiqueta = CatalogoCondicion.etiqueta(id, anterior);
        switch (catalogo) {
            case "juzgados" -> juzgados.actualizar(id, new com.ffdl.webjudicial.juzgados.dto.JuzgadoDto(null, nuevo), etiqueta);
            case "oficiales" -> oficiales.actualizar(id, new OficialDto(null, nuevo), etiqueta);
            case "tipos_juicio" -> juicios.actualizar(id, new TipoJuicioDto(null, nuevo), etiqueta);
            default -> garantias.actualizar(id, new TipoGarantiaDto(null, nuevo), etiqueta);
        }
    }
    private String nombre(String catalogo, int id) {
        return switch (catalogo) {
            case "juzgados" -> juzgados.obtener(id).nombre();
            case "oficiales" -> oficiales.obtener(id).nombre();
            case "tipos_juicio" -> juicios.obtener(id).nombre();
            default -> garantias.obtener(id).nombre();
        };
    }
    @ParameterizedTest
    @ValueSource(strings = {"oficiales", "tipos_juicio", "tipos_garantia", "juzgados"})
    void falloAuditoriaRevierteCreacionYEdicion(String catalogo) {
        autenticar();
        String original = "Original " + UUID.randomUUID();
        int id = crear(catalogo, original);
        long antes = eventos.count();
        String fallido = "Fallido " + UUID.randomUUID();
        AuditoriaService target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoria);
        doThrow(new IllegalStateException("Auditoria no disponible")).when(target).crear(any());
        assertThatThrownBy(() -> crear(catalogo, fallido)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> editar(catalogo, id, original, fallido)).isInstanceOf(IllegalStateException.class);
        assertThat(nombre(catalogo, id)).isEqualTo(original);
        assertThat(eventos.count()).isEqualTo(antes);
        var cantidad = new TransactionTemplate(manager).execute(status -> em.createNativeQuery(
                "select count(*) from " + catalogo + " where nombre = :nombre", Long.class)
                .setParameter("nombre", fallido).getSingleResult());
        assertThat(cantidad).isEqualTo(0L);
    }
    @ParameterizedTest
    @ValueSource(strings = {"oficiales", "tipos_juicio", "tipos_garantia", "juzgados"})
    void edicionConservaRelacionEIdentidadDelCaso(String catalogo) {
        var sucursal = autenticar();
        String original = "Original " + UUID.randomUUID();
        int id = crear(catalogo, original);
        var casoId = new TransactionTemplate(manager).execute(status -> {
            var caso = new Caso(sucursal, 1, LocalDate.now());
            switch (catalogo) {
                case "juzgados" -> caso.setJuzgadoCatalogo(em.getReference(com.ffdl.webjudicial.juzgados.entity.Juzgado.class, id));
                case "oficiales" -> caso.setOficial(em.getReference(com.ffdl.webjudicial.oficiales.entity.Oficial.class, id));
                case "tipos_juicio" -> caso.setTipoJuicio(em.getReference(com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio.class, id));
                default -> caso.setTipoGarantia(em.getReference(com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia.class, id));
            }
            return casos.saveAndFlush(caso).getId();
        });
        casoCreado = casoId;
        editar(catalogo, id, original, "Editado " + UUID.randomUUID());
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            var caso = casos.findById(casoId).orElseThrow();
            int relacionado = switch (catalogo) {
                case "juzgados" -> caso.getJuzgadoCatalogo().getId();
                case "oficiales" -> caso.getOficial().getId();
                case "tipos_juicio" -> caso.getTipoJuicio().getId();
                default -> caso.getTipoGarantia().getId();
            };
            assertThat(relacionado).isEqualTo(id);
            assertThat(caso.getCorrelativo()).isEqualTo(1);
            assertThat(caso.getSucursal().getId()).isEqualTo(sucursal.getId());
            assertThat(caso.getVersion()).isZero();
        });
    }
    @ParameterizedTest
    @ValueSource(strings = {"oficiales", "tipos_juicio", "tipos_garantia", "juzgados"})
    void dosEditoresConLaMismaRevisionNoSeSobrescriben(String catalogo) throws Exception {
        autenticar();
        var identidad = SecurityContextHolder.getContext().getAuthentication();
        String original = "Concurrente " + UUID.randomUUID();
        int id = crear(catalogo, original);
        var salida = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var resultados = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (String nombre : List.of("Primero ", "Segundo ")) {
                resultados.add(pool.submit(() -> {
                    SecurityContextHolder.getContext().setAuthentication(identidad);
                    try {
                        salida.await();
                        editar(catalogo, id, original, nombre + UUID.randomUUID());
                        return 200;
                    } catch (org.springframework.web.server.ResponseStatusException e) {
                        return e.getStatusCode().value();
                    } finally { SecurityContextHolder.clearContext(); }
                }));
            }
            salida.countDown();
            assertThat(List.of(resultados.get(0).get(15, java.util.concurrent.TimeUnit.SECONDS),
                    resultados.get(1).get(15, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 412);
        }
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc(catalogo, id)).hasSize(2);
    }

    @org.junit.jupiter.api.Test
    void falloDeAuditoriaRevierteConfiguracionYConsumoDeCorrelativo() {
        var sucursal = autenticar();
        correlativos.configurar(sucursal.getId(),new com.ffdl.webjudicial.correlativos.dto.CorrelativoDto(800L,351L));
        long antes = eventos.count();
        AuditoriaService target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoria);
        doThrow(new IllegalStateException("Auditoria no disponible")).when(target).crear(any());
        assertThatThrownBy(() -> correlativos.configurar(sucursal.getId(),
                new com.ffdl.webjudicial.correlativos.dto.CorrelativoDto(900L,800L))).isInstanceOf(IllegalStateException.class);
        assertThat(correlativos.obtener(sucursal.getId()).siguiente()).isEqualTo(800L);
        assertThatThrownBy(() -> casosService.crear(new com.ffdl.webjudicial.casos.dto.CasoDto(null,sucursal.getId(),null,
                null,null,null,LocalDate.now(),null,null,null,null,null,null,null,false,false,false,false,false,false,false,null,null)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(correlativos.obtener(sucursal.getId()).siguiente()).isEqualTo(800L);
        assertThat(eventos.count()).isEqualTo(antes);
    }

    private void eliminar(String catalogo, int id) {
        switch (catalogo) {
            case "oficiales" -> oficiales.eliminar(id);
            case "tipos_juicio" -> juicios.eliminar(id);
            case "juzgados" -> juzgados.eliminar(id);
            default -> garantias.eliminar(id);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"oficiales", "tipos_juicio", "tipos_garantia", "juzgados"})
    void falloAuditoriaRevierteEliminacion(String catalogo) {
        autenticar();
        String original = "Conservar " + UUID.randomUUID();
        int id = crear(catalogo, original);
        long antes = eventos.count();
        AuditoriaService target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(auditoria);
        doThrow(new IllegalStateException("Auditoria no disponible")).when(target).crear(any());
        assertThatThrownBy(() -> eliminar(catalogo, id)).isInstanceOf(IllegalStateException.class);
        assertThat(nombre(catalogo,id)).isEqualTo(original);
        assertThat(eventos.count()).isEqualTo(antes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"oficiales", "tipos_juicio", "tipos_garantia", "juzgados"})
    void referenciaImpideEliminarSinCascada(String catalogo) {
        edicionConservaRelacionEIdentidadDelCaso(catalogo);
        int id = registros.getFirst().id();
        long antes = eventos.count();
        assertThatThrownBy(() -> eliminar(catalogo,id))
                .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThat(casos.existsById(casoCreado)).isTrue();
        assertThat(eventos.count()).isEqualTo(antes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"exacto", "variante", "ambiguo", "renombrado"})
    void textoHistoricoConservaJuzgado(String variante) {
        var sucursal = autenticar();
        String original = "Juzgado histórico " + UUID.randomUUID();
        int id = crear("juzgados",original);
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            var caso = new Caso(sucursal,1,LocalDate.now());
            caso.setJuzgado(switch(variante) {
                case "variante" -> "  " + original.toUpperCase(java.util.Locale.ROOT) + "  ";
                case "ambiguo" -> "Jdo. de referencia pendiente";
                default -> original;
            });
            casoCreado = casos.saveAndFlush(caso).getId();
        });
        if (variante.equals("renombrado")) editar("juzgados",id,original,"Nuevo " + UUID.randomUUID());
        assertThatThrownBy(() -> eliminar("juzgados",id))
                .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThat(casos.existsById(casoCreado)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
            "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void matrizDeServiciosConIdentidadReal(String rol) {
        autenticar();
        for (String catalogo : List.of("oficiales", "tipos_juicio", "tipos_garantia", "juzgados")) {
            new TransactionTemplate(manager).executeWithoutResult(tx -> {
                var actor = usuarios.findById(usuarioId).orElseThrow();
                actor.setRol(roles.findByNombre("Admin").orElseThrow()); usuarios.saveAndFlush(actor);
            });
            String original = "Servicio " + UUID.randomUUID();
            int id = crear(catalogo, original);
            new TransactionTemplate(manager).executeWithoutResult(tx -> {
                var actor = usuarios.findById(usuarioId).orElseThrow();
                actor.setRol(roles.findByNombre(rol).orElseThrow()); usuarios.saveAndFlush(actor);
            });
            if (List.of("Admin", "Asistente", "Asesor legal").contains(rol))
                editar(catalogo,id,original,"Editado " + UUID.randomUUID());
            else assertThatThrownBy(() -> editar(catalogo,id,original,"Sin permiso"))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            if (rol.equals("Admin")) eliminar(catalogo,id);
            else assertThatThrownBy(() -> eliminar(catalogo,id))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"oficiales", "tipos_juicio", "tipos_garantia", "juzgados"})
    void asociacionConcurrenteImpideBorrado(String catalogo) throws Exception {
        var sucursal = autenticar();
        int id = crear(catalogo,"Concurrente " + UUID.randomUUID());
        var identidad = SecurityContextHolder.getContext().getAuthentication();
        var insertado = new java.util.concurrent.CountDownLatch(1);
        var liberar = new java.util.concurrent.CountDownLatch(1);
        var borrando = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var escritor = pool.submit(() -> new TransactionTemplate(manager).execute(tx -> {
                var caso = new Caso(sucursal,1,LocalDate.now());
                switch(catalogo) {
                    case "oficiales" -> caso.setOficial(em.getReference(com.ffdl.webjudicial.oficiales.entity.Oficial.class,id));
                    case "tipos_juicio" -> caso.setTipoJuicio(em.getReference(com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio.class,id));
                    case "tipos_garantia" -> caso.setTipoGarantia(em.getReference(com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia.class,id));
                    default -> caso.setJuzgado("Texto histórico concurrente");
                }
                casoCreado = casos.saveAndFlush(caso).getId();
                insertado.countDown();
                try { if (!liberar.await(10,java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("Escritor no liberado"); }
                catch (InterruptedException e) { throw new RuntimeException(e); }
                return casoCreado;
            }));
            assertThat(insertado.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var eliminador = pool.submit(() -> {
                SecurityContextHolder.getContext().setAuthentication(identidad);
                try { borrando.countDown(); eliminar(catalogo,id); return false; }
                catch (org.springframework.dao.DataIntegrityViolationException e) { return true; }
                catch (org.springframework.web.server.ResponseStatusException e) { return e.getStatusCode().value()==409; }
                finally { SecurityContextHolder.clearContext(); }
            });
            assertThat(borrando.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            liberar.countDown();
            escritor.get(15,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(eliminador.get(15,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(casos.existsById(casoCreado)).isTrue();
            assertThat(nombre(catalogo,id)).startsWith("Concurrente ");
        } finally { liberar.countDown(); }
    }

}
