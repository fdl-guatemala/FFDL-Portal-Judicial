package com.ffdl.webjudicial.categoriasdocumentos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.catalogos.CatalogoCondicion;
import com.ffdl.webjudicial.catalogos.CatalogoReferencias;
import com.ffdl.webjudicial.categoriasdocumentos.dto.CategoriaDocumentoDto;
import com.ffdl.webjudicial.categoriasdocumentos.entity.CategoriaDocumento;
import com.ffdl.webjudicial.categoriasdocumentos.repository.CategoriaDocumentoRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class CategoriaDocumentoService {
    private final CategoriaDocumentoRepository repository;
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;
    private final CatalogoReferencias referencias;

    public CategoriaDocumentoService(CategoriaDocumentoRepository repository, AccesoExpedientes acceso,
                                     AuditoriaService auditoria, CatalogoReferencias referencias) {
        this.repository = repository;
        this.acceso = acceso;
        this.auditoria = auditoria;
        this.referencias = referencias;
    }

    public List<CategoriaDocumentoDto> listar() {
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public CategoriaDocumentoDto obtener(Integer id) { return toDto(buscar(id)); }

    @Transactional
    public CategoriaDocumentoDto crear(CategoriaDocumentoDto dto) {
        var alcance = acceso.escrituraCatalogo();
        validarNombre(dto.nombre(), null);
        var creado = repository.save(new CategoriaDocumento(dto.nombre().trim()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "categorias_documento",
                creado.getId(), null, java.util.Map.of("nombre", creado.getNombre()), null));
        return toDto(creado);
    }

    @Transactional
    public CategoriaDocumentoDto actualizar(Integer id, CategoriaDocumentoDto dto, String condicion) {
        var alcance = acceso.escrituraCatalogo();
        var categoria = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        CatalogoCondicion.exigir(condicion, id, categoria.getNombre());
        validarNombre(dto.nombre(), id);
        String anterior = categoria.getNombre();
        categoria.setNombre(dto.nombre().trim());
        repository.saveAndFlush(categoria);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ACTUALIZAR", "categorias_documento",
                id, java.util.Map.of("nombre", anterior), java.util.Map.of("nombre", categoria.getNombre()), null));
        return toDto(categoria);
    }

    @Transactional
    public void eliminar(Integer id) {
        var alcance = acceso.eliminacionCatalogo();
        var categoria = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        referencias.exigirSinReferencias("categorias_documento", id, categoria.getNombre());
        repository.delete(categoria);
        repository.flush();
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ELIMINAR", "categorias_documento",
                id, java.util.Map.of("nombre", categoria.getNombre()), null, null));
    }

    private CategoriaDocumento buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoría de documento no encontrada"));
    }

    private void validarNombre(String nombre, Integer id) {
        if (nombre == null || nombre.isBlank() || nombre.trim().length() > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre inválido");
        boolean existe = id == null ? repository.existsByNombre(nombre.trim())
                : repository.existsByNombreAndIdNot(nombre.trim(), id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Ya existe una categoría de documento con ese nombre");
    }

    private CategoriaDocumentoDto toDto(CategoriaDocumento categoria) {
        return new CategoriaDocumentoDto(categoria.getId(), categoria.getNombre());
    }
}
