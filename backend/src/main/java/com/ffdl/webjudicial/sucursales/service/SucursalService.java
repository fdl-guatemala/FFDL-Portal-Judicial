package com.ffdl.webjudicial.sucursales.service;

import com.ffdl.webjudicial.sucursales.dto.SucursalDto;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class SucursalService {

    private final SucursalRepository repository;

    public SucursalService(SucursalRepository repository) {
        this.repository = repository;
    }

    public List<SucursalDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public SucursalDto obtener(Integer id) {
        return toDto(buscar(id));
    }

    @Transactional
    public SucursalDto crear(SucursalDto dto) {
        if (repository.existsByCodigo(dto.codigo())) {
            throw codigoDuplicado();
        }
        return toDto(repository.save(new Sucursal(dto.codigo(), dto.nombre())));
    }

    @Transactional
    public SucursalDto actualizar(Integer id, SucursalDto dto) {
        Sucursal sucursal = buscar(id);
        if (repository.existsByCodigoAndIdNot(dto.codigo(), id)) {
            throw codigoDuplicado();
        }
        sucursal.setCodigo(dto.codigo());
        sucursal.setNombre(dto.nombre());
        return toDto(repository.save(sucursal));
    }

    @Transactional
    public void eliminar(Integer id) {
        repository.delete(buscar(id));
    }

    private Sucursal buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal no encontrada"));
    }

    private ResponseStatusException codigoDuplicado() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una sucursal con ese codigo");
    }

    private SucursalDto toDto(Sucursal sucursal) {
        return new SucursalDto(sucursal.getId(), sucursal.getCodigo(), sucursal.getNombre());
    }
}
