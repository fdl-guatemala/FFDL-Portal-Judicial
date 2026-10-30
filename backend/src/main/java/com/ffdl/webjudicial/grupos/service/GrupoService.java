package com.ffdl.webjudicial.grupos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.grupos.dto.GrupoDto;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.grupos.repository.GrupoRepository;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.casos.service.Versiones;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class GrupoService {
    private final GrupoRepository repository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;

    public GrupoService(GrupoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones) {
        this.repository = repository;
        this.acceso = acceso;
        this.relaciones = relaciones;
    }

    public List<GrupoDto> listar() {
        var alcance = acceso.lectura();
        return repository.listarVisibles(alcance.admin(), alcance.global(), alcance.sucursalId())
                .stream().map(this::toDto).toList();
    }

    public GrupoDto obtener(Integer id) { return toDto(buscar(id, acceso.lectura())); }

    @Transactional
    public GrupoDto crear(GrupoDto dto) {
        acceso.escritura().exigirAdmin();
        validarCodigo(dto.codigo(), null);
        return toDto(repository.save(new Grupo(dto.codigo(), dto.nombre())));
    }

    @Transactional
    public GrupoDto actualizar(Integer id, GrupoDto dto) {
        var alcance = acceso.escritura();
        buscar(id, alcance);
        relaciones.protegerGrupos(id);
        alcance = acceso.escritura();
        Grupo grupo = buscar(id, alcance);
        Versiones.exigir(dto.version(), grupo.getVersion());
        validarCodigo(dto.codigo(), id);
        grupo.setCodigo(dto.codigo());
        grupo.setNombre(dto.nombre());
        repository.saveAndFlush(grupo);
        return toDto(grupo);
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Grupo buscar(Integer id, Alcance alcance) {
        return repository.buscarVisible(id, alcance.admin(), alcance.global(), alcance.sucursalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo no encontrado"));
    }

    private void validarCodigo(String codigo, Integer id) {
        boolean existe = id == null ? repository.existsByCodigo(codigo) : repository.existsByCodigoAndIdNot(codigo, id);
        if (existe) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un grupo con ese codigo");
    }

    private GrupoDto toDto(Grupo grupo) {
        return new GrupoDto(grupo.getId(), grupo.getCodigo(), grupo.getNombre(), grupo.getVersion());
    }
}
