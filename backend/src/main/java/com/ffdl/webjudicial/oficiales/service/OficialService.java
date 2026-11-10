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
    private final com.ffdl.webjudicial.catalogos.CatalogoReferencias referencias;

    public OficialService(OficialRepository repository, AccesoExpedientes acceso,
                          AuditoriaService auditoria, com.ffdl.webjudicial.catalogos.CatalogoReferencias referencias) {
        this.repository = repository;
        this.acceso = acceso;
        this.auditoria = auditoria;
        this.referencias = referencias;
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
    public OficialDto actualizar(Integer id, OficialDto dto, String condicion) {
        var alcance = acceso.escrituraCatalogo();
        Oficial oficial = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        com.ffdl.webjudicial.catalogos.CatalogoCondicion.exigir(condicion, id, oficial.getNombre());
        validarNombre(dto.nombre(), id);
        String anterior = oficial.getNombre();
        oficial.setNombre(dto.nombre());
        repository.saveAndFlush(oficial);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ACTUALIZAR", "oficiales",
                id, java.util.Map.of("nombre", anterior), java.util.Map.of("nombre", oficial.getNombre()), null));
        return toDto(oficial);
    }

    @Transactional
    public void eliminar(Integer id) {
        var alcance = acceso.eliminacionCatalogo();
        var registro = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        referencias.exigirSinReferencias("oficiales", id, registro.getNombre());
        repository.delete(registro);
        repository.flush();
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ELIMINAR", "oficiales",
                id, java.util.Map.of("nombre", registro.getNombre()), null, null));
    }

    private Oficial buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Oficial no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        if (nombre == null || nombre.isBlank() || nombre.length() > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre inválido");
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un oficial con ese nombre");
    }

    private OficialDto toDto(Oficial oficial) {
        return new OficialDto(oficial.getId(), oficial.getNombre());
    }
}
