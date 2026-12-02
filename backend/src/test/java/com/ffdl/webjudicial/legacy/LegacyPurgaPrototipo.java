package com.ffdl.webjudicial.legacy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Prototipo destructivo exclusivo del classpath de pruebas. */
final class LegacyPurgaPrototipo {
    record Entorno(String base, int puerto, UUID testigo) {
        Entorno {
            if (!base.matches("legacy3c3a_[a-f0-9]{12}") || puerto < 1024 || puerto > 65535
                    || puerto == 5432 || puerto == 5433 || testigo == null)
                throw new IllegalArgumentException("Destino de purga no autorizado");
        }
    }

    record Evidencia(UUID clave, UUID tramite, UUID lote, UUID autorizacion, OffsetDateTime confirmada,
                     String politica, String ejecutor, long analisis, long operaciones, long incidencias,
                     long revisiones, long eventos) {}

    private record Retencion(OffsetDateTime fecha, String estado) {}

    private record Tramite(UUID id, String politica, UUID autorizacion) {}

    private enum Contenido {
        OPERACIONES("legacy_operacion_origen"), INCIDENCIAS("legacy_incidencia"), REVISIONES("legacy_revision");

        final String tabla;

        Contenido(String tabla) { this.tabla = tabla; }
    }

    private final JdbcTemplate sql;
    private final NamedParameterJdbcTemplate parametros;
    private final TransactionTemplate tx;
    private final Entorno entorno;
    private final Runnable despuesDeEliminar;

    LegacyPurgaPrototipo(DataSource ds, Entorno entorno, Runnable despuesDeEliminar) {
        sql = new JdbcTemplate(ds);
        parametros = new NamedParameterJdbcTemplate(sql);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.entorno = entorno;
        this.despuesDeEliminar = despuesDeEliminar;
    }

    Evidencia purgar(UUID lote, UUID clave) {
        return tx.execute(status -> {
            verificarEntorno();
            verificarAutorizacion(lote, clave);
            var bloqueado = sql.query("""
                    SELECT retener_hasta, estado FROM public.legacy_lote WHERE id=? FOR UPDATE
                    """, (rs, fila) -> new Retencion(
                            rs.getObject(1, OffsetDateTime.class), rs.getString(2)), lote).stream().findFirst();
            verificarEntorno();
            verificarAutorizacion(lote, clave);

            var existente = evidencia(lote, clave);
            if (bloqueado.isEmpty() && existente != null) return existente;
            exigir(bloqueado.isPresent() && existente == null, "Lote de prueba no disponible");
            var retencion = bloqueado.orElseThrow();
            OffsetDateTime ahora = sql.queryForObject("SELECT clock_timestamp()",
                    (rs, fila) -> rs.getObject(1, OffsetDateTime.class));
            exigir(retencion.fecha() != null && !ahora.isBefore(retencion.fecha())
                    && !"PURGADO".equals(retencion.estado()), "Lote de prueba sin vencimiento efectivo");

            var tramite = tramiteAutorizado(lote, clave, ahora);
            verificarReferencias();
            var ids = sql.queryForList("SELECT id FROM public.legacy_analisis WHERE lote_id=?", Long.class, lote);
            // La autorización del fixture exige expresamente la eliminación de eventos 009 sintéticos.
            int eventos = sql.update("DELETE FROM public.legacy_evento WHERE lote_id=? AND accion<>'PUBLICAR_CARTERA'", lote);
            long incidencias = eliminar(Contenido.INCIDENCIAS, ids);
            long revisiones = eliminar(Contenido.REVISIONES, ids);
            long operaciones = eliminar(Contenido.OPERACIONES, ids);
            int analisis = sql.update("DELETE FROM public.legacy_analisis WHERE lote_id=?", lote);
            exigir(analisis == ids.size(), "La eliminación de análisis no coincide");
            exigir(sql.update("DELETE FROM public.legacy_lote WHERE id=?", lote) == 1, "No se retiró el lote");

            comprobarAusencia(lote, ids);
            despuesDeEliminar.run();
            sql.update("""
                    INSERT INTO public.legacy_evidencia_disposicion
                        (clave_ejecucion,disposicion_ref,lote_ref,autorizacion_ref,confirmada_en,version_politica,
                         ejecutor_tecnico,resultado,lotes_eliminados,analisis_eliminados,operaciones_eliminadas,
                         incidencias_eliminadas,revisiones_eliminadas,eventos_preparacion_eliminados)
                    VALUES (?,?,?,?,clock_timestamp(),?,session_user,'CONFIRMADA',1,?,?,?,?,?)
                    """, clave, tramite.id(), lote, tramite.autorizacion(), tramite.politica(), analisis,
                    operaciones, incidencias, revisiones, eventos);
            return evidencia(lote, clave);
        });
    }

    private void verificarEntorno() {
        exigir(Boolean.TRUE.equals(sql.queryForObject("""
                SELECT current_database()=? AND inet_server_addr()='127.0.0.1'::inet
                   AND inet_server_port()=? AND session_user='legacy_purga_test' AND current_user=session_user
                   AND current_setting('server_version_num')::int / 10000=17
                   AND EXISTS (SELECT 1 FROM legacy_test.purga_entorno
                               WHERE testigo=? AND iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port())
                   AND EXISTS (SELECT 1 FROM pg_roles WHERE rolname=current_user
                               AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls))
                   AND NOT has_column_privilege('public.legacy_lote', 'sha256', 'SELECT')
                   AND NOT has_column_privilege('public.legacy_operacion_origen', 'des_client', 'SELECT')
                   AND NOT has_column_privilege('public.legacy_operacion_origen', 'mon_aproba', 'SELECT')
                   AND NOT EXISTS (
                       SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                       WHERE n.nspname='public'
                       AND ((c.relkind='S' AND has_sequence_privilege(c.oid,'USAGE,UPDATE'))
                           OR (c.relkind IN ('r','p','v','m','f') AND c.relname NOT IN
                               ('legacy_lote','legacy_analisis','legacy_operacion_origen','legacy_incidencia',
                                'legacy_revision','legacy_evento','legacy_evidencia_disposicion')
                               AND (has_table_privilege(c.oid,'INSERT,UPDATE,DELETE,TRUNCATE')
                                   OR has_any_column_privilege(c.oid,'INSERT,UPDATE')))))
                """, Boolean.class, entorno.base(), entorno.puerto(), entorno.testigo())),
                "Entorno o privilegios de purga no autorizados");
    }

    private void verificarAutorizacion(UUID lote, UUID clave) {
        exigir(Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM legacy_test.purga_autorizada
                    WHERE lote_ref=? AND clave_ejecucion=? AND retirar_eventos_009)
                """, Boolean.class, lote, clave)), "Escenario de purga no autorizado");
    }

    private Tramite tramiteAutorizado(UUID lote, UUID clave, OffsetDateTime ahora) {
        return sql.query("""
                SELECT d.id,d.version_politica,e.comando_id
                FROM public.legacy_disposicion d
                JOIN public.legacy_disposicion_evento e ON e.disposicion_id=d.id
                    AND e.accion='REVISION_CONFORME' AND e.actor_id=d.revisor_id AND e.fecha=d.revisada_en
                WHERE d.lote_id=? AND d.lote_ref=? AND d.clave_ejecucion=?
                    AND d.estado='PROGRAMADA' AND d.resultado='CONFORME' AND d.programada_para<=?
                    AND NOT EXISTS (SELECT 1 FROM public.legacy_suspension s
                                    WHERE s.disposicion_id=d.id AND s.estado='APROBADA')
                """, (rs, fila) -> new Tramite(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getObject(3, UUID.class)), lote, lote, clave, ahora).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Trámite pendiente, no autorizado o suspendido"));
    }

    private long eliminar(Contenido contenido, List<Long> ids) {
        if (ids.isEmpty()) return 0;
        return parametros.update("DELETE FROM public." + contenido.tabla + " WHERE analisis_id IN (:ids)",
                Map.of("ids", ids));
    }

    private void verificarReferencias() {
        exigir(Boolean.TRUE.equals(sql.queryForObject("""
                WITH contenido AS (
                    SELECT unnest(ARRAY['public.legacy_lote'::regclass, 'public.legacy_analisis'::regclass,
                        'public.legacy_operacion_origen'::regclass, 'public.legacy_incidencia'::regclass,
                        'public.legacy_revision'::regclass, 'public.legacy_evento'::regclass]) AS tabla
                )
                SELECT NOT EXISTS (
                    SELECT 1 FROM pg_constraint
                    WHERE contype='f' AND confrelid IN (SELECT tabla FROM contenido)
                        AND NOT ((conname IN ('fk_legacy_publicacion_destino','fk_legacy_publicacion_analisis')
                                AND convalidated AND conrelid=to_regclass('public.legacy_publicacion_cartera')
                                AND ((conname='fk_legacy_publicacion_destino' AND confdeltype='a')
                                    OR (conname='fk_legacy_publicacion_analisis' AND confdeltype='n')))
                            OR (conrelid=to_regclass('public.legacy_evento') AND convalidated
                                AND conname IN ('fk_legacy_evento_analisis','legacy_evento_lote_id_fkey') AND confdeltype='n')
                            OR (conrelid IN (SELECT tabla FROM contenido) AND confdeltype='a')
                            OR (conrelid='public.legacy_disposicion'::regclass
                                AND confrelid='public.legacy_lote'::regclass AND confdeltype='n'
                                AND conname='legacy_disposicion_lote_id_fkey')))
                """, Boolean.class)), "Referencias de eliminación no previstas");
    }

    private void comprobarAusencia(UUID lote, List<Long> ids) {
        exigir(!Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM public.legacy_lote WHERE id=?)
                    OR EXISTS (SELECT 1 FROM public.legacy_analisis WHERE lote_id=?)
                    OR EXISTS (SELECT 1 FROM public.legacy_evento WHERE lote_id=? AND accion<>'PUBLICAR_CARTERA')
                    OR EXISTS (SELECT 1 FROM public.legacy_disposicion WHERE lote_id=?)
                """, Boolean.class, lote, lote, lote, lote)), "Quedan referencias de contenido");
        if (!ids.isEmpty()) {
            for (var contenido : Contenido.values())
                exigir(!Boolean.TRUE.equals(parametros.queryForObject("SELECT EXISTS (SELECT 1 FROM public."
                        + contenido.tabla + " WHERE analisis_id IN (:ids))", Map.of("ids", ids), Boolean.class)),
                        "Queda contenido financiero");
        }
    }

    private Evidencia evidencia(UUID lote, UUID clave) {
        return sql.query("""
                SELECT disposicion_ref, autorizacion_ref, confirmada_en, version_politica, ejecutor_tecnico,
                       analisis_eliminados, operaciones_eliminadas, incidencias_eliminadas,
                       revisiones_eliminadas, eventos_preparacion_eliminados
                FROM public.legacy_evidencia_disposicion WHERE clave_ejecucion=? AND lote_ref=? AND resultado='CONFIRMADA'
                """, (rs, fila) -> new Evidencia(clave, rs.getObject(1, UUID.class), lote, rs.getObject(2, UUID.class),
                rs.getObject(3, OffsetDateTime.class), rs.getString(4), rs.getString(5), rs.getLong(6),
                rs.getLong(7), rs.getLong(8), rs.getLong(9), rs.getLong(10)), clave, lote).stream().findFirst().orElse(null);
    }

    private static void exigir(boolean permitido, String mensaje) {
        if (!permitido) throw new IllegalStateException(mensaje);
    }
}
