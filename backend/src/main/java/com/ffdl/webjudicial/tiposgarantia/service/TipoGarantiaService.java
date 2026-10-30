package com.ffdl.webjudicial.tiposgarantia.service;

import com.ffdl.webjudicial.tiposgarantia.dto.TipoGarantiaDto;
import com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia;
import com.ffdl.webjudicial.tiposgarantia.repository.TipoGarantiaRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class TipoGarantiaService {
    private final TipoGarantiaRepository repository;

    public TipoGarantiaService(TipoGarantiaRepository repository) { this.repository = repository; }

    public List<TipoGarantiaDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public TipoGarantiaDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public TipoGarantiaDto crear(TipoGarantiaDto dto) {
        validarNombre(dto.nombre(), null);
        return toDto(repository.save(new TipoGarantia(dto.nombre())));
    }

    @Transactional
    public TipoGarantiaDto actualizar(Integer id, TipoGarantiaDto dto) {
        TipoGarantia tipo = buscar(id);
        validarNombre(dto.nombre(), id);
        tipo.setNombre(dto.nombre());
        return toDto(repository.save(tipo));
    }

    @Transactional
    public void eliminar(Integer id) { repository.delete(buscar(id)); }

    private TipoGarantia buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Tipo de garantia no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un tipo de garantia con ese nombre");
    }

    private TipoGarantiaDto toDto(TipoGarantia tipo) {
        return new TipoGarantiaDto(tipo.getId(), tipo.getNombre());
    }
}
