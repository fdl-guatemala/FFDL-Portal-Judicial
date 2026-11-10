package com.ffdl.webjudicial.usuarios.service;

import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.auth.service.Contrasenas;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.casos.service.Versiones;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Objects;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class UsuarioService {
    private final UsuarioRepository repository;
    private final RolRepository rolRepository;
    private final SucursalRepository sucursalRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;
    private final com.ffdl.webjudicial.auth.service.SesionService sesiones;

    public UsuarioService(UsuarioRepository repository, RolRepository rolRepository,
                          SucursalRepository sucursalRepository, PasswordEncoder passwordEncoder, AccesoExpedientes acceso,
                          AuditoriaService auditoria, com.ffdl.webjudicial.auth.service.SesionService sesiones) {
        this.repository = repository;
        this.rolRepository = rolRepository;
        this.sucursalRepository = sucursalRepository;
        this.passwordEncoder = passwordEncoder;
        this.acceso = acceso;
        this.auditoria = auditoria;
        this.sesiones = sesiones;
    }

    public List<UsuarioDto> listar() {
        acceso.administracion();
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public UsuarioDto obtener(Integer id) {
        acceso.administracion();
        return toDto(buscar(id));
    }

    @Transactional
    public UsuarioDto crear(UsuarioDto dto) {
        bloquearAdministracion();
        var alcance = acceso.administracion();
        validarCorreo(dto.correo(), null);
        Contrasenas.validar(dto.contrasena());
        Usuario usuario = new Usuario(dto.nombre(), dto.correo(), passwordEncoder.encode(dto.contrasena()),
                buscarRol(dto.rolId()), buscarSucursal(dto.sucursalId()));
        usuario.setActivo(dto.activo() == null || dto.activo());
        repository.save(usuario);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "usuarios", usuario.getId(), null, valores(usuario), null));
        return toDto(usuario);
    }

    @Transactional
    public UsuarioDto actualizar(Integer id, UsuarioDto dto) {
        bloquearAdministracion();
        sesiones.coordinar(id);
        var alcance = acceso.administracion();
        Usuario usuario = buscarBloqueado(id);
        Versiones.exigir(dto.version(), usuario.getVersion());
        validarCorreo(dto.correo(), id);
        if (dto.contrasena() != null && !dto.contrasena().isBlank()) {
            Contrasenas.validar(dto.contrasena());
        }
        var rol = buscarRol(dto.rolId());
        var sucursal = buscarSucursal(dto.sucursalId());
        validarAdminActivo(usuario, rol, dto.activo() == null ? usuario.isActivo() : dto.activo());
        var anterior = valores(usuario);
        var nuevo = valores(dto.nombre(), dto.correo(), rol.getId(), sucursal == null ? null : sucursal.getId(),
                dto.activo() == null ? usuario.isActivo() : dto.activo());
        boolean cambiaCredencial = dto.contrasena() != null && !dto.contrasena().isBlank()
                && !passwordEncoder.matches(dto.contrasena(), usuario.getContrasenaHash());
        String hashNuevo = cambiaCredencial ? passwordEncoder.encode(dto.contrasena()) : usuario.getContrasenaHash();
        boolean cambiaSeguridad = cambiaCredencial || !Objects.equals(usuario.getCorreo(), dto.correo())
                || !Objects.equals(usuario.getRol().getId(), rol.getId())
                || !Objects.equals(usuario.getSucursal() == null ? null : usuario.getSucursal().getId(), sucursal == null ? null : sucursal.getId())
                || (dto.activo() != null && dto.activo() != usuario.isActivo());
        if (cambiaCredencial) nuevo.put("credencialActualizada", true);
        // Auditar antes de desactivar/cambiar el rol del propio actor; todo comparte transaccion.
        if (!anterior.equals(nuevo)) {
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "MODIFICAR", "usuarios", id, anterior, nuevo, null));
        }
        usuario.setNombre(dto.nombre());
        usuario.setCorreo(dto.correo());
        usuario.setContrasenaHash(hashNuevo);
        usuario.setRol(rol);
        usuario.setSucursal(sucursal);
        if (dto.activo() != null) usuario.setActivo(dto.activo());
        repository.saveAndFlush(usuario);
        if (cambiaSeguridad) sesiones.revocarUsuario(id, "CAMBIO_SEGURIDAD");
        return toDto(usuario);
    }

    @Transactional
    public void eliminar(Integer id, Long version) {
        bloquearAdministracion();
        sesiones.coordinar(id);
        var alcance = acceso.administracion();
        if (Objects.equals(alcance.usuarioId(), id)) throw AccesoExpedientes.denegado();
        Usuario usuario = buscarBloqueado(id);
        Versiones.exigir(version, usuario.getVersion());
        validarAdminActivo(usuario, usuario.getRol(), false);
        var anterior = valores(usuario);
        repository.delete(usuario);
        try {
            repository.flush();
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El usuario tiene referencias que impiden eliminarlo");
        }
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ELIMINAR", "usuarios", id, anterior, null, null));
        sesiones.revocarUsuario(id, "ELIMINACION");
    }

    private void bloquearAdministracion() {
        acceso.escrituraAdministrativa();
        // Siempre antes de leer actor/destino: evita autorizar con estado anterior a la espera.
        // El bloqueo se libera con el commit/rollback, incluida la auditoria.
        rolRepository.bloquearAdmin().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Rol Admin no disponible"));
    }

    private void validarAdminActivo(Usuario usuario, Rol nuevoRol, boolean activo) {
        if (usuario.isActivo() && "Admin".equals(usuario.getRol().getNombre())
                && (!activo || !"Admin".equals(nuevoRol.getNombre()))
                && repository.countByRolNombreAndActivoTrue("Admin") <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Debe permanecer al menos un administrador activo");
        }
    }

    private Map<String, Object> valores(Usuario u) {
        return valores(u.getNombre(), u.getCorreo(), u.getRol().getId(),
                u.getSucursal() == null ? null : u.getSucursal().getId(), u.isActivo());
    }

    private Map<String, Object> valores(String nombre, String correo, Integer rol, Integer sucursal, boolean activo) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("nombre", nombre);
        v.put("correo", correo);
        v.put("rolId", rol);
        v.put("sucursalId", sucursal);
        v.put("activo", activo);
        return v;
    }

    private Usuario buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    private Usuario buscarBloqueado(Integer id) {
        return repository.bloquearPorId(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    private Rol buscarRol(Integer id) {
        return rolRepository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Rol no encontrado"));
    }

    private Sucursal buscarSucursal(Integer id) {
        if (id == null) return null;
        return sucursalRepository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal no encontrada"));
    }

    private void validarCorreo(String correo, Integer id) {
        boolean existe = id == null ? repository.existsByCorreo(correo) : repository.existsByCorreoAndIdNot(correo, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un usuario con ese correo");
    }

    private UsuarioDto toDto(Usuario usuario) {
        return new UsuarioDto(usuario.getId(), usuario.getNombre(), usuario.getCorreo(),
                null, usuario.getRol().getId(),
                usuario.getSucursal() == null ? null : usuario.getSucursal().getId(),
                usuario.isActivo(), usuario.getCreadoEn(), usuario.getVersion());
    }
}
