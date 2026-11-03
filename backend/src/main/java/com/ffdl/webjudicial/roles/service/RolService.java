package com.ffdl.webjudicial.roles.service;

import com.ffdl.webjudicial.roles.dto.RolDto;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class RolService {
    private final RolRepository repository;

    public RolService(RolRepository repository) { this.repository = repository; }

    public List<RolDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public RolDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public RolDto crear(RolDto dto) {
        validarNombre(dto.nombre(), null);
        return toDto(repository.save(new Rol(dto.nombre())));
    }

    @Transactional
    public RolDto actualizar(Integer id, RolDto dto) {
        // Comparte el bloqueo de UsuarioService; renombrar Admin eliminaria su alcance.
        var admin = repository.bloquearAdmin();
        if (admin.isPresent() && admin.get().getId().equals(id) && !"Admin".equals(dto.nombre())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede renombrar el rol Admin");
        }
        Rol rol = buscar(id);
        validarNombre(dto.nombre(), id);
        rol.setNombre(dto.nombre());
        return toDto(repository.save(rol));
    }

    @Transactional
    public void eliminar(Integer id) { repository.delete(buscar(id)); }

    private Rol buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Rol no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un rol con ese nombre");
    }

    private RolDto toDto(Rol rol) { return new RolDto(rol.getId(), rol.getNombre()); }
}
