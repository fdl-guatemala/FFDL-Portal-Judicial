package com.ffdl.webjudicial.casos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.dto.GrupoNuevoDto;
import com.ffdl.webjudicial.casos.dto.VincularGrupoDto;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.grupos.repository.GrupoRepository;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.estados.repository.EstadoRepository;
import com.ffdl.webjudicial.oficiales.repository.OficialRepository;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.tiposgarantia.repository.TipoGarantiaRepository;
import com.ffdl.webjudicial.tiposjuicio.repository.TipoJuicioRepository;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.LinkedHashMap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class CasoService {
    private final CasoRepository repository;
    private final SucursalRepository sucursalRepository;
    private final TipoGarantiaRepository tipoGarantiaRepository;
    private final OficialRepository oficialRepository;
    private final TipoJuicioRepository tipoJuicioRepository;
    private final EstadoRepository estadoRepository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;
    private final AuditoriaService auditoria;
    private final GrupoRepository grupos;

    public CasoService(CasoRepository repository, SucursalRepository sucursalRepository,
                       TipoGarantiaRepository tipoGarantiaRepository,
                       OficialRepository oficialRepository, TipoJuicioRepository tipoJuicioRepository,
                       EstadoRepository estadoRepository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                       AuditoriaService auditoria, GrupoRepository grupos) {
        this.repository = repository;
        this.sucursalRepository = sucursalRepository;
        this.tipoGarantiaRepository = tipoGarantiaRepository;
        this.oficialRepository = oficialRepository;
        this.tipoJuicioRepository = tipoJuicioRepository;
        this.estadoRepository = estadoRepository;
        this.acceso = acceso;
        this.relaciones = relaciones;
        this.auditoria = auditoria;
        this.grupos = grupos;
    }

    public List<CasoDto> listar() {
        var alcance = acceso.lectura();
        return repository.listarVisibles(alcance.global(), alcance.sucursalId()).stream().map(this::toDto).toList();
    }

    public CasoDto obtener(Integer id) { return toDto(relaciones.caso(id, acceso.lectura())); }

    @Transactional
    public CasoDto crear(CasoDto dto) {
        return crearInterno(dto, null);
    }

    @Transactional
    public CasoDto crearConGrupoNuevo(CasoDto dto, GrupoNuevoDto grupo) {
        acceso.creacionGrupo();
        if (dto.grupoId() != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se admite un grupo existente");
        return crearInterno(dto, grupo);
    }

    private CasoDto crearInterno(CasoDto dto, GrupoNuevoDto nuevoGrupo) {
        var alcance = acceso.escritura();
        Integer sucursalId = sucursalDestino(dto.sucursalId(), alcance);
        relaciones.grupo(dto.grupoId(), alcance);
        relaciones.protegerGrupos(dto.grupoId());
        alcance = acceso.escritura();
        sucursalId = sucursalDestino(dto.sucursalId(), alcance);
        relaciones.grupo(dto.grupoId(), alcance);
        validarUnicos(dto, null, sucursalId);
        Caso caso = new Caso(
                buscarRelacion(sucursalRepository, sucursalId, "Sucursal"),
                dto.correlativo(), dto.fechaTrasladoJuridico());
        copiar(dto, caso, alcance, sucursalId);
        if (nuevoGrupo != null) caso.setGrupo(crearGrupoNuevo(nuevoGrupo));
        repository.save(caso);
        registrar(alcance, "CREAR", caso, null);
        if (nuevoGrupo != null) auditarVinculacion(caso, acceso.creacionGrupo());
        return toDto(caso);
    }

    @Transactional
    public CasoDto vincularGrupoNuevo(Integer id, VincularGrupoDto dto) {
        var alcance = acceso.creacionGrupo();
        relaciones.caso(id, alcance);
        relaciones.protegerCasos(id);
        alcance = acceso.creacionGrupo();
        Caso caso = relaciones.caso(id, alcance);
        Versiones.exigir(dto.versionCaso(), caso.getVersion());
        if (caso.getGrupo() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "El caso ya tiene grupo");
        caso.setGrupo(crearGrupoNuevo(dto.grupo()));
        repository.saveAndFlush(caso);
        auditarVinculacion(caso, alcance);
        return toDto(caso);
    }

    private Grupo crearGrupoNuevo(GrupoNuevoDto dto) {
        var alcance = acceso.creacionGrupo();
        grupos.validarCodigo(dto.codigo(), null);
        Grupo grupo = grupos.saveAndFlush(new Grupo(dto.codigo(), dto.nombre()));
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "grupos", grupo.getId(), null,
                Map.of("codigo", grupo.getCodigo(), "nombre", grupo.getNombre()), null));
        return grupo;
    }

    private void auditarVinculacion(Caso caso, Alcance alcance) {
        Map<String, Object> anterior = new LinkedHashMap<>();
        anterior.put("grupoId", null);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "VINCULAR_GRUPO", "casos", caso.getId(),
                anterior, Map.of("grupoId", caso.getGrupo().getId()), null));
    }

    @Transactional
    public CasoDto actualizar(Integer id, CasoDto dto) {
        var alcance = acceso.escritura();
        Caso caso = relaciones.caso(id, alcance);
        relaciones.protegerCasos(id);
        alcance = acceso.escritura();
        caso = relaciones.caso(id, alcance);
        Integer sucursalId = sucursalDestino(alcance.admin() && dto.sucursalId() == null
                ? caso.getSucursal().getId() : dto.sucursalId(), alcance);
        Integer origenId = caso.getSucursal().getId();
        boolean traslado = !Objects.equals(origenId, sucursalId);
        if (traslado) {
            alcance.exigirAdmin();
            var actual = toDto(caso);
            if (!Objects.equals(actual.correlativo(), dto.correlativo())
                    || !Objects.equals(actual.noExpediente(), dto.noExpediente())
                    || !Objects.equals(actual.grupoId(), dto.grupoId())
                    || !Objects.equals(actual.tipoGarantiaId(), dto.tipoGarantiaId())
                    || !Objects.equals(actual.oficialId(), dto.oficialId())
                    || !Objects.equals(actual.tipoJuicioId(), dto.tipoJuicioId())
                    || !Objects.equals(actual.estadoId(), dto.estadoId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El traslado debe conservar correlativo, expediente judicial y relaciones");
            }
        }
        Integer grupoActual = caso.getGrupo() == null ? null : caso.getGrupo().getId();
        if (!alcance.admin() && !Objects.equals(grupoActual, dto.grupoId())) throw AccesoExpedientes.denegado();
        relaciones.grupo(dto.grupoId(), alcance);
        relaciones.protegerGrupos(grupoActual, dto.grupoId());
        relaciones.grupo(dto.grupoId(), alcance);
        Versiones.exigir(dto.version(), caso.getVersion());
        validarUnicos(dto, id, sucursalId);
        Map<String, Object> anterior = valores(caso);
        copiar(dto, caso, alcance, sucursalId);
        if (traslado) {
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "TRASLADO", "casos", id,
                    anterior, valores(caso), null));
        } else if (!anterior.equals(valores(caso))) {
            registrar(alcance, "MODIFICAR", caso, anterior);
        }
        repository.saveAndFlush(caso);
        return toDto(caso);
    }

    private void registrar(Alcance alcance, String accion, Caso caso, Map<String, Object> anterior) {
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), accion, "casos", caso.getId(),
                anterior, valores(caso), null));
    }

    private Map<String, Object> valores(Caso caso) {
        CasoDto dto = toDto(caso);
        Map<String, Object> valores = new LinkedHashMap<>();
        valores.put("sucursalId", dto.sucursalId());
        valores.put("correlativo", dto.correlativo());
        valores.put("grupoId", dto.grupoId());
        valores.put("noAsistenciaFinanciera", dto.noAsistenciaFinanciera());
        valores.put("tipoGarantiaId", dto.tipoGarantiaId());
        valores.put("fechaTrasladoJuridico", dto.fechaTrasladoJuridico().toString());
        valores.put("juzgado", dto.juzgado());
        valores.put("noExpediente", dto.noExpediente());
        valores.put("oficialId", dto.oficialId());
        valores.put("tipoJuicioId", dto.tipoJuicioId());
        valores.put("estadoId", dto.estadoId());
        valores.put("fechaPresentacionDemanda", dto.fechaPresentacionDemanda() == null
                ? null : dto.fechaPresentacionDemanda().toString());
        valores.put("demandaPresentada", dto.demandaPresentada());
        valores.put("conLugar", dto.conLugar());
        valores.put("oficiosEntregadosJuzgado", dto.oficiosEntregadosJuzgado());
        valores.put("oficiosBancosPresentados", dto.oficiosBancosPresentados());
        valores.put("oficioSalarioPresentado", dto.oficioSalarioPresentado());
        valores.put("cancelado", dto.cancelado());
        valores.put("desistido", dto.desistido());
        valores.put("archivado", dto.archivado());
        return valores;
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Integer sucursalDestino(Integer solicitada, Alcance alcance) {
        if (!alcance.admin()) {
            if (solicitada != null && !Objects.equals(solicitada, alcance.sucursalId())) throw AccesoExpedientes.denegado();
            return alcance.sucursalId();
        }
        if (solicitada == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica la sucursal del caso");
        return solicitada;
    }

    private void copiar(CasoDto dto, Caso caso, Alcance alcance, Integer sucursalId) {
        caso.setSucursal(buscarRelacion(sucursalRepository, sucursalId, "Sucursal"));
        caso.setCorrelativo(dto.correlativo());
        caso.setGrupo(relaciones.grupo(dto.grupoId(), alcance));
        caso.setNoAsistenciaFinanciera(dto.noAsistenciaFinanciera());
        caso.setTipoGarantia(buscarRelacionOpcional(tipoGarantiaRepository, dto.tipoGarantiaId(), "Tipo de garantia"));
        caso.setFechaTrasladoJuridico(dto.fechaTrasladoJuridico());
        caso.setJuzgado(dto.juzgado());
        caso.setNoExpediente(dto.noExpediente());
        caso.setOficial(buscarRelacionOpcional(oficialRepository, dto.oficialId(), "Oficial"));
        caso.setTipoJuicio(buscarRelacionOpcional(tipoJuicioRepository, dto.tipoJuicioId(), "Tipo de juicio"));
        caso.setEstado(buscarRelacionOpcional(estadoRepository, dto.estadoId(), "Estado"));
        caso.setFechaPresentacionDemanda(dto.fechaPresentacionDemanda());
        caso.setDemandaPresentada(dto.demandaPresentada());
        caso.setConLugar(dto.conLugar());
        caso.setOficiosEntregadosJuzgado(dto.oficiosEntregadosJuzgado());
        caso.setOficiosBancosPresentados(dto.oficiosBancosPresentados());
        caso.setOficioSalarioPresentado(dto.oficioSalarioPresentado());
        caso.setCancelado(dto.cancelado());
        caso.setDesistido(dto.desistido());
        caso.setArchivado(dto.archivado());
    }

    private void validarUnicos(CasoDto dto, Integer id, Integer sucursalId) {
        boolean correlativoExiste = id == null
                ? repository.existsBySucursalIdAndCorrelativo(sucursalId, dto.correlativo())
                : repository.existsBySucursalIdAndCorrelativoAndIdNot(sucursalId, dto.correlativo(), id);
        if (correlativoExiste) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe un caso con ese correlativo en la sucursal");
        }
        if (dto.grupoId() != null) {
            boolean grupoExiste = id == null
                    ? repository.existsByGrupoId(dto.grupoId())
                    : repository.existsByGrupoIdAndIdNot(dto.grupoId(), id);
            if (grupoExiste) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "El grupo ya esta asignado a otro caso");
            }
        }
    }

    private <T> T buscarRelacion(JpaRepository<T, Integer> repository, Integer id, String nombre) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, nombre + " no encontrado"));
    }

    private <T> T buscarRelacionOpcional(JpaRepository<T, Integer> repository, Integer id, String nombre) {
        return id == null ? null : buscarRelacion(repository, id, nombre);
    }

    private CasoDto toDto(Caso c) {
        return new CasoDto(c.getId(), c.getSucursal().getId(), c.getCorrelativo(),
                c.getGrupo() == null ? null : c.getGrupo().getId(), c.getNoAsistenciaFinanciera(),
                c.getTipoGarantia() == null ? null : c.getTipoGarantia().getId(), c.getFechaTrasladoJuridico(),
                c.getJuzgado(), c.getNoExpediente(), c.getOficial() == null ? null : c.getOficial().getId(),
                c.getTipoJuicio() == null ? null : c.getTipoJuicio().getId(),
                c.getEstado() == null ? null : c.getEstado().getId(), c.getFechaPresentacionDemanda(),
                c.isDemandaPresentada(), c.isConLugar(), c.isOficiosEntregadosJuzgado(),
                c.isOficiosBancosPresentados(), c.isOficioSalarioPresentado(), c.isCancelado(),
                c.isDesistido(), c.isArchivado(), c.getActualizadoEn(), c.getVersion());
    }
}
