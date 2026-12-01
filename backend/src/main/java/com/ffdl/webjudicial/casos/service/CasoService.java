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
import java.util.HashMap;
import java.math.RoundingMode;
import com.ffdl.webjudicial.casos.repository.CasoResumenProjection;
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
    private final com.ffdl.webjudicial.juzgados.repository.JuzgadoRepository juzgados;
    private final com.ffdl.webjudicial.correlativos.service.CorrelativoService correlativos;

    public CasoService(CasoRepository repository, SucursalRepository sucursalRepository,
                       TipoGarantiaRepository tipoGarantiaRepository,
                       OficialRepository oficialRepository, TipoJuicioRepository tipoJuicioRepository,
                       EstadoRepository estadoRepository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                       AuditoriaService auditoria, GrupoRepository grupos,
                       com.ffdl.webjudicial.juzgados.repository.JuzgadoRepository juzgados,
                       com.ffdl.webjudicial.correlativos.service.CorrelativoService correlativos) {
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
        this.juzgados = juzgados;
        this.correlativos = correlativos;
    }

    public List<CasoDto> listar() {
        var alcance = acceso.lectura();
        Map<Integer, CasoResumenProjection> resumen = new HashMap<>();
        repository.resumenVisibles(alcance.global(), alcance.sucursalId())
                .forEach(item -> resumen.put(item.getCasoId(), item));
        return repository.listarVisibles(alcance.global(), alcance.sucursalId()).stream()
                .map(caso -> {
                    var item = resumen.get(caso.getId());
                    return toDto(caso).conResumen(
                            item == null || item.getTotalACobrar() == null
                                    ? null
                                    : item.getTotalACobrar().setScale(2, RoundingMode.HALF_UP),
                            item == null ? null : item.getUltimaGestion());
                })
                .toList();
    }

    public CasoDto obtener(Integer id) { return toDto(relaciones.caso(id, acceso.lectura())); }

    @Transactional
    public CasoDto crear(CasoDto dto) {
        return crearInterno(dto, null, null, java.util.Set.of());
    }

    @Transactional
    public CasoDto crear(CasoDto dto, java.util.Set<String> presentes) {
        return crearInterno(dto, null, null, presentes);
    }

    @Transactional
    public CasoDto crearConGrupoNuevo(CasoDto dto, GrupoNuevoDto grupo) {
        return crearConGrupoNuevo(dto,grupo,java.util.Set.of());
    }

    @Transactional
    public CasoDto crearConGrupoNuevo(CasoDto dto, GrupoNuevoDto grupo, java.util.Set<String> presentes) {
        acceso.creacionGrupo();
        if (dto.grupoId() != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se admite un grupo existente");
        return crearInterno(dto, grupo, null, presentes);
    }

    @Transactional
    public CasoDto crearConGrupoExistente(CasoDto dto, Integer grupoId) {
        return crearConGrupoExistente(dto,grupoId,java.util.Set.of());
    }

    @Transactional
    public CasoDto crearConGrupoExistente(CasoDto dto, Integer grupoId, java.util.Set<String> presentes) {
        if (dto.grupoId() != null || grupoId == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Grupo existente invalido");
        var alcance = acceso.escritura();
        Grupo grupo = relaciones.grupo(grupoId, alcance);
        return crearInterno(dto, null, grupo, presentes);
    }

    private CasoDto crearInterno(CasoDto dto, GrupoNuevoDto nuevoGrupo, Grupo grupoExistente, java.util.Set<String> presentes) {
        var alcance = acceso.escritura();
        Integer sucursalId = sucursalDestino(dto.sucursalId(), alcance);
        Integer grupoId = grupoExistente == null ? dto.grupoId() : grupoExistente.getId();
        relaciones.grupo(grupoId, alcance);
        relaciones.protegerGrupos(grupoId);
        alcance = acceso.escritura();
        sucursalId = sucursalDestino(dto.sucursalId(), alcance);
        grupoExistente = grupoId == null ? null : relaciones.grupo(grupoId, alcance);
        int numero = correlativos.asignar(sucursalId);
        validarUnicos(dto, null, sucursalId, numero, grupoId);
        Caso caso = new Caso(
                buscarRelacion(sucursalRepository, sucursalId, "Sucursal"),
                numero, dto.fechaTrasladoJuridico());
        copiar(dto, caso, alcance, sucursalId);
        if(presentes.contains("cancelado"))caso.setCancelado(dto.cancelado());
        if(presentes.contains("transaccion"))caso.setTransaccion(dto.transaccion());
        if (nuevoGrupo != null) caso.setGrupo(crearGrupoNuevo(nuevoGrupo));
        else if (grupoExistente != null) caso.setGrupo(grupoExistente);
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
        Map<String, Object> valoresGrupo = new LinkedHashMap<>();
        valoresGrupo.put("codigo", grupo.getCodigo());
        valoresGrupo.put("nombre", grupo.getNombre());
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "grupos", grupo.getId(), null,
                valoresGrupo, null));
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
        acceso.escritura(); // Autorizar antes de inspeccionar incluso un payload interno nulo.
        var presentes=new java.util.HashSet<String>();
        if(dto.cancelado()!=null)presentes.add("cancelado");
        if(dto.transaccion()!=null)presentes.add("transaccion");
        presentes.add("estadoId"); // Compatibilidad con llamadores internos anteriores.
        presentes.add("grupoId");
        return actualizar(id,dto,presentes);
    }

    @Transactional
    public CasoDto actualizar(Integer id, CasoDto dto, java.util.Set<String> presentes) {
        var alcance = acceso.escritura();
        Caso caso = relaciones.caso(id, alcance);
        relaciones.protegerCasos(id);
        alcance = acceso.escritura();
        caso = relaciones.caso(id, alcance);
        Integer sucursalId = sucursalDestino(alcance.admin() && dto.sucursalId() == null
                ? caso.getSucursal().getId() : dto.sucursalId(), alcance);
        Integer origenId = caso.getSucursal().getId();
        Integer grupoActual = caso.getGrupo() == null ? null : caso.getGrupo().getId();
        Integer grupoSolicitado = dto.grupo() == null && dto.grupoId() == null && !presentes.contains("grupoId")
                ? grupoActual : dto.grupoId();
        if (dto.correlativo() != null && !Objects.equals(caso.getCorrelativo(), dto.correlativo()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El correlativo de un expediente existente no se modifica");
        boolean traslado = !Objects.equals(origenId, sucursalId);
        if (traslado) {
            alcance.exigirAdmin();
            var actual = toDto(caso);
            if (dto.correlativo() != null && !Objects.equals(actual.correlativo(), dto.correlativo())
                    || !Objects.equals(actual.noExpediente(), dto.noExpediente())
                    || !Objects.equals(actual.juzgadoId(), dto.juzgadoId())
                    || (dto.noProceso() != null && !Objects.equals(actual.noProceso(),
                            dto.noProceso().isBlank() ? null : dto.noProceso()))
                    || !Objects.equals(actual.grupoId(), grupoSolicitado)
                    || !Objects.equals(actual.tipoGarantiaId(), dto.tipoGarantiaId())
                    || !Objects.equals(actual.oficialId(), dto.oficialId())
                    || !Objects.equals(actual.tipoJuicioId(), dto.tipoJuicioId())
                    || (presentes.contains("estadoId") && !Objects.equals(actual.estadoId(), dto.estadoId()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El traslado debe conservar correlativo, expediente judicial y relaciones");
            }
        }
        if (dto.grupoId() != null && dto.grupo() != null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccione un solo tipo de grupo");
        boolean cambiaVinculo = dto.grupo() != null ? grupoActual != null : !Objects.equals(grupoActual, grupoSolicitado);
        if (cambiaVinculo) alcance.exigirAdmin();
        Grupo grupoDestino = grupoSolicitado == null ? null : relaciones.grupo(grupoSolicitado, alcance);
        relaciones.protegerGrupos(grupoActual, grupoSolicitado);
        Versiones.exigir(dto.version(), caso.getVersion());
        if (traslado) correlativos.reservarTraslado(origenId, sucursalId, caso.getCorrelativo());
        validarUnicos(dto, id, sucursalId, caso.getCorrelativo(), grupoSolicitado);
        Map<String, Object> anterior = valores(caso);
        var canceladoAnterior=caso.isCancelado();
        var transaccionAnterior=caso.isTransaccion();
        var estadoAnterior=caso.getEstado();
        copiar(dto, caso, alcance, sucursalId);
        caso.setCancelado(presentes.contains("cancelado")?dto.cancelado():canceladoAnterior);
        caso.setTransaccion(presentes.contains("transaccion")?dto.transaccion():transaccionAnterior);
        if(!presentes.contains("estadoId"))caso.setEstado(estadoAnterior);
        if (dto.grupo() != null) {
            acceso.creacionGrupo();
            grupoDestino = crearGrupoNuevo(dto.grupo());
        }
        caso.setGrupo(grupoDestino);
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
        valores.put("fechaTrasladoJuridico", dto.fechaTrasladoJuridico() == null
                ? null : dto.fechaTrasladoJuridico().toString());
        valores.put("juzgado", dto.juzgado());
        valores.put("juzgadoId", dto.juzgadoId());
        valores.put("noProceso", dto.noProceso());
        valores.put("transaccion", dto.transaccion());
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

        caso.setGrupo(relaciones.grupo(dto.grupoId(), alcance));
        caso.setNoAsistenciaFinanciera(dto.noAsistenciaFinanciera());
        caso.setTipoGarantia(buscarRelacionOpcional(tipoGarantiaRepository, dto.tipoGarantiaId(), "Tipo de garantia"));
        caso.setFechaTrasladoJuridico(dto.fechaTrasladoJuridico());
        caso.setJuzgadoCatalogo(buscarRelacionOpcional(juzgados, dto.juzgadoId(), "Juzgado"));
        // El texto histórico no se sobrescribe al seleccionar o cambiar el catálogo.
        if (dto.noProceso() != null) caso.setNoProceso(dto.noProceso().isBlank() ? null : dto.noProceso());
        if (dto.transaccion() != null) caso.setTransaccion(dto.transaccion());
        caso.setNoExpediente(dto.noExpediente());
        caso.setOficial(buscarRelacionOpcional(oficialRepository, dto.oficialId(), "Oficial"));
        caso.setTipoJuicio(buscarRelacionOpcional(tipoJuicioRepository, dto.tipoJuicioId(), "Tipo de juicio"));
        caso.setEstado(buscarRelacionOpcional(estadoRepository, dto.estadoId(), "Estado"));
        caso.setFechaPresentacionDemanda(dto.fechaPresentacionDemanda());
        if (dto.demandaPresentada() != null) caso.setDemandaPresentada(dto.demandaPresentada());
        if (dto.conLugar() != null) caso.setConLugar(dto.conLugar());
        if (dto.oficiosEntregadosJuzgado() != null) caso.setOficiosEntregadosJuzgado(dto.oficiosEntregadosJuzgado());
        if (dto.oficiosBancosPresentados() != null) caso.setOficiosBancosPresentados(dto.oficiosBancosPresentados());
        if (dto.oficioSalarioPresentado() != null) caso.setOficioSalarioPresentado(dto.oficioSalarioPresentado());
        if (dto.cancelado() != null) caso.setCancelado(dto.cancelado());
        if (dto.desistido() != null) caso.setDesistido(dto.desistido());
        if (dto.archivado() != null) caso.setArchivado(dto.archivado());
    }

    private void validarUnicos(CasoDto dto, Integer id, Integer sucursalId, Integer correlativo,
                               Integer grupoId) {
        boolean correlativoExiste = id == null
                ? repository.existsBySucursalIdAndCorrelativo(sucursalId, correlativo)
                : repository.existsBySucursalIdAndCorrelativoAndIdNot(sucursalId, correlativo, id);
        if (correlativoExiste) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe un caso con ese correlativo en la sucursal");
        }
        if (grupoId != null) {
            boolean grupoExiste = id == null
                    ? repository.existsByGrupoId(grupoId)
                    : repository.existsByGrupoIdAndIdNot(grupoId, id);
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

    static CasoDto toDto(Caso c) {
        return new CasoDto(c.getId(), c.getSucursal().getId(), c.getCorrelativo(),
                c.getGrupo() == null ? null : c.getGrupo().getId(), c.getNoAsistenciaFinanciera(),
                c.getTipoGarantia() == null ? null : c.getTipoGarantia().getId(), c.getFechaTrasladoJuridico(),
                c.getJuzgado(), c.getNoExpediente(), c.getOficial() == null ? null : c.getOficial().getId(),
                c.getTipoJuicio() == null ? null : c.getTipoJuicio().getId(),
                c.getEstado() == null ? null : c.getEstado().getId(), c.getFechaPresentacionDemanda(),
                c.isDemandaPresentada(), c.isConLugar(), c.isOficiosEntregadosJuzgado(),
                c.isOficiosBancosPresentados(), c.isOficioSalarioPresentado(), c.isCancelado(),
                c.isDesistido(), c.isArchivado(), c.getActualizadoEn(), c.getVersion(),
                c.getJuzgadoCatalogo() == null ? null : c.getJuzgadoCatalogo().getId(),
                c.getNoProceso(), c.isTransaccion(), null, null, null);
    }
}
