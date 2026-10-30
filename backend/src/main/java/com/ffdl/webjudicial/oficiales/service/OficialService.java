package com.ffdl.webjudicial.oficiales.service;

import com.ffdl.webjudicial.oficiales.dto.OficialDto;
import com.ffdl.webjudicial.oficiales.entity.Oficial;
import com.ffdl.webjudicial.oficiales.repository.OficialRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class OficialService {
    private final OficialRepository repository;

    public OficialService(OficialRepository repository) { this.repository = repository; }

    public List<OficialDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public OficialDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public OficialDto crear(OficialDto dto) {
        validarNombre(dto.nombre(), null);
        return toDto(repository.save(new Oficial(dto.nombre())));
    }

    @Transactional
    public OficialDto actualizar(Integer id, OficialDto dto) {
        Oficial oficial = buscar(id);
        validarNombre(dto.nombre(), id);
        oficial.setNombre(dto.nombre());
        return toDto(repository.save(oficial));
    }

    @Transactional
    public void eliminar(Integer id) { repository.delete(buscar(id)); }

    private Oficial buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Oficial no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un oficial con ese nombre");
    }

    private OficialDto toDto(Oficial oficial) {
        return new OficialDto(oficial.getId(), oficial.getNombre());
    }
}
