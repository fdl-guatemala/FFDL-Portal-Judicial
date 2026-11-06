package com.ffdl.webjudicial.oficiales.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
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
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;

    public OficialService(OficialRepository repository, AccesoExpedientes acceso,
                          AuditoriaService auditoria) {
        this.repository = repository;
        this.acceso = acceso;
        this.auditoria = auditoria;
    }

    public List<OficialDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public OficialDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public OficialDto crear(OficialDto dto) {
        var alcance = acceso.escrituraCatalogo();
        validarNombre(dto.nombre(), null);
        var creado = repository.save(new Oficial(dto.nombre()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "oficiales",
                creado.getId(), null, java.util.Map.of("nombre", creado.getNombre()), null));
        return toDto(creado);
    }

    @Transactional
    public OficialDto actualizar(Integer id, OficialDto dto) {
        acceso.escrituraAdministrativa();
        Oficial oficial = buscar(id);
        validarNombre(dto.nombre(), id);
        oficial.setNombre(dto.nombre());
        return toDto(repository.save(oficial));
    }

    @Transactional
    public void eliminar(Integer id) {
        acceso.escrituraAdministrativa();
        repository.delete(buscar(id));
    }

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
