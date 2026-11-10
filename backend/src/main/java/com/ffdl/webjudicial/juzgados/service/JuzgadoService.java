package com.ffdl.webjudicial.juzgados.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.juzgados.dto.JuzgadoDto;
import com.ffdl.webjudicial.juzgados.entity.Juzgado;
import com.ffdl.webjudicial.juzgados.repository.JuzgadoRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class JuzgadoService {
    private final JuzgadoRepository repository;
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;
    private final com.ffdl.webjudicial.catalogos.CatalogoReferencias referencias;

    public JuzgadoService(JuzgadoRepository repository, AccesoExpedientes acceso,
                          AuditoriaService auditoria, com.ffdl.webjudicial.catalogos.CatalogoReferencias referencias) {
        this.repository = repository;
        this.acceso = acceso;
        this.auditoria = auditoria;
        this.referencias = referencias;
    }

    public List<JuzgadoDto> listar() {
        acceso.lectura();
        return repository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
    }

    public JuzgadoDto obtener(Integer id) { acceso.lectura(); return toDto(buscar(id)); }

    @Transactional
    public JuzgadoDto crear(JuzgadoDto dto) {
        var alcance = acceso.escrituraCatalogo();
        validarNombre(dto.nombre(), null);
        var creado = repository.saveAndFlush(new Juzgado(dto.nombre()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "juzgados",
                creado.getId(), null, java.util.Map.of("nombre", creado.getNombre()), null));
        return toDto(creado);
    }

    @Transactional
    public JuzgadoDto actualizar(Integer id, JuzgadoDto dto, String condicion) {
        var alcance = acceso.escrituraCatalogo();
        var registro = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Juzgado no encontrado"));
        com.ffdl.webjudicial.catalogos.CatalogoCondicion.exigir(condicion, id, registro.getNombre());
        validarNombre(dto.nombre(), id);
        String anterior = registro.getNombre();
        registro.setNombre(dto.nombre());
        repository.saveAndFlush(registro);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ACTUALIZAR", "juzgados",
                id, java.util.Map.of("nombre", anterior), java.util.Map.of("nombre", registro.getNombre()), null));
        return toDto(registro);
    }

    @Transactional
    public void eliminar(Integer id) {
        var alcance = acceso.eliminacionCatalogo();
        var registro = repository.buscarParaEditar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Juzgado no encontrado"));
        referencias.exigirSinReferencias("juzgados", id, registro.getNombre());
        repository.delete(registro);
        repository.flush();
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "ELIMINAR", "juzgados",
                id, java.util.Map.of("nombre", registro.getNombre()), null, null));
    }

    private Juzgado buscar(Integer id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Juzgado no encontrado"));
    }

    private void validarNombre(String nombre, Integer id) {
        if (nombre == null || nombre.isBlank() || nombre.length()>150)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de juzgado inválido");
        if (id == null ? repository.existsByNombre(nombre) : repository.existsByNombreAndIdNot(nombre, id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un juzgado con ese nombre");
    }

    private JuzgadoDto toDto(Juzgado juzgado) {
        return new JuzgadoDto(juzgado.getId(), juzgado.getNombre());
    }
}
