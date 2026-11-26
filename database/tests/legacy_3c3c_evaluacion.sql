-- Solo para PostgreSQL 17 desechable. Requiere la 011 y el fixture de 3C.3A.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3c3a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::int / 10000 <> 17
       OR inet_server_addr() <> '127.0.0.1'::inet OR inet_server_port() IN (5432, 5433)
       OR session_user <> 'legacy_fixture' OR NOT EXISTS (
           SELECT 1 FROM legacy_test.purga_entorno
           WHERE iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port()
       ) THEN
        RAISE EXCEPTION 'Destino de evaluación de prueba no autorizado';
    END IF;
END $$;
CREATE ROLE legacy_disposicion_eval LOGIN NOINHERIT PASSWORD :'password_evaluador';
CREATE ROLE legacy_eval_sin_permisos LOGIN NOINHERIT PASSWORD :'password_sin_permisos';

GRANT SELECT (id, creado_en, estado, retener_hasta) ON public.legacy_lote TO legacy_disposicion_eval;
GRANT SELECT (id, lote_id, lote_ref, clave_ejecucion, estado, resultado, programada_para, revisor_id, revisada_en)
    ON public.legacy_disposicion TO legacy_disposicion_eval;
GRANT SELECT (disposicion_id, accion, actor_id, fecha) ON public.legacy_disposicion_evento TO legacy_disposicion_eval;
GRANT SELECT (disposicion_id, estado) ON public.legacy_suspension TO legacy_disposicion_eval;
GRANT SELECT (lote_ref, disposicion_ref, clave_ejecucion, resultado)
    ON public.legacy_evidencia_disposicion TO legacy_disposicion_eval;

-- Evidencia y trámite ya desvinculado, creados explícitamente como datos sintéticos.
INSERT INTO public.legacy_disposicion
    (id,lote_ref,clave_ejecucion,estado,abierta_en,programada_para,revisor_id,revisada_en,resultado,version_politica)
VALUES ('00000000-0000-4000-a000-000000000002','00000000-0000-4000-a000-000000000001',
        '00000000-0000-4000-a000-000000000003','PROGRAMADA', now()-interval '16 days',
        now()-interval '1 day',2,now()-interval '15 days','CONFORME','RETENCION_90D_V1');
INSERT INTO public.legacy_disposicion_evento(comando_id,disposicion_id,actor_id,accion,fecha)
VALUES ('00000000-0000-4000-a000-000000000004','00000000-0000-4000-a000-000000000002',
        2,'REVISION_CONFORME',now()-interval '15 days');
INSERT INTO public.legacy_evidencia_disposicion
    (clave_ejecucion,disposicion_ref,lote_ref,autorizacion_ref,confirmada_en,version_politica,ejecutor_tecnico,
     resultado,lotes_eliminados,analisis_eliminados,operaciones_eliminadas,incidencias_eliminadas,
     revisiones_eliminadas,eventos_preparacion_eliminados)
VALUES ('00000000-0000-4000-a000-000000000003','00000000-0000-4000-a000-000000000002',
        '00000000-0000-4000-a000-000000000001','00000000-0000-4000-a000-000000000004',now(),
        'RETENCION_90D_V1','ejecutor_sintetico','CONFIRMADA',1,0,0,0,0,0);
COMMIT;
