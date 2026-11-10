package com.ffdl.webjudicial.catalogos;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Comprobaciones dentro de la transacción del servicio; las FK siguen siendo obligatorias. */
@Component
public class CatalogoReferencias {
    private static final Map<String, String> COLUMNAS = Map.of(
            "tipos_juicio", "tipo_juicio_id", "tipos_garantia", "tipo_garantia_id",
            "oficiales", "oficial_id", "juzgados", "juzgado_id",
            "categorias_documento", "categoria_id");
    private final JdbcTemplate jdbc;

    public CatalogoReferencias(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void exigirSinReferencias(String tabla, Integer id, String nombre) {
        String columna = COLUMNAS.get(tabla);
        if (columna == null) throw new IllegalArgumentException("Catálogo no admitido");
        if (tabla.equals("juzgados")) {
            // Los textos históricos no tienen FK. Impedir escrituras concurrentes mientras se
            // comprueban y se elimina. No modificar casos ni dejar bloqueos tras la transacción.
            jdbc.queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
            jdbc.execute("LOCK TABLE casos IN SHARE MODE");
        }
        String tablaReferenciada = tabla.equals("categorias_documento") ? "documentos" : "casos";
        if (tabla.equals("categorias_documento")) {
            jdbc.queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
            jdbc.execute("LOCK TABLE documentos IN SHARE MODE");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from " + tablaReferenciada + " where " + columna + " = ?)",
                Boolean.class, id)))
            relacionado();
        if (tabla.equals("juzgados")) comprobarTextoHistorico(id, nombre);
    }

    private void comprobarTextoHistorico(Integer id, String nombre) {
        var propios = new HashSet<String>();
        propios.add(normalizar(nombre));
        // Conservar también nombres anteriores después de una edición legítima.
        jdbc.queryForList("select valor_anterior->>'nombre' from auditoria where tabla='juzgados' "
                + "and registro_id=? and valor_anterior->>'nombre' is not null", String.class, id)
                .forEach(valor -> propios.add(normalizar(valor)));
        var conocidos = new HashSet<String>();
        jdbc.queryForList("select nombre from juzgados", String.class)
                .forEach(valor -> conocidos.add(normalizar(valor)));
        for (String texto : jdbc.queryForList(
                "select distinct juzgado from casos where juzgado is not null and btrim(juzgado)<>''", String.class)) {
            String normal = normalizar(texto);
            if (propios.contains(normal) || !conocidos.contains(normal)) relacionado();
        }
    }

    private static String normalizar(String valor) {
        return Normalizer.normalize(valor, Normalizer.Form.NFKD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static void relacionado() {
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "No se puede eliminar el registro: está asociado con expedientes judiciales "
                + "o existen referencias históricas ambiguas que deben conservarse");
    }
}
