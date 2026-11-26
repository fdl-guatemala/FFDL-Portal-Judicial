package com.ffdl.webjudicial.auditoria.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AuditoriaExportaciones {
    public enum Resultado { GENERADO, RECHAZADO, ERROR }
    public record Hoja(String entidad, Integer filas, String modo, List<String> entidadesRelacionadas) {
        public Hoja {
            // Los eventos de R3 no guardaban modalidad ni entidades relacionadas.
            if (modo == null) modo = "independiente";
            entidadesRelacionadas = entidadesRelacionadas == null ? List.of() : List.copyOf(entidadesRelacionadas);
        }

        public Hoja conFilas(int cantidad) {
            return new Hoja(entidad, cantidad, modo, entidadesRelacionadas);
        }
    }
    public record Actor(int usuarioId, String rol, Integer sucursalId) {}
    public record Evento(long id, int actorId, String rol, Integer sucursalId, OffsetDateTime fecha,
                         List<Hoja> hojas, Integer filas, Integer bytes, Resultado resultado) {}

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final AccesoExpedientes acceso;

    public AuditoriaExportaciones(JdbcTemplate jdbc, JsonMapper json, AccesoExpedientes acceso) {
        this.jdbc = jdbc;
        this.json = json;
        this.acceso = acceso;
    }

    @Transactional(timeout = 5)
    public void registrar(Actor actor, List<Hoja> hojas, Integer filas, Integer bytes, Resultado resultado) {
        jdbc.update("""
                insert into auditoria_exportaciones_reportes
                    (actor_id, rol, sucursal_id, hojas, filas, bytes, resultado)
                values (?, ?, ?, cast(? as jsonb), ?, ?, ?)
                """, actor.usuarioId(), actor.rol(), actor.sucursalId(), json.writeValueAsString(hojas),
                filas, bytes, resultado.name());
    }

    @Transactional(readOnly = true, timeout = 5)
    public List<Evento> listar(Long antesDe, int limite) {
        acceso.administracion();
        String consulta = """
                select id, actor_id, rol, sucursal_id, fecha, hojas, filas, bytes, resultado
                from auditoria_exportaciones_reportes
                """;
        var mapper = (org.springframework.jdbc.core.RowMapper<Evento>) (rs, numeroFila) ->
                new Evento(rs.getLong("id"), rs.getInt("actor_id"), rs.getString("rol"),
                        rs.getObject("sucursal_id", Integer.class), rs.getObject("fecha", OffsetDateTime.class),
                        json.readValue(rs.getString("hojas"), new TypeReference<List<Hoja>>() {}),
                        rs.getObject("filas", Integer.class), rs.getObject("bytes", Integer.class),
                        Resultado.valueOf(rs.getString("resultado")));
        String orden = " order by id desc limit ?";
        return antesDe == null ? jdbc.query(consulta + orden, mapper, limite)
                : jdbc.query(consulta + " where id < ?" + orden, mapper, antesDe, limite);
    }
}
