package com.ffdl.webjudicial.casos.service;

import static com.ffdl.webjudicial.consultas.PaginacionSql.*;
import static java.util.Map.entry;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.consultas.PaginacionSql.Pagina;
import com.ffdl.webjudicial.demandados.repository.TotalFinancieroSql;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ListadoExpedientes {
    private static final String NOMBRES = "(select string_agg(d.nombre, ', ' order by d.id) from demandados d where d.caso_id=c.id)";
    private static final String GRUPO = "case when g.id is not null then concat_ws(' · ', g.codigo, nullif(g.nombre,'')) end";
    private static final String JUZGADO = "case when c.juzgado_id is null then c.juzgado else " + etiqueta("j.nombre", "c.juzgado_id") + " end";
    private static final String ORIGEN = """
             from casos c
             join sucursales s on s.id=c.sucursal_id
             left join grupos g on g.id=c.grupo_id
             left join estados e on e.id=c.estado_id
             left join juzgados j on j.id=c.juzgado_id
             left join tipos_juicio tj on tj.id=c.tipo_juicio_id
             left join tipos_garantia tg on tg.id=c.tipo_garantia_id
             left join oficiales o on o.id=c.oficial_id
            """;
    private static final Map<String, String> ETIQUETAS = Map.of(
            "sucursalId", "s.nombre", "estadoId", etiqueta("e.nombre", "c.estado_id"),
            "grupoId", etiqueta(GRUPO, "c.grupo_id"), "juzgadoId", JUZGADO,
            "tipoGarantiaId", etiqueta("tg.nombre", "c.tipo_garantia_id"),
            "tipoJuicioId", etiqueta("tj.nombre", "c.tipo_juicio_id"),
            "oficialId", etiqueta("o.nombre", "c.oficial_id"));
    private static final Map<String, String> TEXTOS = Map.of(
            "demandados", NOMBRES, "noAsistenciaFinanciera", "c.no_asistencia_financiera",
            "noExpediente", "c.no_expediente", "noProceso", "c.no_proceso");
    private static final Map<String, String> CAMPOS = Map.ofEntries(
            entry("id","c.id"), entry("correlativo","c.correlativo"), entry("version","c.version"),
            entry("fechaTrasladoJuridico","c.fecha_traslado_juridico"), entry("actualizadoEn","c.actualizado_en"),
            entry("fechaPresentacionDemanda","c.fecha_presentacion_demanda"), entry("demandaPresentada","c.demanda_presentada"),
            entry("conLugar","c.con_lugar"), entry("cancelado","c.cancelado"), entry("transaccion","c.transaccion"),
            entry("oficiosEntregadosJuzgado","c.oficios_entregados_juzgado"),
            entry("oficiosBancosPresentados","c.oficios_bancos_presentados"),
            entry("oficioSalarioPresentado","c.oficio_salario_presentado"),
            entry("desistido","c.desistido"), entry("archivado","c.archivado"));
    private final AccesoExpedientes acceso;
    private final NamedParameterJdbcTemplate jdbc;
    private final CasoRepository casos;

    public ListadoExpedientes(AccesoExpedientes acceso, NamedParameterJdbcTemplate jdbc, CasoRepository casos) {
        this.acceso = acceso;
        this.jdbc = jdbc;
        this.casos = casos;
    }

    public record Filtro(String q, Integer sucursalId, String estado, Integer tipoJuicioId,
                         LocalDate desde, LocalDate hasta, String orden, boolean descendente, int pagina, int tamano) {}
    public record Fila(CasoDto caso, String demandados, String demandadosResumen,
                       Map<String, String> etiquetas, Boolean estadoFinal) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Pagina<Fila> listar(Filtro f) {
        var alcance = acceso.lectura();
        String q = f.q().strip();
        validar(f.pagina(), f.tamano(), q);
        if ((f.sucursalId() != null && f.sucursalId() < 1) || (f.tipoJuicioId() != null && f.tipoJuicioId() < 1)
                || (f.desde() != null && f.hasta() != null && f.desde().isAfter(f.hasta())))
            throw invalido("Filtros de expedientes inválidos");
        String orden = orden(f.orden()) + (f.descendente() ? " desc nulls last" : " asc nulls first")
                + (f.orden().equals("id") ? "" : ", c.id asc");
        var p = new MapSqlParameterSource();
        String visible = ORIGEN + " where " + sucursal(alcance, p);
        var filtrada = new StringBuilder(visible);
        agregar(filtrada, p, "c.sucursal_id = :sucursal", "sucursal", f.sucursalId());
        agregar(filtrada, p, "c.tipo_juicio_id = :juicio", "juicio", f.tipoJuicioId());
        agregar(filtrada, p, "c.fecha_traslado_juridico >= :desde", "desde", f.desde());
        agregar(filtrada, p, "c.fecha_traslado_juridico <= :hasta", "hasta", f.hasta());
        if ("unknown".equals(f.estado())) filtrada.append(" and c.estado_id is null");
        else if (!f.estado().isEmpty()) {
            try {
                int estado = Integer.parseInt(f.estado());
                if (estado < 1) throw invalido("Estado inválido");
                agregar(filtrada, p, "c.estado_id = :estado", "estado", estado);
            } catch (NumberFormatException error) {
                throw invalido("Estado inválido");
            }
        }
        if (!q.isEmpty()) {
            p.addValue("q", q);
            filtrada.append(" and (").append(contiene("cast(c.correlativo as text)", "q"))
                    .append(" or ").append(contiene("c.no_expediente", "q"))
                    .append(" or ").append(contiene("c.no_asistencia_financiera", "q"))
                    .append(" or exists (select 1 from demandados d where d.caso_id=c.id and ")
                    .append(contiene("d.nombre", "q")).append(")");
            if (q.contains(",")) filtrada.append(" or ").append(contiene(NOMBRES, "q"));
            filtrada.append(")");
        }
        var pagina = leer(jdbc, filtrada.toString(), visible, "select c.id", orden, p,
                f.pagina(), f.tamano(), (r, i) -> r.getInt(1));
        if (pagina.filas().isEmpty()) return new Pagina<>(List.of(), pagina.total(), pagina.pagina(), pagina.hayRegistros());
        var entidades = casos.findAllById(pagina.filas()).stream()
                .collect(Collectors.toMap(c -> c.getId(), CasoService::toDto));
        var metadatos = metadatos(pagina.filas());
        var filas = pagina.filas().stream().map(id -> metadatos.get(id).fila(entidades.get(id))).toList();
        return new Pagina<>(filas, pagina.total(), pagina.pagina(), pagina.hayRegistros());
    }

    private Map<Integer, Metadatos> metadatos(List<Integer> ids) {
        String etiquetas = ETIQUETAS.entrySet().stream()
                .map(campo -> campo.getValue() + " as \"" + campo.getKey() + "\"")
                .collect(Collectors.joining(", "));
        return jdbc.query("""
                select c.id, %s, e.es_final, personas.nombres, personas.primero, personas.cantidad,
                       %s as total,
                       (select max(a.fecha) from actuaciones a where a.caso_id=c.id) as ultima
                %s
                left join lateral (
                    select string_agg(d.nombre, ', ' order by d.id) nombres,
                           (array_agg(d.nombre order by d.id))[1] primero, count(*) cantidad
                    from demandados d where d.caso_id=c.id
                ) personas on true
                where c.id in (:ids)
                """.formatted(etiquetas, TotalFinancieroSql.EXPEDIENTE, ORIGEN),
                new MapSqlParameterSource("ids", ids), (r, i) -> leerMetadatos(r)).stream()
                .collect(Collectors.toMap(Metadatos::id, Function.identity()));
    }

    private static Metadatos leerMetadatos(ResultSet r) throws SQLException {
        var etiquetas = new LinkedHashMap<String, String>();
        for (String clave : ETIQUETAS.keySet()) etiquetas.put(clave, r.getString(clave));
        long cantidad = r.getLong("cantidad");
        String resumen = cantidad == 0 ? "" : r.getString("primero") + (cantidad > 1 ? " y " + (cantidad - 1) + " más" : "");
        return new Metadatos(r.getInt("id"), r.getString("nombres"), resumen, etiquetas,
                r.getObject("es_final", Boolean.class), r.getBigDecimal("total"), r.getObject("ultima", LocalDate.class));
    }

    private record Metadatos(int id, String nombres, String resumen, Map<String, String> etiquetas,
                             Boolean finalizado, BigDecimal total, LocalDate ultima) {
        Fila fila(CasoDto caso) {
            return new Fila(caso.conResumen(total == null ? null : total.setScale(2, RoundingMode.HALF_UP), ultima),
                    nombres == null ? "" : nombres, resumen, etiquetas, finalizado);
        }
    }

    private static String orden(String clave) {
        if (CAMPOS.containsKey(clave)) return CAMPOS.get(clave);
        String texto = ETIQUETAS.getOrDefault(clave, TEXTOS.get(clave));
        if (texto == null) throw invalido("Orden de expedientes inválido");
        // Los segmentos numéricos se ordenan por longitud y valor, igual que en los rótulos del listado.
        return """
                array(select case when parte[1] ~ '^[0-9]' then
                    lpad(length(ltrim(parte[1], '0'))::text, 6, '0') || ':' || ltrim(parte[1], '0')
                    else parte[1] end
                    from regexp_matches(coalesce(%s, ''), '[0-9]+|[^0-9]+', 'g')
                         with ordinality as trozos(parte, posicion)
                    order by posicion) collate "es-x-icu"
                """.formatted(texto).strip();
    }

    private static String etiqueta(String nombre, String id) {
        return "coalesce(" + nombre + ", 'ID ' || " + id + ")";
    }

}
