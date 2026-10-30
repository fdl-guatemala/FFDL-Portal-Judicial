package com.ffdl.webjudicial.casos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.grupos.repository.GrupoRepository;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class RelacionesExpediente {
    private final CasoRepository casos;
    private final DemandadoRepository demandados;
    private final GrupoRepository grupos;
    private final BloqueosExpediente bloqueos;

    public RelacionesExpediente(CasoRepository casos, DemandadoRepository demandados, GrupoRepository grupos,
                                BloqueosExpediente bloqueos) {
        this.casos = casos;
        this.demandados = demandados;
        this.grupos = grupos;
        this.bloqueos = bloqueos;
    }

    public void protegerCasos(Integer... ids) { bloqueos.bloquear(Caso.class, ids); }
    public void protegerGrupos(Integer... ids) { bloqueos.bloquear(Grupo.class, ids); }
    public void protegerDemandados(Integer... ids) { bloqueos.bloquear(com.ffdl.webjudicial.demandados.entity.Demandado.class, ids); }
    public void protegerActuaciones(Integer... ids) { bloqueos.bloquear(com.ffdl.webjudicial.actuaciones.entity.Actuacion.class, ids); }
    public void protegerDocumentos(Integer... ids) { bloqueos.bloquear(com.ffdl.webjudicial.documentos.entity.Documento.class, ids); }

    public Caso caso(Integer id, Alcance alcance) {
        return casos.buscarVisible(id, alcance.global(), alcance.sucursalId())
                .orElseThrow(() -> noEncontrado("Caso"));
    }

    public void demandado(Integer id, Integer casoId, Alcance alcance) {
        if (id == null) return;
        var demandado = demandado(id, alcance);
        if (!Objects.equals(demandado.getCasoId(), casoId)) throw AccesoExpedientes.denegado();
    }

    public com.ffdl.webjudicial.demandados.entity.Demandado demandado(Integer id, Alcance alcance) {
        return demandados.buscarVisible(id, alcance.global(), alcance.sucursalId())
                .orElseThrow(() -> noEncontrado("Demandado"));
    }

    public Grupo grupo(Integer id, Alcance alcance) {
        if (id == null) return null;
        return grupos.buscarVisible(id, alcance.admin(), alcance.global(), alcance.sucursalId())
                .orElseThrow(() -> noEncontrado("Grupo"));
    }

    public static ResponseStatusException noEncontrado(String recurso) {
        // Un ID ajeno y un ID inexistente producen la misma respuesta.
        return new ResponseStatusException(HttpStatus.NOT_FOUND, recurso + " no encontrado");
    }
}
