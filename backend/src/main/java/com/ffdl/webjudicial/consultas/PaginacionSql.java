package com.ffdl.webjudicial.consultas;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

public final class PaginacionSql {
    public static final int TEXTO_MAXIMO = 255;
    private PaginacionSql() {}

    public record Pagina<T>(List<T> filas, long total, int pagina, boolean hayRegistros) {}

    public static String limitar(String sql, MapSqlParameterSource parametros, int tamano, long desplazamiento) {
        parametros.addValue("limite", tamano).addValue("desplazamiento", desplazamiento);
        return sql + " limit :limite offset :desplazamiento";
    }

    public static String contiene(String expresion, String parametro) {
        return "strpos(lower(" + expresion + "), lower(:" + parametro + ")) > 0";
    }

    public static String sucursal(Alcance alcance, MapSqlParameterSource parametros) {
        if (alcance.global()) return "true";
        parametros.addValue("sucursalEfectiva", alcance.sucursalId());
        return "c.sucursal_id = :sucursalEfectiva";
    }

    public static void validar(int pagina, int tamano, String texto) {
        if (pagina < 1 || tamano < 1 || tamano > 50 || !textoAcotado(texto, TEXTO_MAXIMO))
            throw invalido("Paginación o búsqueda inválida");
    }

    public static boolean textoAcotado(String texto, int maximo) {
        return texto.length() <= maximo && texto.indexOf(0) < 0;
    }

    public static ResponseStatusException invalido(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }

    public static void agregar(StringBuilder sql, MapSqlParameterSource params, String condicion, String clave, Object valor) {
        if (valor != null) {
            sql.append(" and ").append(condicion);
            params.addValue(clave, valor);
        }
    }

    public static <T> Pagina<T> leer(NamedParameterJdbcTemplate jdbc, String desde, String visible,
                                     String seleccion, String orden, MapSqlParameterSource params,
                                     int solicitada, int tamano, RowMapper<T> mapper) {
        long total = jdbc.queryForObject("select count(*)" + desde, params, Long.class);
        if (total == 0) {
            boolean hayRegistros = !desde.equals(visible) && Boolean.TRUE.equals(jdbc.queryForObject(
                    "select exists(select 1" + visible + ")", params, Boolean.class));
            return new Pagina<>(List.of(), 0, 1, hayRegistros);
        }
        int pagina = (int) Math.min(solicitada, Math.ceilDiv(total, tamano));
        var filas = jdbc.query(limitar(seleccion + desde + " order by " + orden,
                params, tamano, (long) (pagina - 1) * tamano), params, mapper);
        return new Pagina<>(filas, total, pagina, true);
    }
}
