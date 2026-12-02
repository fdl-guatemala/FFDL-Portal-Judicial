package com.ffdl.webjudicial.legacy.service;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

public final class LegacyEvaluacionDisposicion {
    public static final String ROL_TECNICO = "legacy_disposicion_eval";

    public enum Codigo {
        ELEGIBLE, LOTE_NO_ENCONTRADO, SIN_PLAZO_RETENCION, NO_VENCIDO, SIN_TRAMITE,
        SIN_REVISION, NO_PROGRAMADO, SUSPENSION_ACTIVA, YA_PURGADO, ERROR_INTEGRIDAD,
        SIN_AUTORIZACION, ERROR_CONEXION
    }

    public record Resultado(Codigo codigo, OffsetDateTime evaluadoEn) {}

    private static final String IDENTIDAD = """
            SELECT session_user=? AND current_user=session_user
                AND current_setting('transaction_read_only')='on'
                AND current_setting('server_version_num')::int / 10000=17
                AND EXISTS (
                    SELECT 1 FROM pg_roles r WHERE rolname=session_user AND rolcanlogin
                        AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
                        AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=r.oid)
                )
                AND NOT has_database_privilege(current_database(), 'CREATE')
                AND NOT EXISTS (
                    SELECT 1 FROM pg_namespace n WHERE n.nspname !~ '^pg_' AND n.nspname<>'information_schema'
                        AND has_schema_privilege(n.oid,'CREATE')
                )
                AND NOT EXISTS (
                    SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                    WHERE n.nspname !~ '^pg_' AND n.nspname<>'information_schema'
                        AND ((c.relkind='S' AND has_sequence_privilege(c.oid,'USAGE,UPDATE'))
                            OR (c.relkind IN ('r','p','v','m','f')
                                AND (has_table_privilege(c.oid,'INSERT,UPDATE,DELETE,TRUNCATE')
                                     OR has_any_column_privilege(c.oid,'INSERT,UPDATE')
                                     OR (NOT (n.nspname='public' AND c.relname IN (
                                             'legacy_lote','legacy_disposicion','legacy_disposicion_evento',
                                             'legacy_suspension','legacy_evidencia_disposicion'))
                                         AND has_any_column_privilege(c.oid,'SELECT')))))
                )
                AND NOT has_column_privilege('public.legacy_lote', 'sha256', 'SELECT')
                AND NOT has_column_privilege('public.legacy_lote', 'propietario_id', 'SELECT')
            """;

    private static final String EVALUACION = """
            WITH datos AS (
                SELECT statement_timestamp() AS ahora, ?::uuid AS lote_id
            ), contenido AS (
                SELECT unnest(ARRAY['public.legacy_lote'::regclass, 'public.legacy_analisis'::regclass,
                    'public.legacy_operacion_origen'::regclass, 'public.legacy_incidencia'::regclass,
                    'public.legacy_revision'::regclass, 'public.legacy_evento'::regclass]) AS tabla
            )
            SELECT x.ahora, CASE
                WHEN ev.lote_ref IS NOT NULL THEN
                    CASE WHEN l.id IS NULL AND d.id=ev.disposicion_ref AND d.lote_id IS NULL
                              AND d.clave_ejecucion=ev.clave_ejecucion AND ev.resultado='CONFIRMADA'
                         THEN 'YA_PURGADO' ELSE 'ERROR_INTEGRIDAD' END
                WHEN l.id IS NULL THEN
                    CASE WHEN d.id IS NULL THEN 'LOTE_NO_ENCONTRADO' ELSE 'ERROR_INTEGRIDAD' END
                WHEN l.estado='PURGADO' THEN 'ERROR_INTEGRIDAD'
                WHEN l.retener_hasta IS NULL THEN 'SIN_PLAZO_RETENCION'
                WHEN l.retener_hasta <> l.creado_en + INTERVAL '2160 hours' THEN 'ERROR_INTEGRIDAD'
                WHEN x.ahora < l.retener_hasta THEN 'NO_VENCIDO'
                WHEN d.id IS NULL THEN 'SIN_TRAMITE'
                WHEN d.lote_id IS DISTINCT FROM l.id THEN 'ERROR_INTEGRIDAD'
                WHEN EXISTS (
                    SELECT 1 FROM public.legacy_suspension s WHERE s.disposicion_id=d.id AND s.estado='APROBADA'
                ) THEN 'SUSPENSION_ACTIVA'
                WHEN d.resultado IS DISTINCT FROM 'CONFORME' THEN 'SIN_REVISION'
                WHEN d.estado<>'PROGRAMADA' OR d.programada_para IS NULL OR x.ahora<d.programada_para THEN 'NO_PROGRAMADO'
                WHEN d.programada_para<l.retener_hasta OR (
                    SELECT count(*) FROM public.legacy_disposicion_evento e WHERE e.disposicion_id=d.id
                        AND e.accion='REVISION_CONFORME' AND e.actor_id=d.revisor_id AND e.fecha=d.revisada_en
                )<>1 OR EXISTS (
                    SELECT 1 FROM pg_constraint WHERE contype='f' AND confrelid IN (SELECT tabla FROM contenido)
                        AND NOT ((conname IN ('fk_legacy_publicacion_destino','fk_legacy_publicacion_analisis')
                                AND convalidated AND conrelid=to_regclass('public.legacy_publicacion_cartera')
                                AND ((conname='fk_legacy_publicacion_destino' AND confdeltype='a')
                                    OR (conname='fk_legacy_publicacion_analisis' AND confdeltype='n')))
                            OR (conrelid=to_regclass('public.legacy_evento') AND convalidated
                                AND conname IN ('fk_legacy_evento_analisis','legacy_evento_lote_id_fkey') AND confdeltype='n')
                            OR (conrelid IN (SELECT tabla FROM contenido) AND confdeltype='a' AND convalidated)
                            OR (conrelid='public.legacy_disposicion'::regclass
                                AND confrelid='public.legacy_lote'::regclass AND confdeltype='n'
                                AND conname='legacy_disposicion_lote_id_fkey' AND convalidated))
                ) THEN 'ERROR_INTEGRIDAD'
                ELSE 'ELEGIBLE' END AS codigo
            FROM datos x
            LEFT JOIN public.legacy_lote l ON l.id=x.lote_id
            LEFT JOIN public.legacy_disposicion d ON d.lote_ref=x.lote_id
            LEFT JOIN public.legacy_evidencia_disposicion ev ON ev.lote_ref=x.lote_id
            """;

    private final JdbcTemplate sql;
    private final TransactionTemplate lectura;
    private final MeterRegistry metricas;

    public LegacyEvaluacionDisposicion(DataSource fuente, MeterRegistry metricas) {
        sql = new JdbcTemplate(fuente);
        var gestor = new DataSourceTransactionManager(fuente);
        gestor.setEnforceReadOnly(true);
        lectura = new TransactionTemplate(gestor);
        lectura.setReadOnly(true);
        lectura.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.metricas = metricas;
    }

    public Resultado evaluar(UUID lote) {
        Objects.requireNonNull(lote);
        Resultado resultado;
        try {
            resultado = lectura.execute(estado -> {
                if (!Boolean.TRUE.equals(sql.queryForObject(IDENTIDAD, Boolean.class, ROL_TECNICO)))
                    return new Resultado(Codigo.SIN_AUTORIZACION, null);
                return sql.queryForObject(EVALUACION, (rs, fila) ->
                        new Resultado(Codigo.valueOf(rs.getString("codigo")),
                                rs.getObject("ahora", OffsetDateTime.class)), lote);
            });
        } catch (DataAccessException | TransactionException error) {
            resultado = new Resultado(codigoDeError(error), null);
        }
        if (metricas != null)
            metricas.counter("legacy.disposicion.evaluaciones", "resultado", resultado.codigo().name()).increment();
        return resultado;
    }

    private static Codigo codigoDeError(org.springframework.core.NestedRuntimeException error) {
        var causa = error.getMostSpecificCause();
        if (causa instanceof SQLException sqlError) {
            String estado = sqlError.getSQLState();
            if (estado != null && (estado.startsWith("28") || estado.equals("42501"))) return Codigo.SIN_AUTORIZACION;
            if (estado != null && (estado.startsWith("08") || estado.startsWith("57"))) return Codigo.ERROR_CONEXION;
        }
        if (error instanceof CannotCreateTransactionException) return Codigo.ERROR_CONEXION;
        return Codigo.ERROR_INTEGRIDAD;
    }
}
