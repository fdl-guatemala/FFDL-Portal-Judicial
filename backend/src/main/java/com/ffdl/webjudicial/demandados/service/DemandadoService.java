package com.ffdl.webjudicial.demandados.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.casos.service.Versiones;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class DemandadoService {
    private final DemandadoRepository repository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;
    private final AuditoriaService auditoria;

    public DemandadoService(DemandadoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                            AuditoriaService auditoria) {
        this.repository = repository;
        this.acceso = acceso;
        this.relaciones = relaciones;
        this.auditoria = auditoria;
    }

    public List<DemandadoDto> listar(Integer casoId) {
        var alcance = acceso.lectura();
        if (casoId != null) relaciones.caso(casoId, alcance);
        List<Demandado> demandados = repository.listarVisibles(alcance.global(), alcance.sucursalId(), casoId);
        return demandados.stream().map(this::toDto).toList();
    }

    public DemandadoDto obtener(Integer id) { return toDto(buscar(id, acceso.lectura())); }

    @Transactional
    public DemandadoDto crear(DemandadoDto dto) {
        var alcance = acceso.escritura();
        relaciones.caso(dto.casoId(), alcance);
        relaciones.protegerCasos(dto.casoId());
        alcance = acceso.escritura();
        relaciones.caso(dto.casoId(), alcance);
        Demandado demandado = new Demandado(dto.casoId(), dto.nombre());
        copiar(dto, demandado);
        return toDto(repository.save(demandado));
    }

    @Transactional
    public DemandadoDto actualizar(Integer id, DemandadoDto dto) {
        var alcance = acceso.escritura();
        Demandado demandado = buscar(id, alcance);
        var destino = relaciones.caso(dto.casoId(), alcance);
        relaciones.protegerDemandados(id);
        demandado = buscar(id, alcance);
        relaciones.protegerCasos(demandado.getCasoId(), dto.casoId());
        alcance = acceso.escritura();
        demandado = buscar(id, alcance);
        destino = relaciones.caso(dto.casoId(), alcance);
        Integer origenId = demandado.getCasoId();
        boolean cambio = !Objects.equals(origenId, dto.casoId());
        if (cambio) {
            alcance.exigirAdmin();
            var origen = relaciones.caso(origenId, alcance);
            if (origen.isDemandaPresentada() || origen.getFechaPresentacionDemanda() != null
                    || destino.isDemandaPresentada() || destino.getFechaPresentacionDemanda() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Ambos casos deben tener la demanda sin presentar y sin fecha de presentacion");
            }
            if (!Objects.equals(origen.getSucursal().getId(), destino.getSucursal().getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Ambos casos deben pertenecer a la misma sucursal");
            }
            if (repository.tieneReferencias(id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede trasladar un demandado con actuaciones o documentos");
            }
        }
        Versiones.exigir(dto.version(), demandado.getVersion());
        copiar(dto, demandado);
        if (cambio) {
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CAMBIO_CASO", "demandados", id,
                    Map.of("casoId", origenId), Map.of("casoId", dto.casoId()), null));
        }
        repository.saveAndFlush(demandado);
        return toDto(demandado);
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Demandado buscar(Integer id, Alcance alcance) {
        return repository.buscarVisible(id, alcance.global(), alcance.sucursalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Demandado no encontrado"));
    }

    private void copiar(DemandadoDto dto, Demandado demandado) {
        demandado.setCasoId(dto.casoId());
        demandado.setNombre(dto.nombre());
        demandado.setMontoDemanda(dto.montoDemanda());
        demandado.setCapital(valorOZero(dto.capital()));
        demandado.setGastosAdministrativos(valorOZero(dto.gastosAdministrativos()));
        demandado.setMora(valorOZero(dto.mora()));
        demandado.setSaldoSistema(dto.saldoSistema());
        demandado.setGastosCobranza(valorOZero(dto.gastosCobranza()));
        demandado.setCostasProcesales(valorOZero(dto.costasProcesales()));
        demandado.setEdictos(valorOZero(dto.edictos()));
        demandado.setOrigenDatos(dto.origenDatos());
        demandado.setReferenciaOrigen(dto.referenciaOrigen());
    }

    private BigDecimal valorOZero(BigDecimal valor) { return valor == null ? BigDecimal.ZERO : valor; }

    private DemandadoDto toDto(Demandado d) {
        return new DemandadoDto(d.getId(), d.getCasoId(), d.getNombre(), d.getMontoDemanda(),
                d.getCapital(), d.getGastosAdministrativos(), d.getMora(), d.getSaldoSistema(),
                d.getGastosCobranza(), d.getCostasProcesales(), d.getEdictos(),
                d.getOrigenDatos(), d.getReferenciaOrigen(), d.getVersion());
    }
}
