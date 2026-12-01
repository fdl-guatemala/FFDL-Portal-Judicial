package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.entity.Auditoria;
import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.usuarios.service.UsuarioService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

/** Llamadas directas a beans reales; PostgreSQL aislado por el inicializador de pruebas. */
@SpringBootTest
@Transactional
class ProteccionServiciosTests {
    @Autowired AuditoriaService auditoria;
    @Autowired AuditoriaRepository eventos;
    @Autowired UsuarioService administracion;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired CasoRepository casos;
    @Autowired com.ffdl.webjudicial.demandados.service.DemandadoService demandados;
    @Autowired com.ffdl.webjudicial.demandados.repository.DemandadoRepository personas;
    @Autowired com.ffdl.webjudicial.grupos.service.GrupoService grupos;
    @Autowired com.ffdl.webjudicial.documentos.service.DocumentoService documentos;
    private Sucursal sucursal;
    private Usuario admin;
    private Usuario otro;
    private Caso caso;
    private Auditoria evento;

    @BeforeEach
    void preparar() {
        SecurityContextHolder.clearContext();
        sucursal = sucursales.save(new Sucursal(UUID.randomUUID().toString().substring(0, 8), "Pruebas"));
        admin = usuario("Admin");
        otro = usuario("Asistente");
        caso = casos.save(new Caso(sucursal, 1, LocalDate.of(2026, 1, 1)));
        caso.setDemandaPresentada(false);
        evento = new Auditoria(admin, "CREAR", "casos", caso.getId());
        evento.setValorNuevo(Map.of("correlativo", 1));
        eventos.saveAndFlush(evento);
    }

    @AfterEach
    void limpiarContexto() { SecurityContextHolder.clearContext(); }

    private Usuario usuario(String rol) {
        Rol entidad = roles.findByNombre(rol).orElseGet(() -> roles.save(new Rol(rol)));
        return usuarios.save(new Usuario("Pruebas", UUID.randomUUID() + "@example.test", "sin-login", entidad, sucursal));
    }

    private void autenticar(Usuario actor) {
        // Incluso con una autoridad Admin obsoleta, manda el rol actual persistido.
        var contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor.getId().toString(), null,
                List.of(new SimpleGrantedAuthority("ROLE_Admin"))));
        SecurityContextHolder.setContext(contexto);
    }

    private void autenticarRol(String rol) {
        if (!rol.equals("Sin autenticar")) autenticar(rol.equals("Admin") ? admin : usuario(rol));
    }

    private AuditoriaDto datosEvento(Integer actorId) {
        return new AuditoriaDto(null, actorId, "MODIFICAR", "casos", caso.getId(),
                Map.of("correlativo", 1), Map.of("correlativo", 2), null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones",
            "Gerencia general", "Auditoria", "Sin autenticar"})
    void nadieModificaNiEliminaEventosDesdeServicios(String rol) {
        autenticarRol(rol);
        long cantidad = eventos.count();
        var fecha = evento.getFecha();
        assertThatThrownBy(() -> auditoria.actualizar(evento.getId(), datosEvento(otro.getId())))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> auditoria.eliminar(evento.getId())).isInstanceOf(AccessDeniedException.class);
        var conservado = eventos.findById(evento.getId()).orElseThrow();
        assertThat(eventos.count()).isEqualTo(cantidad);
        assertThat(conservado.getUsuario().getId()).isEqualTo(admin.getId());
        assertThat(conservado.getAccion()).isEqualTo("CREAR");
        assertThat(conservado.getValorAnterior()).isNull();
        assertThat(conservado.getValorNuevo()).containsExactlyEntriesOf(Map.of("correlativo", 1));
        assertThat(conservado.getFecha()).isEqualTo(fecha);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones",
            "Gerencia general", "Auditoria", "Sin autenticar"})
    void soloAdminLeeAuditoriaDesdeServicio(String rol) {
        autenticarRol(rol);
        if (rol.equals("Admin")) {
            assertThat(auditoria.obtener(evento.getId()).id()).isEqualTo(evento.getId());
            assertThat(auditoria.listar("casos", caso.getId())).singleElement()
                    .satisfies(e -> assertThat(e.id()).isEqualTo(evento.getId()));
        } else {
            assertThatThrownBy(() -> auditoria.obtener(evento.getId())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> auditoria.listar(null, null)).isInstanceOf(AccessDeniedException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal"})
    void editorRegistraEventoPropioPeroNoSuplantaActor(String rol) {
        Usuario actor = rol.equals("Admin") ? admin : usuario(rol);
        autenticar(actor);
        var creado = auditoria.crear(datosEvento(actor.getId()));
        assertThat(creado.usuarioId()).isEqualTo(actor.getId());
        assertThat(creado.fecha()).isNotNull();
        long cantidad = eventos.count();
        assertThatThrownBy(() -> auditoria.crear(datosEvento(otro.getId()))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> auditoria.crear(datosEvento(null))).isInstanceOf(AccessDeniedException.class);
        assertThat(eventos.count()).isEqualTo(cantidad);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria", "Sin autenticar"})
    void lectoresYAnonimosNoCreanEventosInternos(String rol) {
        autenticarRol(rol);
        long cantidad = eventos.count();
        assertThatThrownBy(() -> auditoria.crear(datosEvento(admin.getId()))).isInstanceOf(AccessDeniedException.class);
        assertThat(eventos.count()).isEqualTo(cantidad);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones",
            "Gerencia general", "Auditoria", "Sin autenticar"})
    void operacionesDeUsuariosExigenAdminTambienEnServicio(String rol) {
        autenticarRol(rol);
        assertThatThrownBy(() -> administracion.listar()).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.obtener(otro.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.actualizar(otro.getId(), null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.eliminar(otro.getId(), 0L)).isInstanceOf(AccessDeniedException.class);
        assertThat(usuarios.existsById(otro.getId())).isTrue();
    }

    @Test
    void adminConservaCrudDeUsuariosDesdeServicio() {
        autenticar(admin);
        String correo = UUID.randomUUID() + "@example.test";
        var dto = new UsuarioDto(null, "Nuevo", correo, "Solo-pruebas-123!", otro.getRol().getId(), sucursal.getId(), true, null, 0L);
        var creado = administracion.crear(dto);
        assertThat(administracion.obtener(creado.id()).correo()).isEqualTo(correo);
        assertThat(administracion.listar()).anySatisfy(u -> assertThat(u.id()).isEqualTo(creado.id()));
        var editado = administracion.actualizar(creado.id(), new UsuarioDto(null, "Editado", correo,
                "Solo-pruebas-123!", otro.getRol().getId(), sucursal.getId(), false, null, 0L));
        assertThat(editado.activo()).isFalse();
        administracion.eliminar(creado.id(), editado.version());
        usuarios.flush();
        assertThat(usuarios.existsById(creado.id())).isFalse();
    }

    @Test
    void autoeliminacionNoBorraUsuarioNiGeneraEvento() {
        autenticar(admin);
        long cantidad = eventos.count();
        assertThatThrownBy(() -> administracion.eliminar(admin.getId(), 0L)).isInstanceOf(AccessDeniedException.class);
        assertThat(usuarios.existsById(admin.getId())).isTrue();
        assertThat(eventos.count()).isEqualTo(cantidad);
    }

    @Test
    void usuariosAuditanCambiosEfectivosSinCredenciales() {
        autenticar(admin);
        String correo = UUID.randomUUID() + "@example.test";
        var entrada = new UsuarioDto(null, "Nuevo", correo, "Solo-pruebas-123!", otro.getRol().getId(), sucursal.getId(), true, null, 0L);
        var nuevo = administracion.crear(entrada);
        administracion.actualizar(nuevo.id(), entrada);
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("usuarios", nuevo.id())).hasSize(1);
        var editado = new UsuarioDto(null, "Editado", "e" + correo, "Otra-clave-segura-123!", admin.getRol().getId(), null, false, null, administracion.obtener(nuevo.id()).version());
        administracion.actualizar(nuevo.id(), editado);
        var registros = eventos.findByTablaAndRegistroIdOrderByFechaDesc("usuarios", nuevo.id());
        assertThat(registros).hasSize(2);
        var cambio = registros.stream().filter(e -> e.getAccion().equals("MODIFICAR")).findFirst().orElseThrow();
        assertThat(cambio.getValorAnterior()).containsEntry("nombre", "Nuevo").containsEntry("activo", true);
        assertThat(cambio.getValorNuevo()).containsEntry("nombre", "Editado").containsEntry("correo", "e" + correo)
                .containsEntry("rolId", admin.getRol().getId()).containsEntry("sucursalId", null).containsEntry("activo", false)
                .containsEntry("credencialActualizada", true);
        administracion.actualizar(nuevo.id(), new UsuarioDto(null, "Editado", "e" + correo, "Otra-clave-segura-123!",
                admin.getRol().getId(), null, true, null, administracion.obtener(nuevo.id()).version()));
        administracion.eliminar(nuevo.id(), administracion.obtener(nuevo.id()).version());
        registros = eventos.findByTablaAndRegistroIdOrderByFechaDesc("usuarios", nuevo.id());
        assertThat(registros).hasSize(4).allSatisfy(e -> {
            assertThat(e.getUsuario().getId()).isEqualTo(admin.getId());
            assertThat(e.getFecha()).isNotNull();
            for (var valores : new Map[]{e.getValorAnterior(), e.getValorNuevo()}) {
                if (valores != null) {
                    assertThat(valores.keySet()).isSubsetOf("nombre", "correo", "rolId", "sucursalId", "activo", "credencialActualizada");
                    assertThat(valores.values()).doesNotContain("Solo-pruebas-123!", "Otra-clave-segura-123!");
                }
            }
        });
        assertThat(registros.stream().filter(e -> e.getAccion().equals("ELIMINAR")).findFirst().orElseThrow().getValorNuevo()).isNull();
        assertThat(usuarios.existsById(nuevo.id())).isFalse();
    }

    @Test
    void desactivacionPropiaSeAuditaCuandoPermaneceOtroAdminActivo() {
        usuario("Admin");
        autenticar(admin);
        administracion.actualizar(admin.getId(), new UsuarioDto(null, admin.getNombre(), admin.getCorreo(), "Solo-pruebas-123!",
                admin.getRol().getId(), sucursal.getId(), false, null, 0L));
        assertThat(admin.isActivo()).isFalse();
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("usuarios", admin.getId())).singleElement()
                .satisfies(e -> {
                    assertThat(e.getUsuario().getId()).isEqualTo(admin.getId());
                    assertThat(e.getValorNuevo()).containsEntry("activo", false);
                });
    }

    private com.ffdl.webjudicial.demandados.dto.DemandadoDto datosPersona(int expediente, String nombre, String capital, Long version) {
        return new com.ffdl.webjudicial.demandados.dto.DemandadoDto(null, expediente, nombre, new java.math.BigDecimal("500"),
                new java.math.BigDecimal(capital), null, null, null, null, null, null, "LEGACY", "REF", version);
    }

    @Test
    void demandadosAuditanFinanzasProcedenciaYReasignacionSinDuplicar() {
        autenticar(admin);
        var creado = demandados.crear(datosPersona(caso.getId(), "Original", "10.05", null));
        var inicial = eventos.findByTablaAndRegistroIdOrderByFechaDesc("demandados", creado.id());
        assertThat(inicial).singleElement().satisfies(e -> {
            assertThat(e.getValorAnterior()).isNull();
            assertThat(e.getValorNuevo().get("saldoSistema").toString()).isEqualTo("10.05");
        });
        var sinCambios = demandados.actualizar(creado.id(), datosPersona(caso.getId(), "Original", "10.050", creado.version()));
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("demandados", creado.id())).hasSize(1);
        var editado = demandados.actualizar(creado.id(), datosPersona(caso.getId(), "Editado", "20", sinCambios.version()));
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("demandados", creado.id())).hasSize(2);
        var destino = casos.save(new Caso(sucursal, 2, LocalDate.of(2026, 1, 1)));
        destino.setDemandaPresentada(false);
        var entrada = datosPersona(destino.getId(), "Reasignado", "30", editado.version());
        demandados.actualizar(creado.id(), new com.ffdl.webjudicial.demandados.dto.DemandadoDto(null, entrada.casoId(), entrada.nombre(),
                entrada.montoDemanda(), entrada.capital(), null, null, null, null, null, null, "MANUAL", "OTRA", entrada.version()));
        var registros = eventos.findByTablaAndRegistroIdOrderByFechaDesc("demandados", creado.id());
        assertThat(registros).hasSize(3);
        var cambio = registros.stream().filter(e -> e.getAccion().equals("CAMBIO_CASO")).findFirst().orElseThrow();
        assertThat(cambio.getValorAnterior()).containsEntry("nombre", "Editado").containsEntry("casoId", caso.getId());
        assertThat(cambio.getValorNuevo()).containsEntry("nombre", "Reasignado").containsEntry("casoId", destino.getId())
                .containsEntry("origenDatos", "MANUAL").containsEntry("referenciaOrigen", "REF");
        assertThat(new java.math.BigDecimal(cambio.getValorNuevo().get("capital").toString())).isEqualByComparingTo("30");
        assertThat(registros).allSatisfy(e -> assertThat(e.getUsuario().getId()).isEqualTo(admin.getId()));
    }

    @Test
    void edicionHistoricaNoRecalculaDerivadosAlAuditar() {
        autenticar(admin);
        var historico = new com.ffdl.webjudicial.demandados.entity.Demandado(caso.getId(), "Historico");
        historico.setCapital(new java.math.BigDecimal("100"));
        historico.setSaldoSistema(new java.math.BigDecimal("777"));
        historico.setCostasProcesales(new java.math.BigDecimal("33"));
        historico.setMontoDemanda(new java.math.BigDecimal("500"));
        historico.setOrigenDatos("LEGACY"); historico.setReferenciaOrigen("REF");
        personas.saveAndFlush(historico);
        demandados.actualizar(historico.getId(), datosPersona(caso.getId(), "Nombre corregido", "100", historico.getVersion()));
        assertThat(historico.getSaldoSistema()).isEqualByComparingTo("777");
        assertThat(historico.getCostasProcesales()).isEqualByComparingTo("33");
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("demandados", historico.getId())).singleElement()
                .satisfies(e -> assertThat(e.getValorAnterior().get("saldoSistema")).isEqualTo(e.getValorNuevo().get("saldoSistema")));
    }

    @Test
    void gruposAuditanCreacionYEdicionEfectivaConNombreNulo() {
        autenticar(admin);
        var grupo = grupos.crear(new com.ffdl.webjudicial.grupos.dto.GrupoDto(null, "G" + UUID.randomUUID().toString().substring(0, 20), null, null));
        var igual = grupos.actualizar(grupo.id(), new com.ffdl.webjudicial.grupos.dto.GrupoDto(null, grupo.codigo(), null, grupo.version()));
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("grupos", grupo.id())).hasSize(1);
        grupos.actualizar(grupo.id(), new com.ffdl.webjudicial.grupos.dto.GrupoDto(null, grupo.codigo() + "X", "Nuevo", igual.version()));
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("grupos", grupo.id())).hasSize(2)
                .allSatisfy(e -> assertThat(e.getUsuario().getId()).isEqualTo(admin.getId()));
    }

    @Test
    void documentosAuditanMetadatosYRelacionesConAutorOriginal() {
        autenticar(otro);
        var doc = documentos.crear(com.ffdl.webjudicial.support.DocumentoFixtures.pdf("Doc.pdf"),
                caso.getId(), null, com.ffdl.webjudicial.support.DocumentoFixtures.CATEGORIA_OTRO);
        documentos.actualizar(doc.id(), new com.ffdl.webjudicial.documentos.dto.DocumentoActualizacionDto(
                doc.casoId(), null, doc.nombre(), doc.categoriaId(), doc.version()));
        assertThat(eventos.findByTablaAndRegistroIdOrderByFechaDesc("documentos", doc.id())).hasSize(1);
        autenticar(admin);
        var destino = casos.save(new Caso(sucursal, 2, LocalDate.of(2026, 1, 1)));
        destino.setDemandaPresentada(false);
        var editado = documentos.actualizar(doc.id(), new com.ffdl.webjudicial.documentos.dto.DocumentoActualizacionDto(
                destino.getId(), null, "Editado", doc.categoriaId(), doc.version()));
        assertThat(editado.ruta()).isEqualTo(doc.ruta());
        assertThat(editado.subidoEn()).isEqualTo(doc.subidoEn());
        var registros = eventos.findByTablaAndRegistroIdOrderByFechaDesc("documentos", doc.id());
        assertThat(registros).hasSize(2);
        var cambio = registros.stream().filter(e -> e.getAccion().equals("MODIFICAR")).findFirst().orElseThrow();
        assertThat(cambio.getUsuario().getId()).isEqualTo(admin.getId());
        assertThat(cambio.getValorAnterior()).containsEntry("casoId", caso.getId());
        assertThat(cambio.getValorNuevo()).containsEntry("casoId", destino.getId()).containsEntry("subidoPor", otro.getId());
        for (String campo : List.of("ruta", "tipo", "tamanoBytes")) {
            assertThat(cambio.getValorNuevo()).containsEntry(campo, cambio.getValorAnterior().get(campo));
        }
    }

    @Test
    void cambiarRolRevocaAccesoAdministrativoConElMismoContexto() {
        autenticar(admin);
        assertThat(administracion.obtener(otro.getId()).id()).isEqualTo(otro.getId());
        admin.setRol(otro.getRol());
        usuarios.saveAndFlush(admin);
        assertThatThrownBy(() -> administracion.listar()).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> auditoria.listar(null, null)).isInstanceOf(AccessDeniedException.class);
    }
}
