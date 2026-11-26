-- Lote de restauración sintético. Requiere los fixtures de 3C.4A.
BEGIN;
DO $$
BEGIN
    IF session_user <> 'legacy_fixture' OR current_database() !~ '^legacy3c3a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::int / 10000 <> 17
       OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet OR inet_server_port() IN (5432, 5433)
       OR NOT EXISTS (SELECT 1 FROM legacy_test.purga_entorno
           WHERE iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port()) THEN
        RAISE EXCEPTION 'Destino de respaldo de laboratorio requerido';
    END IF;
END $$;
WITH momento AS (SELECT statement_timestamp()-interval '2400 hours' AS inicio)
INSERT INTO public.legacy_lote (id,propietario_id,fuente,sha256,tamano_bytes,creado_en,retener_hasta)
SELECT '00000000-0000-4000-b000-000000000001',1,'EXCEL',
       sha256(convert_to('LAB_RESTAURACION','UTF8')),1,inicio,inicio+interval '2160 hours' FROM momento;
WITH analisis AS (
    INSERT INTO public.legacy_analisis(lote_id,numero,version_lector,version_reglas,huella_configuracion,
        actor_id,archivo_valido,total_filas,filas_v_elegibles,filas_v_invalidas,filas_f_excluidas,
        filas_f_invalidas,filas_indicador_invalido)
    VALUES ('00000000-0000-4000-b000-000000000001',1,'LAB','LAB',
        sha256(convert_to('LAB_RESTAURACION','UTF8')),1,true,1,0,1,0,0,0) RETURNING id
)
INSERT INTO public.legacy_operacion_origen(analisis_id,fila_excel,validacion,des_client,mon_aproba,presencia)
SELECT id,2,'INVALID','Sintetico restauracion',1.52,'{}' FROM analisis;
INSERT INTO public.legacy_evento(lote_id,analisis_id,fila_excel,actor_id,accion)
SELECT lote_id,id,2,1,'CONSULTAR_DETALLE' FROM public.legacy_analisis
WHERE lote_id='00000000-0000-4000-b000-000000000001';
INSERT INTO public.legacy_disposicion
    (id,lote_id,lote_ref,clave_ejecucion,estado,abierta_en,programada_para,revisor_id,revisada_en,resultado,version_politica)
SELECT '00000000-0000-4000-b000-000000000002',id,id,'00000000-0000-4000-b000-000000000003',
       'PROGRAMADA',creado_en+interval '1800 hours',retener_hasta,2,creado_en+interval '1824 hours',
       'CONFORME','RETENCION_90D_V1'
FROM public.legacy_lote WHERE id='00000000-0000-4000-b000-000000000001';
INSERT INTO public.legacy_disposicion_evento(comando_id,disposicion_id,actor_id,accion,fecha)
SELECT '00000000-0000-4000-b000-000000000004',id,2,'REVISION_CONFORME',revisada_en
FROM public.legacy_disposicion WHERE id='00000000-0000-4000-b000-000000000002';
INSERT INTO legacy_test.purga_autorizada(lote_ref,clave_ejecucion,retirar_eventos_009)
VALUES ('00000000-0000-4000-b000-000000000001','00000000-0000-4000-b000-000000000003',true);
COMMIT;
