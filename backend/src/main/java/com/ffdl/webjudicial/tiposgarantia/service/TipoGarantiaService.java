package com.ffdl.webjudicial.tiposgarantia.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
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
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;
    private final com.ffdl.webjudicial.catalogos.CatalogoReferencias referencias;

    public TipoGarantiaService(TipoGarantiaRepository repository, AccesoExpedientes acceso,
                               AuditoriaService auditoria, com.ffdl.webjudicial.catalogos.CatalogoReferencias referencias) {
        this.repository = repository;
        this.acceso = acceso;
        this.auditoria = auditoria;
        this.referencias = referencias;
    }

    public List<TipoGarantiaDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public TipoGarantiaDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public TipoGarantiaDto crear(TipoGarantiaDto dto) {
        var alcance = acceso.escrituraCatalogo();
        validarNombre(dto.nombre(), null);
        var creado = repository.save(new TipoGarantia(dto.nombre()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "tipos_garantia",
                creado.getId(), null, java.util.Map.of("nombre", creado.getNombre()), null));
        return toDto(creado);
    }

    @Transactional
    public TipoGarantiaDto actualizar(Integer id, TipoGarantiaDto dto, String condicion) {
        var alcance = acceso.escrituraCatalogo();
        TipoGarantia tipo = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        com.ffdl.webjudicial.catalogos.CatalogoCondicion.exigir(condicion, id, tipo.getNombre());
        validarNombre(dto.nombre(), id);
        String anterior = tipo.getNombre();
        tipo.setNombre(dto.nombre());
        repository.saveAndFlush(tipo);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ACTUALIZAR", "tipos_garantia",
                id, java.util.Map.of("nombre", anterior), java.util.Map.of("nombre", tipo.getNombre()), null));
        return toDto(tipo);
    }

    @Transactional
    public void eliminar(Integer id) {
        var alcance = acceso.eliminacionCatalogo();
        var registro = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        referencias.exigirSinReferencias("tipos_garantia", id, registro.getNombre());
        repository.delete(registro);
        repository.flush();
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ELIMINAR", "tipos_garantia",
                id, java.util.Map.of("nombre", registro.getNombre()), null, null));
    }

    private TipoGarantia buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Tipo de garantia no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        if (nombre == null || nombre.isBlank() || nombre.length() > 80)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre inválido");
        boolean existe = id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un tipo de garantia con ese nombre");
    }

    private TipoGarantiaDto toDto(TipoGarantia tipo) {
        return new TipoGarantiaDto(tipo.getId(), tipo.getNombre());
    }
}
