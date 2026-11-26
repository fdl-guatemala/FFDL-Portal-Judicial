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
}
