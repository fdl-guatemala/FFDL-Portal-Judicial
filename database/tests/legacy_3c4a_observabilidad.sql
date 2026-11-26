-- Consulta de laboratorio. Umbrales parametrizados para revisión y retraso.
WITH reloj AS (
    SELECT statement_timestamp() AS corte, ?::int AS dias_revision, ?::int AS horas_retraso
), situacion AS (
    SELECT l.creado_en,l.retener_hasta,d.estado,d.resultado,d.programada_para,
        EXISTS (SELECT 1 FROM public.legacy_suspension s
                 WHERE s.disposicion_id=d.id AND s.estado='APROBADA') AS suspendida,
        d.resultado='CONFORME' AND NOT EXISTS (
            SELECT 1 FROM public.legacy_disposicion_evento e
            WHERE e.disposicion_id=d.id AND e.actor_id=d.revisor_id AND e.fecha=d.revisada_en
                AND e.accion='REVISION_CONFORME'
        ) AS revision_invalida
    FROM public.legacy_lote l
    LEFT JOIN public.legacy_disposicion d ON d.lote_id=l.id
)
SELECT count(*) FILTER (WHERE corte>=creado_en + dias_revision * interval '24 hours'
    AND corte<retener_hasta) AS en_ventana,
    count(*) FILTER (WHERE corte>=retener_hasta AND resultado IS DISTINCT FROM 'CONFORME') AS vencidos_sin_revision,
    count(*) FILTER (WHERE estado='PROGRAMADA') AS programados_pendientes,
    count(*) FILTER (WHERE suspendida) AS suspendidos,
    count(*) FILTER (WHERE retener_hasta IS NULL OR retener_hasta<>creado_en+interval '2160 hours'
        OR revision_invalida OR programada_para<retener_hasta) AS inconsistentes,
    count(*) FILTER (WHERE estado='PROGRAMADA' AND NOT suspendida AND NOT revision_invalida
        AND retener_hasta=creado_en+interval '2160 hours' AND programada_para>=retener_hasta
        AND corte>=programada_para+horas_retraso*interval '1 hour') AS retrasados
FROM situacion CROSS JOIN reloj
