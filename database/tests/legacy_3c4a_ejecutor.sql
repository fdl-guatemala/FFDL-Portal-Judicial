-- Exclusivo del laboratorio 3C.4A. Requiere los fixtures de 3C.3A y 3C.3C.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3c3a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::int / 10000 <> 17
       OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
       OR inet_server_port() IN (5432, 5433) OR session_user <> 'legacy_fixture'
       OR NOT EXISTS (SELECT 1 FROM legacy_test.purga_entorno WHERE testigo IS NOT NULL
                      AND iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port()) THEN
        RAISE EXCEPTION 'Instancia de laboratorio requerida';
    END IF;
END $$;

CREATE ROLE legacy_4a_app LOGIN NOINHERIT PASSWORD :'password_app';
CREATE ROLE legacy_4a_ejecutor LOGIN NOINHERIT PASSWORD :'password_invocador';
CREATE ROLE legacy_4a_propietario NOLOGIN NOINHERIT;
CREATE SCHEMA legacy_4a;
REVOKE ALL ON SCHEMA legacy_4a FROM PUBLIC;
GRANT USAGE ON SCHEMA legacy_4a TO legacy_4a_app, legacy_disposicion_eval, legacy_4a_ejecutor, legacy_4a_propietario;
GRANT USAGE, CREATE ON SCHEMA legacy_4a TO legacy_4a_propietario;
GRANT USAGE ON SCHEMA legacy_test TO legacy_4a_propietario;
GRANT SELECT ON legacy_test.purga_entorno, legacy_test.purga_autorizada TO legacy_4a_propietario;
GRANT SELECT (id, estado, creado_en, retener_hasta) ON public.legacy_lote TO legacy_4a_propietario;
GRANT UPDATE (id) ON public.legacy_lote TO legacy_4a_propietario;
GRANT SELECT (id, lote_id) ON public.legacy_analisis TO legacy_4a_propietario;
GRANT SELECT (analisis_id) ON public.legacy_operacion_origen, public.legacy_incidencia, public.legacy_revision
    TO legacy_4a_propietario;
GRANT SELECT (lote_id, accion) ON public.legacy_evento TO legacy_4a_propietario;
GRANT SELECT (id,lote_id,lote_ref,clave_ejecucion,estado,resultado,programada_para,revisada_en,revisor_id,version_politica)
    ON public.legacy_disposicion TO legacy_4a_propietario;
GRANT SELECT (disposicion_id,accion,actor_id,fecha,comando_id)
    ON public.legacy_disposicion_evento TO legacy_4a_propietario;
GRANT SELECT (disposicion_id,estado) ON public.legacy_suspension TO legacy_4a_propietario;
GRANT SELECT (clave_ejecucion,lote_ref,disposicion_ref,resultado), INSERT
    ON public.legacy_evidencia_disposicion TO legacy_4a_propietario;
GRANT DELETE ON public.legacy_lote, public.legacy_analisis, public.legacy_operacion_origen,
    public.legacy_incidencia, public.legacy_revision, public.legacy_evento TO legacy_4a_propietario;

CREATE FUNCTION legacy_4a.purgar_tramite(tramite uuid) RETURNS uuid
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    lote uuid;
    d record;
    l record;
    autorizacion uuid;
    ids bigint[];
    corte timestamptz;
    eventos bigint;
    incidencias bigint;
    revisiones bigint;
    operaciones bigint;
    analisis bigint;
BEGIN
    IF session_user <> 'legacy_4a_ejecutor' OR current_user <> 'legacy_4a_propietario'
       OR current_database() !~ '^legacy3c3a_[a-f0-9]{12}$'
       OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
       OR inet_server_port() IN (5432, 5433)
       OR current_setting('server_version_num')::int / 10000 <> 17
       OR current_setting('transaction_isolation') <> 'read committed'
       OR current_setting('transaction_read_only') <> 'off'
       OR NOT EXISTS (SELECT 1 FROM legacy_test.purga_entorno
                      WHERE iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port()) THEN
        RAISE EXCEPTION 'LAB_DESTINO_O_IDENTIDAD' USING ERRCODE='42501';
    END IF;

    SELECT lote_ref INTO STRICT lote FROM public.legacy_disposicion WHERE id=tramite;
    SELECT id, estado, creado_en, retener_hasta INTO l
      FROM public.legacy_lote WHERE id=lote FOR UPDATE;

    -- READ COMMITTED y VOLATILE permiten volver a leer después de la espera.
    SELECT id,lote_id,lote_ref,clave_ejecucion,estado,resultado,programada_para,revisada_en,revisor_id,version_politica
      INTO STRICT d FROM public.legacy_disposicion WHERE id=tramite;
    IF NOT EXISTS (SELECT 1 FROM legacy_test.purga_autorizada
                   WHERE lote_ref=d.lote_ref AND clave_ejecucion=d.clave_ejecucion AND retirar_eventos_009) THEN
        RAISE EXCEPTION 'LAB_SIN_AUTORIZACION' USING ERRCODE='42501';
    END IF;
    IF EXISTS (SELECT 1 FROM public.legacy_evidencia_disposicion
               WHERE clave_ejecucion=d.clave_ejecucion OR lote_ref=d.lote_ref OR disposicion_ref=tramite) THEN
        IF l.id IS NULL AND d.lote_id IS NULL AND EXISTS (
            SELECT 1 FROM public.legacy_evidencia_disposicion WHERE clave_ejecucion=d.clave_ejecucion
                AND lote_ref=d.lote_ref AND disposicion_ref=tramite AND resultado='CONFIRMADA'
        ) THEN
            RETURN d.clave_ejecucion;
        END IF;
        RAISE EXCEPTION 'LAB_EVIDENCIA_INCONSISTENTE' USING ERRCODE='55000';
    END IF;

    corte := clock_timestamp();
    IF l.id IS NULL OR d.lote_id IS DISTINCT FROM l.id OR l.estado='PURGADO'
       OR l.retener_hasta IS NULL OR l.retener_hasta <> l.creado_en + interval '2160 hours'
       OR l.retener_hasta > corte OR d.estado <> 'PROGRAMADA' OR d.resultado IS DISTINCT FROM 'CONFORME'
       OR d.programada_para IS NULL OR d.programada_para > corte OR d.programada_para < l.retener_hasta THEN
        RAISE EXCEPTION 'LAB_NO_ELEGIBLE' USING ERRCODE='55000';
    END IF;
    IF EXISTS (SELECT 1 FROM public.legacy_suspension WHERE disposicion_id=tramite AND estado='APROBADA') THEN
        RAISE EXCEPTION 'LAB_SUSPENSION_ACTIVA' USING ERRCODE='55000';
    END IF;
    SELECT comando_id INTO STRICT autorizacion FROM public.legacy_disposicion_evento
      WHERE disposicion_id=tramite AND accion='REVISION_CONFORME' AND actor_id=d.revisor_id AND fecha=d.revisada_en;

    IF EXISTS (
        WITH contenido AS (
            SELECT unnest(ARRAY['public.legacy_lote'::regclass,'public.legacy_analisis'::regclass,
                'public.legacy_operacion_origen'::regclass,'public.legacy_incidencia'::regclass,
                'public.legacy_revision'::regclass,'public.legacy_evento'::regclass]) AS tabla
        )
        SELECT 1 FROM pg_catalog.pg_constraint
        WHERE contype='f' AND confrelid IN (SELECT tabla FROM contenido)
          AND NOT ((conrelid=to_regclass('public.legacy_publicacion_cartera') AND convalidated
                    AND ((conname='fk_legacy_publicacion_destino' AND confdeltype='a')
                        OR (conname='fk_legacy_publicacion_analisis' AND confdeltype='n')))
              OR (conrelid=to_regclass('public.legacy_evento') AND convalidated
                    AND conname IN ('fk_legacy_evento_analisis','legacy_evento_lote_id_fkey') AND confdeltype='n')
              OR (conrelid IN (SELECT tabla FROM contenido) AND confdeltype='a' AND convalidated)
              OR (conrelid='public.legacy_disposicion'::regclass AND confrelid='public.legacy_lote'::regclass
                  AND confdeltype='n' AND conname='legacy_disposicion_lote_id_fkey' AND convalidated))
    ) THEN
        RAISE EXCEPTION 'LAB_REFERENCIAS_NO_PREVISTAS' USING ERRCODE='55000';
    END IF;

    SELECT coalesce(array_agg(id), ARRAY[]::bigint[]) INTO ids FROM public.legacy_analisis WHERE lote_id=l.id;
    DELETE FROM public.legacy_evento WHERE lote_id=l.id AND accion<>'PUBLICAR_CARTERA';
    GET DIAGNOSTICS eventos = ROW_COUNT;
    DELETE FROM public.legacy_incidencia WHERE analisis_id=ANY(ids);
    GET DIAGNOSTICS incidencias = ROW_COUNT;
    DELETE FROM public.legacy_revision WHERE analisis_id=ANY(ids);
    GET DIAGNOSTICS revisiones = ROW_COUNT;
    DELETE FROM public.legacy_operacion_origen WHERE analisis_id=ANY(ids);
    GET DIAGNOSTICS operaciones = ROW_COUNT;
    DELETE FROM public.legacy_analisis WHERE lote_id=l.id;
    GET DIAGNOSTICS analisis = ROW_COUNT;
    DELETE FROM public.legacy_lote WHERE id=l.id;
    IF NOT FOUND OR analisis <> cardinality(ids) OR EXISTS (SELECT 1 FROM public.legacy_lote WHERE id=l.id)
       OR EXISTS (SELECT 1 FROM public.legacy_analisis WHERE lote_id=l.id)
       OR EXISTS (SELECT 1 FROM public.legacy_evento WHERE lote_id=l.id)
       OR EXISTS (SELECT 1 FROM public.legacy_operacion_origen WHERE analisis_id=ANY(ids))
       OR EXISTS (SELECT 1 FROM public.legacy_incidencia WHERE analisis_id=ANY(ids))
       OR EXISTS (SELECT 1 FROM public.legacy_revision WHERE analisis_id=ANY(ids))
       OR EXISTS (SELECT 1 FROM public.legacy_disposicion WHERE lote_id=l.id) THEN
        RAISE EXCEPTION 'LAB_BORRADO_INCOMPLETO' USING ERRCODE='55000';
    END IF;

    INSERT INTO public.legacy_evidencia_disposicion
        (clave_ejecucion,disposicion_ref,lote_ref,autorizacion_ref,confirmada_en,version_politica,ejecutor_tecnico,
         resultado,lotes_eliminados,analisis_eliminados,operaciones_eliminadas,incidencias_eliminadas,
         revisiones_eliminadas,eventos_preparacion_eliminados)
    VALUES (d.clave_ejecucion,tramite,d.lote_ref,autorizacion,clock_timestamp(),d.version_politica,session_user,
            'CONFIRMADA',1,analisis,operaciones,incidencias,revisiones,eventos);
    RETURN d.clave_ejecucion;
END;
$$;
ALTER FUNCTION legacy_4a.purgar_tramite(uuid) OWNER TO legacy_4a_propietario;
REVOKE CREATE ON SCHEMA legacy_4a FROM legacy_4a_propietario;
REVOKE ALL ON FUNCTION legacy_4a.purgar_tramite(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION legacy_4a.purgar_tramite(uuid) TO legacy_4a_ejecutor;
COMMIT;
