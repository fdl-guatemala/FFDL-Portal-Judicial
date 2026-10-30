package com.ffdl.webjudicial.tiposjuicio.service;

import com.ffdl.webjudicial.tiposjuicio.dto.TipoJuicioDto;
import com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio;
import com.ffdl.webjudicial.tiposjuicio.repository.TipoJuicioRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class TipoJuicioService {
    private final TipoJuicioRepository repository;

    public TipoJuicioService(TipoJuicioRepository repository) { this.repository = repository; }

    public List<TipoJuicioDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public TipoJuicioDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public TipoJuicioDto crear(TipoJuicioDto dto) {
        validarNombre(dto.nombre(), null);
        return toDto(repository.save(new TipoJuicio(dto.nombre())));
    }

    @Transactional
    public TipoJuicioDto actualizar(Integer id, TipoJuicioDto dto) {
        TipoJuicio tipo = buscar(id);
        validarNombre(dto.nombre(), id);
        tipo.setNombre(dto.nombre());
        return toDto(repository.save(tipo));
    }

    @Transactional
    public void eliminar(Integer id) { repository.delete(buscar(id)); }

    private TipoJuicio buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Tipo de juicio no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un tipo de juicio con ese nombre");
    }

    private TipoJuicioDto toDto(TipoJuicio tipo) {
        return new TipoJuicioDto(tipo.getId(), tipo.getNombre());
    }
}
