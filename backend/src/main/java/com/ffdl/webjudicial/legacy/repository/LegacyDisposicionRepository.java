package com.ffdl.webjudicial.legacy.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class LegacyDisposicionRepository {
    public enum Estado { PENDIENTE_REVISION, PENDIENTE_DISPOSICION, PROGRAMADA }
    public enum EstadoSuspension { SOLICITADA, APROBADA, DENEGADA, LEVANTADA }

    public record Lote(int propietario, String estado, OffsetDateTime creadoEn, OffsetDateTime retenerHasta) {}
    public record Disposicion(UUID id, Estado estado, OffsetDateTime programadaPara) {}
    public record Suspension(UUID id, EstadoSuspension estado, int solicitante) {}
    public record Evento(UUID tramite, UUID suspension, int actor, String accion, String motivo,
                         OffsetDateTime revisarEn) {}

    private final JdbcTemplate sql;

    public LegacyDisposicionRepository(DataSource ds) {
        this.sql = new JdbcTemplate(ds);
    }

    public Lote bloquearLote(UUID lote) {
        return uno("""
                SELECT propietario_id, estado, creado_en, retener_hasta
                FROM public.legacy_lote WHERE id=? FOR UPDATE
                """, (rs, i) -> new Lote(rs.getInt(1), rs.getString(2), fecha(rs, 3), fecha(rs, 4)), lote);
    }

    public OffsetDateTime ahora() {
        return sql.queryForObject("SELECT clock_timestamp()", (rs, i) -> fecha(rs, 1));
    }

    public Disposicion buscar(UUID lote) {
        return uno("""
                SELECT id, estado, programada_para FROM public.legacy_disposicion WHERE lote_id=?
                """, (rs, i) -> new Disposicion(uuid(rs, 1), Estado.valueOf(rs.getString(2)), fecha(rs, 3)), lote);
    }

    public void abrir(UUID tramite, UUID lote, UUID clave, OffsetDateTime ahora) {
        sql.update("""
                INSERT INTO public.legacy_disposicion
                   (id,lote_ref,lote_id,clave_ejecucion,estado,abierta_en,version_politica)
                VALUES (?,?,?,?,'PENDIENTE_REVISION',?,'RETENCION_90D_V1')
                """, tramite, lote, lote, clave, ahora);
    }

    public void registrarVencimiento(UUID tramite) {
        sql.update("UPDATE public.legacy_disposicion SET estado='PENDIENTE_DISPOSICION' WHERE id=?", tramite);
    }

    public void revisar(UUID tramite, int actor, OffsetDateTime ahora, Estado estado,
                        String resultado, OffsetDateTime programadaPara) {
        sql.update("""
                UPDATE public.legacy_disposicion SET estado=?, resultado=?, revisor_id=?, revisada_en=?, programada_para=?
                WHERE id=?
                """, estado.name(), resultado, actor, ahora, programadaPara, tramite);
    }

    public Suspension suspension(UUID tramite, UUID id) {
        return uno("""
                SELECT id,estado,solicitante_id FROM public.legacy_suspension WHERE disposicion_id=? AND id=?
                """, LegacyDisposicionRepository::suspension, tramite, id);
    }

    public boolean suspensionActiva(UUID tramite) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM public.legacy_suspension WHERE disposicion_id=? AND estado='APROBADA')
                """, Boolean.class, tramite));
    }

    public void solicitar(UUID id, UUID tramite, int actor, String motivo, OffsetDateTime ahora, OffsetDateTime revisarEn) {
        sql.update("""
                INSERT INTO public.legacy_suspension
                   (id,disposicion_id,estado,solicitante_id,motivo,solicitada_en,revisar_en)
                VALUES (?,?,'SOLICITADA',?,?,?,?)
                """, id, tramite, actor, motivo, ahora, revisarEn);
    }

    public void decidir(UUID id, EstadoSuspension estado, int actor, OffsetDateTime ahora) {
        sql.update("UPDATE public.legacy_suspension SET estado=?, decisor_id=?, decidida_en=? WHERE id=?",
                estado.name(), actor, ahora, id);
    }

    public void levantar(UUID id, int actor, OffsetDateTime ahora) {
        sql.update("""
                UPDATE public.legacy_suspension SET estado='LEVANTADA', levantada_por=?, levantada_en=? WHERE id=?
                """, actor, ahora, id);
    }

    public Evento evento(UUID comando) {
        return uno("""
                SELECT disposicion_id,suspension_id,actor_id,accion,motivo,revisar_en
                FROM public.legacy_disposicion_evento WHERE comando_id=?
                """, (rs, i) -> new Evento(uuid(rs, 1), uuid(rs, 2), rs.getInt(3),
                rs.getString(4), rs.getString(5), fecha(rs, 6)), comando);
    }

    public void registrar(UUID comando, Evento evento, OffsetDateTime ahora) {
        sql.update("""
                INSERT INTO public.legacy_disposicion_evento
                   (comando_id,disposicion_id,suspension_id,actor_id,accion,fecha,motivo,revisar_en)
                VALUES (?,?,?,?,?,?,?,?)
                """, comando, evento.tramite(), evento.suspension(), evento.actor(), evento.accion(), ahora,
                evento.motivo(), evento.revisarEn());
    }

    private <T> T uno(String sentencia, RowMapper<T> mapper, Object... parametros) {
        return sql.query(sentencia, mapper, parametros).stream().findFirst().orElse(null);
    }

    private static Suspension suspension(ResultSet rs, int fila) throws SQLException {
        return new Suspension(uuid(rs, 1), EstadoSuspension.valueOf(rs.getString(2)), rs.getInt(3));
    }

    private static UUID uuid(ResultSet rs, int columna) throws SQLException {
        return rs.getObject(columna, UUID.class);
    }

    private static OffsetDateTime fecha(ResultSet rs, int columna) throws SQLException {
        return rs.getObject(columna, OffsetDateTime.class);
    }
}
