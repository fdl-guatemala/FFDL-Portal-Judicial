package com.ffdl.webjudicial.casos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.casos.dto.*;
import com.ffdl.webjudicial.demandados.service.DemandadoService;
import com.ffdl.webjudicial.grupos.service.GrupoService;
import jakarta.validation.Validator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class RegistroExpedienteService {
    private final CasoService casos;
    private final DemandadoService demandados;
    private final GrupoService grupos;
    private final AccesoExpedientes acceso;
    private final Validator validator;

    public RegistroExpedienteService(CasoService casos, DemandadoService demandados, GrupoService grupos,
                                     AccesoExpedientes acceso, Validator validator) {
        this.casos = casos;
        this.demandados = demandados;
        this.grupos = grupos;
        this.acceso = acceso;
        this.validator = validator;
    }

    public RegistroCompletoRespuesta registrar(RegistroCompletoDto dto) {
        return registrar(dto,null);
    }

    public RegistroCompletoRespuesta registrar(RegistroCompletoDto dto, java.util.Set<String> presentes) {
        acceso.escritura();
        validar(dto);
        if (dto.caso().grupoId() != null || (dto.grupoId() != null && dto.grupo() != null))
            throw invalido("Seleccione un solo tipo de grupo");
        if (dto.grupo() == null && dto.demandados().size() != 1) {
            throw invalido("El caso individual requiere exactamente un demandado");
        }
        if (dto.grupo() != null) acceso.creacionGrupo();
        var caso = presentes==null ? dto.grupo() != null
                ? casos.crearConGrupoNuevo(dto.caso(), dto.grupo())
                : dto.grupoId() == null
                    ? casos.crear(dto.caso())
                    : casos.crearConGrupoExistente(dto.caso(), dto.grupoId())
                : dto.grupo() != null
                    ? casos.crearConGrupoNuevo(dto.caso(),dto.grupo(),presentes)
                    : dto.grupoId()==null ? casos.crear(dto.caso(),presentes)
                    : casos.crearConGrupoExistente(dto.caso(),dto.grupoId(),presentes);
        int casoId = caso.id();
        var altas = demandados.crearParaCaso(casoId, dto.demandados().stream().map(d -> d.paraCaso(casoId)).toList());
        // La creacion de demandados puede provocar flush. Responder con versiones finales.
        caso = casos.obtener(caso.id());
        return new RegistroCompletoRespuesta(caso, caso.grupoId() == null ? null : grupos.obtener(caso.grupoId()),
                altas);
    }

    public RegistroCompletoRespuesta vincular(Integer casoId, VincularGrupoDto dto) {
        acceso.creacionGrupo();
        validar(dto);
        var caso = casos.vincularGrupoNuevo(casoId, dto);
        return new RegistroCompletoRespuesta(caso, grupos.obtener(caso.grupoId()), List.of());
    }

    private void validar(Object dto) {
        if (dto == null || !validator.validate(dto).isEmpty()) throw invalido("Datos de registro invalidos");
    }

    private static ResponseStatusException invalido(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
