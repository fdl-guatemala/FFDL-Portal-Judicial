package com.ffdl.webjudicial.actuaciones.service;

import static com.ffdl.webjudicial.consultas.PaginacionSql.*;

import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.consultas.PaginacionSql.Pagina;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ListadoActuaciones {
    private static final String CASO = "c.id as expediente, c.sucursal_id, c.correlativo, c.no_expediente";
    private static final String DEMANDADO = "d.id as persona, d.caso_id as persona_caso, d.nombre";
    private static final int REFERENCIAS_POR_PAGINA = 50;
    private static final Pattern MARCAS = Pattern.compile("[\u0300-\u036f]+");
    private final AccesoExpedientes acceso;
    private final NamedParameterJdbcTemplate jdbc;

    public ListadoActuaciones(AccesoExpedientes acceso, NamedParameterJdbcTemplate jdbc) {
        this.acceso = acceso;
        this.jdbc = jdbc;
    }

    public record Filtro(String q, Integer casoId, Integer demandadoId, String alcance,
                         LocalDate desde, LocalDate hasta, String orden, int pagina, int tamano) {}
    public record CasoReferencia(int id, int sucursalId, int correlativo, String noExpediente) {}
    public record DemandadoReferencia(int id, int casoId, String nombre) {}
    public record Fila(ActuacionDto actuacion, CasoReferencia caso, DemandadoReferencia demandado) {}
    public record Referencias<T>(Pagina<T> resultados, T seleccionada) {}

    public Pagina<Fila> listar(Filtro f) {
        var actor = acceso.lectura();
        String q = f.q().strip();
        validar(f.pagina(), f.tamano(), q);
        positivo(f.casoId());
        positivo(f.demandadoId());
        if (f.desde() != null && f.hasta() != null && f.desde().isAfter(f.hasta()))
            throw invalido("Revise el intervalo de fechas");
        String orden = switch (f.orden()) {
            case "fecha-asc" -> "a.fecha asc, a.id asc";
            case "fecha-desc" -> "a.fecha desc, a.id desc";
            default -> throw invalido("Orden de actuaciones inválido");
        };
        var p = new MapSqlParameterSource();
        String visible = """
                 from actuaciones a join casos c on c.id=a.caso_id
                 left join demandados d on d.id=a.demandado_id and d.caso_id=c.id
                 where (a.demandado_id is null or d.id is not null) and
                """ + sucursal(actor, p);
        var desde = new StringBuilder(visible);
        agregar(desde, p, "c.id = :caso", "caso", f.casoId());
        agregar(desde, p, "d.id = :demandado", "demandado", f.demandadoId());
        agregar(desde, p, "a.fecha >= :desde", "desde", f.desde());
        agregar(desde, p, "a.fecha <= :hasta", "hasta", f.hasta());
        desde.append(switch (f.alcance()) {
            case "" -> "";
            case "general" -> " and a.demandado_id is null";
            case "individual" -> " and a.demandado_id is not null";
            default -> throw invalido("Vínculo de actuaciones inválido");
        });
        if (!q.isEmpty()) {
            p.addValue("q", sinAcentos(q));
            desde.append(" and ").append(buscar("concat(coalesce(a.descripcion,''), ' ', c.correlativo, ' ', "
                    + "coalesce(c.no_expediente,''), ' ', c.sucursal_id, ' ', coalesce(d.nombre,''))"));
        }
        return leer(jdbc, desde.toString(), visible,
                "select a.id, a.demandado_id, a.fecha, a.descripcion, a.usuario_id, a.version, " + CASO + ", " + DEMANDADO,
                orden, p, f.pagina(), f.tamano(), (r, i) -> fila(r));
    }

    public Referencias<CasoReferencia> expedientes(String q, int pagina, Integer elegida) {
        var p = new MapSqlParameterSource();
        String visible = " from casos c join sucursales s on s.id=c.sucursal_id where " + sucursal(acceso.lectura(), p);
        return referencias(q, pagina, elegida, p, visible, "select " + CASO,
                "concat_ws(' ', 'Sucursal', c.sucursal_id, s.codigo, s.nombre, c.correlativo, c.no_expediente)",
                "c.id", (r, i) -> caso(r));
    }

    public Referencias<DemandadoReferencia> demandados(String q, int pagina, Integer elegida, Integer casoId) {
        var p = new MapSqlParameterSource();
        positivo(casoId);
        var visible = new StringBuilder(" from demandados d join casos c on c.id=d.caso_id where ")
                .append(sucursal(acceso.lectura(), p));
        agregar(visible, p, "c.id = :caso", "caso", casoId);
        return referencias(q, pagina, elegida, p, visible.toString(), "select " + DEMANDADO,
                "concat_ws(' ', d.nombre, 'ID', d.id)", "d.id", (r, i) -> demandado(r));
    }

    private <T> Referencias<T> referencias(String texto, int pagina, Integer elegida, MapSqlParameterSource p,
                                           String visible, String seleccion, String textoSql, String id, RowMapper<T> mapper) {
        String q = texto.strip();
        validar(pagina, REFERENCIAS_POR_PAGINA, q);
        positivo(elegida);
        String desde = visible;
        if (!q.isEmpty()) {
            p.addValue("q", sinAcentos(q));
            desde += " and " + buscar(textoSql);
        }
        var resultados = leer(jdbc, desde, visible, seleccion, id, p, pagina, REFERENCIAS_POR_PAGINA, mapper);
        var elegidaVisible = elegida == null ? null : jdbc.query(seleccion + visible + " and " + id + " = :elegida",
                p.addValue("elegida", elegida), mapper).stream().findFirst().orElse(null);
        return new Referencias<>(resultados, elegidaVisible);
    }

    private static String buscar(String textoSql) {
        return contiene("regexp_replace(normalize(" + textoSql + ", NFD), U&'[\\0300-\\036f]+', '', 'g')", "q");
    }

    private static String sinAcentos(String texto) {
        return MARCAS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("");
    }

    private static Fila fila(ResultSet r) throws SQLException {
        var caso = caso(r);
        var actuacion = new ActuacionDto(r.getInt("id"), caso.id(), r.getObject("demandado_id", Integer.class),
                r.getObject("fecha", LocalDate.class), r.getString("descripcion"),
                r.getObject("usuario_id", Integer.class), r.getObject("version", Long.class));
        return new Fila(actuacion, caso, actuacion.demandadoId() == null ? null : demandado(r));
    }

    private static CasoReferencia caso(ResultSet r) throws SQLException {
        return new CasoReferencia(r.getInt("expediente"), r.getInt("sucursal_id"), r.getInt("correlativo"),
                r.getString("no_expediente"));
    }

    private static DemandadoReferencia demandado(ResultSet r) throws SQLException {
        return new DemandadoReferencia(r.getInt("persona"), r.getInt("persona_caso"), r.getString("nombre"));
    }

    private static void positivo(Integer id) {
        if (id != null && id < 1) throw invalido("El filtro de expediente o demandado no es válido");
    }

}
