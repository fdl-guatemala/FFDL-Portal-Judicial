package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import java.util.List;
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

/** Beans reales, incluso dentro de una transaccion ya abierta; PostgreSQL aislado. */
@SpringBootTest
@Transactional
class CatalogosAutorizacionTests {
    @Autowired com.ffdl.webjudicial.usuarios.repository.UsuarioRepository usuarios;
    @Autowired com.ffdl.webjudicial.roles.repository.RolRepository rolesRepository;
    @Autowired com.ffdl.webjudicial.sucursales.repository.SucursalRepository sucursalesRepository;
    @Autowired com.ffdl.webjudicial.usuarios.service.UsuarioService administracion;
    @Autowired com.ffdl.webjudicial.roles.service.RolService roles;
    @Autowired com.ffdl.webjudicial.sucursales.service.SucursalService sucursales;
    @Autowired com.ffdl.webjudicial.estados.service.EstadoService estados;
    @Autowired com.ffdl.webjudicial.oficiales.service.OficialService oficiales;
    @Autowired com.ffdl.webjudicial.tiposjuicio.service.TipoJuicioService tiposjuicio;
    @Autowired com.ffdl.webjudicial.tiposgarantia.service.TipoGarantiaService tiposgarantia;

    @AfterEach void limpiar() { SecurityContextHolder.clearContext(); }

    private void autenticar(String rol, boolean preview) {
        var original = preview ? "Admin" : rol;
        var sucursal = sucursalesRepository.saveAndFlush(new com.ffdl.webjudicial.sucursales.entity.Sucursal(
                UUID.randomUUID().toString().substring(0, 8), "Sucursal de prueba"));
        var usuario = usuarios.saveAndFlush(new Usuario("Autorizacion",
                UUID.randomUUID() + "@example.test", "sin-login",
                rolesRepository.findByNombre(original).orElseThrow(), sucursal));
        // Una autoridad Admin antigua no debe ampliar permisos.
        var auth = UsernamePasswordAuthenticationToken.authenticated(usuario.getId().toString(), null,
                List.of(new SimpleGrantedAuthority("ROLE_Admin")));
        if (preview) auth.setDetails(new VistaPreviaDto(true, true,
                rolesRepository.findByNombre(rol).orElseThrow().getId(), rol,
                List.of("Asistente", "Asesor legal", "Gerente de sucursal").contains(rol) ? sucursal.getId() : null, "test"));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void exigirDenegacion() {
        assertThatThrownBy(() -> roles.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> roles.actualizar(0, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> roles.eliminar(0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> sucursales.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> sucursales.actualizar(0, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> sucursales.eliminar(0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> estados.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> estados.actualizar(0, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> estados.eliminar(0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> oficiales.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> oficiales.actualizar(0, null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> oficiales.eliminar(0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tiposjuicio.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tiposjuicio.actualizar(0, null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tiposjuicio.eliminar(0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tiposgarantia.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tiposgarantia.actualizar(0, null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tiposgarantia.eliminar(0)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.crear(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.actualizar(0, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> administracion.eliminar(0, 0L)).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void rolesSoloLecturaNoEscribenCatalogosYUsuariosDesdeServicios(String rol) {
        autenticar(rol, false);
        exigirDenegacion();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Asistente", "Asesor legal"})
    void editoresCreanCatalogosPeroNoAdministranCatalogos(String rol) {
        autenticar(rol, false);
        String nombre = "Catalogo " + UUID.randomUUID().toString().substring(0, 8);
        assertThat(oficiales.crear(new com.ffdl.webjudicial.oficiales.dto.OficialDto(null, nombre)).nombre())
                .isEqualTo(nombre);
        assertThat(tiposjuicio.crear(new com.ffdl.webjudicial.tiposjuicio.dto.TipoJuicioDto(null, nombre)).nombre())
                .isEqualTo(nombre);
        assertThat(tiposgarantia.crear(new com.ffdl.webjudicial.tiposgarantia.dto.TipoGarantiaDto(null, nombre)).nombre())
                .isEqualTo(nombre);
        var creado = oficiales.crear(new com.ffdl.webjudicial.oficiales.dto.OficialDto(null, nombre + " otro"));
        assertThat(oficiales.actualizar(creado.id(), new com.ffdl.webjudicial.oficiales.dto.OficialDto(null, nombre + " editado"),
                com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(creado.id(), creado.nombre())).nombre()).isEqualTo(nombre + " editado");
        assertThatThrownBy(() -> oficiales.eliminar(0)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void anonimoNoEscribeDesdeServicios() { exigirDenegacion(); }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Jefe de operaciones", "Gerencia general", "Auditoria"})
    void vistaPreviaNuncaEscribeInclusoConTransaccionExistente(String rol) {
        autenticar(rol, true);
        exigirDenegacion();
    }

    @Test void adminConservaEscrituraDeTodosLosCatalogos() {
        autenticar("Admin", false);
        String nombre = "Test " + UUID.randomUUID().toString().substring(0, 8);
        var rolesDto = roles.crear(new com.ffdl.webjudicial.roles.dto.RolDto(null, nombre));
        roles.actualizar(rolesDto.id(), new com.ffdl.webjudicial.roles.dto.RolDto(rolesDto.id(), nombre + " editado"));
        assertThat(roles.obtener(rolesDto.id()).nombre()).isEqualTo(nombre + " editado");
        roles.eliminar(rolesDto.id());
        var sucursalesDto = sucursales.crear(new com.ffdl.webjudicial.sucursales.dto.SucursalDto(null, nombre.substring(5), nombre));
        sucursales.actualizar(sucursalesDto.id(), new com.ffdl.webjudicial.sucursales.dto.SucursalDto(sucursalesDto.id(), nombre.substring(5), nombre + " editado"));
        assertThat(sucursales.obtener(sucursalesDto.id()).nombre()).isEqualTo(nombre + " editado");
        sucursales.eliminar(sucursalesDto.id());
        assertThatThrownBy(() -> estados.crear(new com.ffdl.webjudicial.estados.dto.EstadoDto(null,nombre,false))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> estados.actualizar(1,new com.ffdl.webjudicial.estados.dto.EstadoDto(1,nombre,true))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> estados.eliminar(1)).isInstanceOf(AccessDeniedException.class);
        var oficialesDto = oficiales.crear(new com.ffdl.webjudicial.oficiales.dto.OficialDto(null, nombre));
        oficiales.actualizar(oficialesDto.id(), new com.ffdl.webjudicial.oficiales.dto.OficialDto(oficialesDto.id(), nombre + " editado"), com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(oficialesDto.id(), oficialesDto.nombre()));
        assertThat(oficiales.obtener(oficialesDto.id()).nombre()).isEqualTo(nombre + " editado");
        oficiales.eliminar(oficialesDto.id());
        var tiposjuicioDto = tiposjuicio.crear(new com.ffdl.webjudicial.tiposjuicio.dto.TipoJuicioDto(null, nombre));
        tiposjuicio.actualizar(tiposjuicioDto.id(), new com.ffdl.webjudicial.tiposjuicio.dto.TipoJuicioDto(tiposjuicioDto.id(), nombre + " editado"), com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(tiposjuicioDto.id(), tiposjuicioDto.nombre()));
        assertThat(tiposjuicio.obtener(tiposjuicioDto.id()).nombre()).isEqualTo(nombre + " editado");
        tiposjuicio.eliminar(tiposjuicioDto.id());
        var tiposgarantiaDto = tiposgarantia.crear(new com.ffdl.webjudicial.tiposgarantia.dto.TipoGarantiaDto(null, nombre));
        tiposgarantia.actualizar(tiposgarantiaDto.id(), new com.ffdl.webjudicial.tiposgarantia.dto.TipoGarantiaDto(tiposgarantiaDto.id(), nombre + " editado"), com.ffdl.webjudicial.catalogos.CatalogoCondicion.etiqueta(tiposgarantiaDto.id(), tiposgarantiaDto.nombre()));
        assertThat(tiposgarantia.obtener(tiposgarantiaDto.id()).nombre()).isEqualTo(nombre + " editado");
        tiposgarantia.eliminar(tiposgarantiaDto.id());
    }
}
