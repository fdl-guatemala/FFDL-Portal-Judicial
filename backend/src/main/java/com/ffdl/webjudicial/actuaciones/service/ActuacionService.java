package com.ffdl.webjudicial.actuaciones.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.casos.service.Versiones;
import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.actuaciones.entity.Actuacion;
import com.ffdl.webjudicial.actuaciones.repository.ActuacionRepository;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ActuacionService {
    private final ActuacionRepository repository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;
    private final AuditoriaService auditoria;

    public ActuacionService(ActuacionRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                           AuditoriaService auditoria) {
        this.repository = repository;
        this.acceso = acceso;
        this.relaciones = relaciones;
        this.auditoria = auditoria;
    }

    public List<ActuacionDto> listar(Integer casoId) {
        var alcance = acceso.lectura();
        if (casoId != null) relaciones.caso(casoId, alcance);
        List<Actuacion> actuaciones = repository.listarVisibles(alcance.global(), alcance.sucursalId(), casoId);
        return actuaciones.stream().map(this::toDto).toList();
    }

    public ActuacionDto obtener(Integer id) { return toDto(buscar(id, acceso.lectura())); }

    public List<ActuacionDto> historialDemandado(Integer casoId, Integer demandadoId) {
        var alcance = acceso.lectura();
        var demandado = relaciones.demandado(demandadoId, alcance);
        if (casoId != null) {
            relaciones.caso(casoId, alcance);
            relaciones.demandado(demandadoId, casoId, alcance);
        }
        return repository.historialDemandado(alcance.global(), alcance.sucursalId(),
                demandado.getCasoId(), demandadoId).stream().map(this::toDto).toList();
    }

    @Transactional
    public ActuacionDto crear(ActuacionDto dto) {
        var alcance = acceso.escritura();
        relaciones.caso(dto.casoId(), alcance);
        relaciones.protegerCasos(dto.casoId());
        alcance = acceso.escritura();
        relaciones.caso(dto.casoId(), alcance);
        Actuacion actuacion = new Actuacion(dto.casoId(), null, dto.fecha(),
                dto.descripcion(), alcance.usuarioId());
        repository.save(actuacion);
        registrar(alcance, "CREAR", actuacion, null);
        return toDto(actuacion);
    }

    @Transactional
    public ActuacionDto actualizar(Integer id, ActuacionDto dto) {
        var alcance = acceso.escritura();
        Actuacion actuacion = buscar(id, alcance);
        relaciones.protegerActuaciones(id);
        actuacion = buscar(id, alcance);
        if (actuacion.getDemandadoId() != null)
            relaciones.protegerDemandados(actuacion.getDemandadoId());
        relaciones.protegerCasos(actuacion.getCasoId());
        alcance = acceso.escritura();
        actuacion = buscar(id, alcance);
        if (!Objects.equals(actuacion.getCasoId(), dto.casoId())) {
            relaciones.caso(dto.casoId(), alcance);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La actuación conserva su expediente original");
        }
        Versiones.exigir(dto.version(), actuacion.getVersion());
        if (Objects.equals(actuacion.getFecha(), dto.fecha())
                && Objects.equals(actuacion.getDescripcion(), dto.descripcion())) {
            return toDto(actuacion);
        }
        Map<String, Object> anterior = valores(actuacion);
        actuacion.setFecha(dto.fecha());
        actuacion.setDescripcion(dto.descripcion());
        repository.save(actuacion);
        registrar(alcance, "MODIFICAR", actuacion, anterior);
        repository.flush();
        return toDto(actuacion);
    }

    private void registrar(Alcance alcance, String accion, Actuacion actuacion, Map<String, Object> anterior) {
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), accion, "actuaciones", actuacion.getId(),
                anterior, valores(actuacion), null));
    }

    private Map<String, Object> valores(Actuacion actuacion) {
        Map<String, Object> valores = new LinkedHashMap<>();
        valores.put("casoId", actuacion.getCasoId());
        valores.put("demandadoId", actuacion.getDemandadoId());
        valores.put("fecha", actuacion.getFecha().toString());
        valores.put("descripcion", actuacion.getDescripcion());
        valores.put("usuarioId", actuacion.getUsuarioId());
        return valores;
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Actuacion buscar(Integer id, Alcance alcance) {
        return repository.buscarVisible(id, alcance.global(), alcance.sucursalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Actuacion no encontrada"));
    }

    private ActuacionDto toDto(Actuacion a) {
        return new ActuacionDto(a.getId(), a.getCasoId(), a.getDemandadoId(), a.getFecha(),
                a.getDescripcion(), a.getUsuarioId(), a.getVersion());
    }
}
