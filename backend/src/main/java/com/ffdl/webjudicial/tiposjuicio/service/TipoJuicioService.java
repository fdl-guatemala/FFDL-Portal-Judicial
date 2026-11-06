package com.ffdl.webjudicial.tiposjuicio.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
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
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;

    public TipoJuicioService(TipoJuicioRepository repository, AccesoExpedientes acceso,
                             AuditoriaService auditoria) {
        this.repository = repository;
        this.acceso = acceso;
        this.auditoria = auditoria;
    }

    public List<TipoJuicioDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public TipoJuicioDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public TipoJuicioDto crear(TipoJuicioDto dto) {
        var alcance = acceso.escrituraCatalogo();
        validarNombre(dto.nombre(), null);
        var creado = repository.save(new TipoJuicio(dto.nombre()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "tipos_juicio",
                creado.getId(), null, java.util.Map.of("nombre", creado.getNombre()), null));
        return toDto(creado);
    }

    @Transactional
    public TipoJuicioDto actualizar(Integer id, TipoJuicioDto dto) {
        acceso.escrituraAdministrativa();
        TipoJuicio tipo = buscar(id);
        validarNombre(dto.nombre(), id);
        tipo.setNombre(dto.nombre());
        return toDto(repository.save(tipo));
    }

    @Transactional
    public void eliminar(Integer id) {
        acceso.escrituraAdministrativa();
        repository.delete(buscar(id));
    }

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
