package com.ffdl.webjudicial.auditoria.service;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.entity.Auditoria;
import com.ffdl.webjudicial.auditoria.repository.AuditoriaRepository;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class AuditoriaService {
    private final AuditoriaRepository repository;
    private final UsuarioRepository usuarioRepository;
    private final AccesoExpedientes acceso;

    public AuditoriaService(AuditoriaRepository repository, UsuarioRepository usuarioRepository, AccesoExpedientes acceso) {
        this.repository = repository;
        this.usuarioRepository = usuarioRepository;
        this.acceso = acceso;
    }

    public List<AuditoriaDto> listar(String tabla, Integer registroId) {
        acceso.administracion();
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

    public AuditoriaDto obtener(Long id) {
        acceso.administracion();
        return toDto(buscar(id));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AuditoriaDto crear(AuditoriaDto dto) {
        var alcance = acceso.escritura();
        if (!Objects.equals(dto.usuarioId(), alcance.usuarioId())) throw AccesoExpedientes.denegado();
        Auditoria auditoria = new Auditoria(buscarUsuario(alcance.usuarioId()), dto.accion(),
                dto.tabla(), dto.registroId());
        auditoria.setValorAnterior(dto.valorAnterior());
        auditoria.setValorNuevo(dto.valorNuevo());
        return toDto(repository.save(auditoria));
    }

    @Transactional
    public AuditoriaDto actualizar(Long id, AuditoriaDto dto) {
        throw AccesoExpedientes.denegado();
    }

    @Transactional
    public void eliminar(Long id) { throw AccesoExpedientes.denegado(); }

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
