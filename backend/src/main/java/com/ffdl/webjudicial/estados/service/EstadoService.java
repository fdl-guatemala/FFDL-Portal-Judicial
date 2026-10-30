package com.ffdl.webjudicial.estados.service;

import com.ffdl.webjudicial.estados.dto.EstadoDto;
import com.ffdl.webjudicial.estados.entity.Estado;
import com.ffdl.webjudicial.estados.repository.EstadoRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class EstadoService {
    private final EstadoRepository repository;

    public EstadoService(EstadoRepository repository) { this.repository = repository; }

    public List<EstadoDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public EstadoDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public EstadoDto crear(EstadoDto dto) {
        validarNombre(dto.nombre(), null);
        return toDto(repository.save(new Estado(dto.nombre(), dto.esFinal())));
    }

    @Transactional
    public EstadoDto actualizar(Integer id, EstadoDto dto) {
        Estado estado = buscar(id);
        validarNombre(dto.nombre(), id);
        estado.setNombre(dto.nombre());
        estado.setEsFinal(dto.esFinal());
        return toDto(repository.save(estado));
    }

    @Transactional
    public void eliminar(Integer id) { repository.delete(buscar(id)); }

    private Estado buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Estado no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un estado con ese nombre");
    }

    private EstadoDto toDto(Estado estado) {
        return new EstadoDto(estado.getId(), estado.getNombre(), estado.isEsFinal());
    }
}
