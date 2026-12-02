package com.ffdl.webjudicial.demandados.service;

import com.ffdl.webjudicial.legacy.dto.LegacyCartera;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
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
import java.util.LinkedHashMap;
import com.ffdl.webjudicial.auditoria.service.ValoresAuditoria;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class DemandadoService {
    private final DemandadoRepository repository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;
    private final AuditoriaService auditoria;
    private final ObjectProvider<LegacyPreparacionService> cartera;

    public DemandadoService(DemandadoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                            AuditoriaService auditoria) {
        this(repository,acceso,relaciones,auditoria,null);
    }

    @Autowired
    public DemandadoService(DemandadoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                            AuditoriaService auditoria,
                            ObjectProvider<LegacyPreparacionService> cartera) {
        this.cartera=cartera;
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
        return toDto(persistirAlta(dto, autorizarAlta(dto.casoId(), alcance)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<DemandadoDto> crearParaCaso(Integer casoId, List<DemandadoDto> datos) {
        var alcance = acceso.escritura();
        if (datos.stream().anyMatch(dto -> dto == null || !Objects.equals(casoId, dto.casoId())))
            throw AccesoExpedientes.denegado();
        var autorizado = autorizarAlta(casoId, alcance);
        var altas = datos.stream().map(dto -> persistirAlta(dto, autorizado)).toList();
        repository.flush();
        relaciones.caso(casoId, acceso.escritura());
        return altas.stream().map(this::toDto).toList();
    }

    private Alcance autorizarAlta(Integer casoId, Alcance alcance) {
        relaciones.caso(casoId, alcance);
        relaciones.protegerCasos(casoId);
        alcance = acceso.escritura();
        relaciones.caso(casoId, alcance);
        return alcance;
    }

    private Demandado persistirAlta(DemandadoDto dto, Alcance alcance) {
        LegacyCartera.Origen procedencia = null;
        if (dto.procedenciaCartera() != null) {
            var servicio = cartera == null ? null : cartera.getIfAvailable();
            if (servicio == null) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La procedencia no está disponible; realice una nueva consulta de cartera");
            int sucursal = relaciones.caso(dto.casoId(), alcance).getSucursal().getId();
            procedencia = servicio.protegerProcedencia(dto.procedenciaCartera(), sucursal);
            if (dto.referenciaOrigen() != null && !dto.referenciaOrigen().equals(procedencia.codOpera()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La referencia de origen debe conservar cod_opera");
        }
        Demandado demandado = new Demandado(dto.casoId(), dto.nombre());
        copiar(dto, demandado, true);
        if (procedencia != null) {
            demandado.setOrigenDatos("CARTERA");
            demandado.setReferenciaOrigen(procedencia.codOpera());
        }
        repository.save(demandado);
        var nuevos = valores(demandado);
        if (procedencia != null) {
            var sugeridos=procedencia.importesSugeridos();
            nuevos.put("procedenciaCartera", Map.ofEntries(
                Map.entry("versionAsignacion",sugeridos.version()),
                Map.entry("importesSugeridos",sugeridos.valores()),
                Map.entry("importesGuardados",Map.of("capital",demandado.getCapital(),
                        "gastosAdministrativos",demandado.getGastosAdministrativos(),"mora",demandado.getMora())),
                Map.entry("diferencias",sugeridos.diferencias(demandado.getCapital(),demandado.getGastosAdministrativos(),demandado.getMora())),
                Map.entry("sucursalId",procedencia.sucursalId()),Map.entry("versionPublicacion",procedencia.versionPublicacion()),
                Map.entry("loteId",procedencia.loteId().toString()),Map.entry("analisisId",procedencia.analisisId()),
                Map.entry("filaExcel",procedencia.filaExcel()),Map.entry("codOpera",procedencia.codOpera()),
                Map.entry("nombreOriginal",procedencia.nombreOriginal()),
                Map.entry("nombreCorregido",!Objects.equals(procedencia.nombreOriginal(),demandado.getNombre()))));
        }
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "demandados", demandado.getId(),
                null, nuevos, null));
        return demandado;
    }

    @Transactional
    public DemandadoDto actualizar(Integer id, DemandadoDto dto) {
        var alcance = acceso.escritura();
        if (dto.procedenciaCartera() != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La procedencia de cartera solo se admite en el alta");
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
        var anterior = valores(demandado);
        copiar(dto, demandado, false);
        var nuevo = valores(demandado);
        if (!ValoresAuditoria.iguales(anterior, nuevo)) {
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), cambio ? "CAMBIO_CASO" : "MODIFICAR", "demandados", id,
                    anterior, nuevo, null));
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

    private void copiar(DemandadoDto dto, Demandado demandado, boolean nuevo) {
        // Validar y calcular antes de mutar la entidad administrada.
        BigDecimal capital = base(dto.capital(), demandado.getCapital(), nuevo);
        BigDecimal administrativos = base(dto.gastosAdministrativos(), demandado.getGastosAdministrativos(), nuevo);
        BigDecimal mora = base(dto.mora(), demandado.getMora(), nuevo);
        BigDecimal cobranza = nuevo ? CalculoFinanciero.GASTOS_COBRANZA_ALTA_MANUAL : demandado.getGastosCobranza();
        BigDecimal edictos = base(dto.edictos(), demandado.getEdictos(), nuevo);
        BigDecimal costas = dto.costasProcesales() == null
                ? (nuevo ? null : demandado.getCostasProcesales())
                : CalculoFinanciero.base(dto.costasProcesales());
        boolean recalcular = nuevo || distinto(capital, demandado.getCapital())
                || distinto(administrativos, demandado.getGastosAdministrativos())
                || distinto(mora, demandado.getMora())
                || distinto(edictos, demandado.getEdictos())
                || !ValoresAuditoria.iguales(java.util.Collections.singletonMap("costas", costas),
                        java.util.Collections.singletonMap("costas", demandado.getCostasProcesales()));
        if (!nuevo && recalcular && costas == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Las costas históricas son desconocidas; indique su valor antes de recalcular");
        var calculado = recalcular ? CalculoFinanciero.calcular(capital, administrativos, mora, cobranza, edictos, costas) : null;
        demandado.setCasoId(dto.casoId());
        demandado.setNombre(dto.nombre());
        if (recalcular) demandado.setMontoDemanda(calculado.totalCobrar());
        demandado.setCapital(capital);
        demandado.setGastosAdministrativos(administrativos);
        demandado.setMora(mora);
        demandado.setEdictos(edictos);
        if (recalcular) {
            demandado.setSaldoSistema(calculado.saldoSistema());
            demandado.setCostasProcesales(calculado.costasProcesales());
        }
        if (nuevo) {
            demandado.setGastosCobranza(cobranza);
            demandado.setOrigenDatos("MANUAL");
            demandado.setReferenciaOrigen(dto.referenciaOrigen());
        }
    }

    private BigDecimal base(BigDecimal entrada, BigDecimal anterior, boolean nuevo) {
        if (!nuevo && entrada == null && anterior == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Hay una base financiera histórica desconocida; indique su valor explícitamente");
        return CalculoFinanciero.base(!nuevo && entrada == null ? anterior : entrada);
    }

    private boolean distinto(BigDecimal valor, BigDecimal anterior) {
        return anterior == null || valor.compareTo(anterior) != 0;
    }

    private Map<String, Object> valores(Demandado d) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("casoId", d.getCasoId());
        v.put("nombre", d.getNombre());
        v.put("montoDemanda", d.getMontoDemanda());
        v.put("capital", d.getCapital());
        v.put("gastosAdministrativos", d.getGastosAdministrativos());
        v.put("mora", d.getMora());
        v.put("saldoSistema", d.getSaldoSistema());
        v.put("gastosCobranza", d.getGastosCobranza());
        v.put("costasProcesales", d.getCostasProcesales());
        v.put("edictos", d.getEdictos());
        v.put("origenDatos", d.getOrigenDatos());
        v.put("referenciaOrigen", d.getReferenciaOrigen());
        return v;
    }

    private DemandadoDto toDto(Demandado d) {
        return new DemandadoDto(d.getId(), d.getCasoId(), d.getNombre(), d.getMontoDemanda(),
                d.getCapital(), d.getGastosAdministrativos(), d.getMora(), d.getSaldoSistema(),
                d.getGastosCobranza(), d.getCostasProcesales(), d.getEdictos(),
                d.getOrigenDatos(), d.getReferenciaOrigen(), d.getVersion());
    }
}
