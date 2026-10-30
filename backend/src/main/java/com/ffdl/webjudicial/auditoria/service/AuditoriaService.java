package com.ffdl.webjudicial.auditoria.service;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.entity.Auditoria;
import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class AuditoriaService {
    private final AuditoriaRepository repository;
    private final UsuarioRepository usuarioRepository;

    public AuditoriaService(AuditoriaRepository repository, UsuarioRepository usuarioRepository) {
        this.repository = repository;
        this.usuarioRepository = usuarioRepository;
    }

    public List<AuditoriaDto> listar(String tabla, Integer registroId) {
        List<Auditoria> registros;
        if (tabla != null && registroId != null) {
            registros = repository.findByTablaAndRegistroIdOrderByFechaDesc(tabla, registroId);
        } else if (tabla != null) {
            registros = repository.findByTablaOrderByFechaDesc(tabla);
        } else if (registroId != null) {
            registros = repository.findByRegistroIdOrderByFechaDesc(registroId);
        } else {
            registros = repository.findAll(Sort.by(Sort.Order.desc("fecha"), Sort.Order.desc("id")));
        }
        return registros.stream().map(this::toDto).toList();
    }

    public AuditoriaDto obtener(Long id) { return toDto(buscar(id)); }

    @Transactional
    public AuditoriaDto crear(AuditoriaDto dto) {
        Auditoria auditoria = new Auditoria(buscarUsuario(dto.usuarioId()), dto.accion(),
                dto.tabla(), dto.registroId());
        auditoria.setValorAnterior(dto.valorAnterior());
        auditoria.setValorNuevo(dto.valorNuevo());
        return toDto(repository.save(auditoria));
    }

    @Transactional
    public AuditoriaDto actualizar(Long id, AuditoriaDto dto) {
        Auditoria auditoria = buscar(id);
        auditoria.setUsuario(buscarUsuario(dto.usuarioId()));
        auditoria.setAccion(dto.accion());
        auditoria.setTabla(dto.tabla());
        auditoria.setRegistroId(dto.registroId());
        auditoria.setValorAnterior(dto.valorAnterior());
        auditoria.setValorNuevo(dto.valorNuevo());
        return toDto(repository.save(auditoria));
    }

    @Transactional
    public void eliminar(Long id) { repository.delete(buscar(id)); }

    private Auditoria buscar(Long id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro de auditoria no encontrado"));
    }

    private Usuario buscarUsuario(Integer id) {
        return usuarioRepository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    private AuditoriaDto toDto(Auditoria a) {
        return new AuditoriaDto(a.getId(), a.getUsuario().getId(), a.getAccion(), a.getTabla(),
                a.getRegistroId(), a.getValorAnterior(), a.getValorNuevo(), a.getFecha());
    }
}
