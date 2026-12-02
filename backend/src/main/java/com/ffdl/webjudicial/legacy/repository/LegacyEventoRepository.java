package com.ffdl.webjudicial.legacy.repository;

import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public class LegacyEventoRepository {
    private final JdbcTemplate sql;

    public LegacyEventoRepository(DataSource dataSource) {
        sql = new JdbcTemplate(dataSource);
    }

    public void registrarGuardado(UUID lote, long analisis, int actor) {
        sql.update("""
                INSERT INTO public.legacy_evento (lote_id,analisis_id,actor_id,accion)
                VALUES (?,?,?,'GUARDAR_LOTE')
                """, lote, analisis, actor);
    }
    public record Publicado(int sucursalId, UUID solicitudId, UUID loteId, long analisisId, long version) {}

    public Publicado resultado(int sucursal, UUID solicitud) {
        return sql.query("""
                SELECT lote_nuevo_ref,analisis_nuevo_ref,version_nueva FROM public.legacy_evento
                WHERE sucursal_id=? AND solicitud_id=? AND accion='PUBLICAR_CARTERA'
                """, (r,n) -> new Publicado(sucursal, solicitud, r.getObject(1, UUID.class), r.getLong(2), r.getLong(3)),
                sucursal, solicitud).stream().findFirst().orElse(null);
    }

    public Publicado registrarPublicacion(LegacyPreparacionRepository.Publicacion anterior,
                                         UUID solicitud, UUID lote, long analisis, int actor) {
        sql.update("""
                INSERT INTO public.legacy_evento(lote_id,analisis_id,actor_id,accion,sucursal_id,solicitud_id,
                    version_anterior,version_nueva,lote_anterior_ref,analisis_anterior_ref,lote_nuevo_ref,analisis_nuevo_ref)
                VALUES (?,?,?,'PUBLICAR_CARTERA',?,?,?,?,?,?,?,?)
                """, lote, analisis, actor, anterior.sucursalId(), solicitud, anterior.version(), anterior.version()+1,
                anterior.loteId(), anterior.analisisId(), lote, analisis);
        return new Publicado(anterior.sucursalId(), solicitud, lote, analisis, anterior.version()+1);
    }

}
