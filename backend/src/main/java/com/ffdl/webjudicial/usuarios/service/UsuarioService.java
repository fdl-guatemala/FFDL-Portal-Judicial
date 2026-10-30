package com.ffdl.webjudicial.usuarios.service;

import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.auth.service.Contrasenas;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.dto.UsuarioDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.util.List;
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

    public UsuarioService(UsuarioRepository repository, RolRepository rolRepository,
                          SucursalRepository sucursalRepository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.rolRepository = rolRepository;
        this.sucursalRepository = sucursalRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public List<UsuarioDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public UsuarioDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public UsuarioDto crear(UsuarioDto dto) {
        validarCorreo(dto.correo(), null);
        Contrasenas.validar(dto.contrasena());
        Usuario usuario = new Usuario(dto.nombre(), dto.correo(), passwordEncoder.encode(dto.contrasena()),
                buscarRol(dto.rolId()), buscarSucursal(dto.sucursalId()));
        usuario.setActivo(dto.activo() == null || dto.activo());
        return toDto(repository.save(usuario));
    }

    @Transactional
    public UsuarioDto actualizar(Integer id, UsuarioDto dto) {
        Usuario usuario = buscar(id);
        validarCorreo(dto.correo(), id);
        usuario.setNombre(dto.nombre());
        usuario.setCorreo(dto.correo());
        Contrasenas.validar(dto.contrasena());
        usuario.setContrasenaHash(passwordEncoder.encode(dto.contrasena()));
        usuario.setRol(buscarRol(dto.rolId()));
        usuario.setSucursal(buscarSucursal(dto.sucursalId()));
        if (dto.activo() != null) usuario.setActivo(dto.activo());
        return toDto(repository.save(usuario));
    }

    @Transactional
    public void eliminar(Integer id) { repository.delete(buscar(id)); }

    private Usuario buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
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
                usuario.isActivo(), usuario.getCreadoEn());
    }
}
