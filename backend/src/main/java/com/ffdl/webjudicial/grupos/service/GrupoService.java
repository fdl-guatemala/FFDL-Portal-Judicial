package com.ffdl.webjudicial.grupos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.grupos.dto.GrupoDto;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.grupos.repository.GrupoRepository;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.casos.service.Versiones;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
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
    private final AuditoriaService auditoria;

    public GrupoService(GrupoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones, AuditoriaService auditoria) {
        this.repository = repository;
        this.acceso = acceso;
        this.relaciones = relaciones;
        this.auditoria = auditoria;
    }

    public List<GrupoDto> listar() {
        var alcance = acceso.lectura();
        var grupos = repository.listarVisibles(alcance.admin(), alcance.global(), alcance.sucursalId());
        var ids = grupos.stream().map(Grupo::getId).toList();
        var casos = ids.isEmpty() ? java.util.Map.<Integer, Integer>of() : repository.casosPorGrupos(ids).stream()
                .collect(java.util.stream.Collectors.toMap(
                        com.ffdl.webjudicial.grupos.repository.GrupoCasoProjection::getGrupoId,
                        com.ffdl.webjudicial.grupos.repository.GrupoCasoProjection::getCasoId));
        return grupos.stream().map(grupo -> toDto(grupo, casos.get(grupo.getId()))).toList();
    }

    public GrupoDto obtener(Integer id) {
        var grupo = buscar(id, acceso.lectura());
        var caso = repository.casosPorGrupos(List.of(id)).stream().findFirst()
                .map(com.ffdl.webjudicial.grupos.repository.GrupoCasoProjection::getCasoId).orElse(null);
        return toDto(grupo, caso);
    }

    @Transactional
    public GrupoDto crear(GrupoDto dto) {
        var alcance = acceso.escritura();
        alcance.exigirAdmin();
        repository.validarCodigo(dto.codigo(), null);
        Grupo grupo = repository.save(new Grupo(dto.codigo(), dto.nombre()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "grupos", grupo.getId(), null, valores(grupo), null));
        return toDto(grupo);
    }

    @Transactional
    public GrupoDto actualizar(Integer id, GrupoDto dto) {
        var alcance = acceso.escritura();
        buscar(id, alcance);
        relaciones.protegerGrupos(id);
        alcance = acceso.escritura();
        Grupo grupo = buscar(id, alcance);
        Versiones.exigir(dto.version(), grupo.getVersion());
        repository.validarCodigo(dto.codigo(), id);
        var anterior = valores(grupo);
        grupo.setCodigo(dto.codigo());
        grupo.setNombre(dto.nombre());
        if (!anterior.equals(valores(grupo))) {
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "MODIFICAR", "grupos", id, anterior, valores(grupo), null));
        }
        repository.saveAndFlush(grupo);
        return toDto(grupo);
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Grupo buscar(Integer id, Alcance alcance) {
        return repository.buscarVisible(id, alcance.admin(), alcance.global(), alcance.sucursalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo no encontrado"));
    }

    private Map<String, Object> valores(Grupo grupo) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("codigo", grupo.getCodigo());
        v.put("nombre", grupo.getNombre());
        return v;
    }

    private GrupoDto toDto(Grupo grupo) {
        return toDto(grupo, null);
    }

    private GrupoDto toDto(Grupo grupo, Integer casoId) {
        return new GrupoDto(grupo.getId(), grupo.getCodigo(), grupo.getNombre(), grupo.getVersion(), casoId);
    }
}
