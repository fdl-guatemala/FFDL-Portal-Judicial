-- Ejecutar con psql -X -v ON_ERROR_STOP=1, solo tras verificar el contenedor desechable.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3b1_[0-9a-f]{12}$' THEN
        RAISE EXCEPTION 'Base de prueba no autorizada';
    END IF;
END $$;

CREATE FUNCTION pg_temp.esperar_error(sentencia text, codigo text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    EXECUTE sentencia;
    RAISE EXCEPTION 'Se esperaba SQLSTATE %', codigo;
EXCEPTION WHEN OTHERS THEN
    IF SQLSTATE <> codigo THEN RAISE; END IF;
END $$;

DO $$
DECLARE
    propietario integer;
    otro integer;
    lote uuid := '00000000-0000-4000-8000-000000000001';
    lote_ajeno uuid := '00000000-0000-4000-8000-000000000002';
    analisis bigint;
    reproceso bigint;
    huella bytea := decode(repeat('11', 32), 'hex');
    sentencia text;
BEGIN
    IF (SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'
         AND table_type = 'BASE TABLE' AND table_name IN ('legacy_lote', 'legacy_analisis',
          'legacy_operacion_origen', 'legacy_incidencia', 'legacy_revision', 'legacy_evento')) <> 6 THEN
        RAISE EXCEPTION 'Faltan tablas Legacy';
    END IF;
    INSERT INTO public.usuarios(nombre, correo, contrasena_hash, rol_id)
        SELECT 'Propietario sintético', 'legacy1@example.test', 'sin-autenticacion', id
        FROM public.roles WHERE nombre = 'Admin' RETURNING id INTO STRICT propietario;
    INSERT INTO public.usuarios(nombre, correo, contrasena_hash, rol_id)
        SELECT 'Otro propietario sintético', 'legacy2@example.test', 'sin-autenticacion', id
        FROM public.roles WHERE nombre = 'Admin' RETURNING id INTO STRICT otro;
    INSERT INTO public.legacy_lote(id, propietario_id, fuente, sha256, tamano_bytes)
        VALUES (lote, propietario, 'EXCEL', huella, 100),
               (lote_ajeno, otro, 'EXCEL', huella, 100);
    PERFORM pg_temp.esperar_error(format(
        'INSERT INTO public.legacy_lote(id,propietario_id,fuente,sha256,tamano_bytes)
        VALUES (%L,%s,%L,%L,100)', '00000000-0000-4000-8000-000000000003', propietario, 'EXCEL', huella), '23505');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_lote SET sha256 = decode(%L,%L) WHERE id=%L',
        'aa','hex',lote), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_lote SET estado=%L WHERE id=%L','ACTIVO',lote), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_lote SET estado=%L WHERE id=%L','EXPIRADO',lote), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_lote SET propietario_id=-1 WHERE id=%L',lote), '23503');

    sentencia := 'INSERT INTO public.legacy_analisis(lote_id,numero,version_lector,version_reglas,
        huella_configuracion,actor_id,archivo_valido,total_filas,filas_v_elegibles,filas_v_invalidas,
        filas_f_excluidas,filas_f_invalidas,filas_indicador_invalido,motivo_reproceso,errores_f)
        VALUES (%L,%s,%L,%L,%L,%s,true,%s,1,1,1,1,1,%L,%L)';
    EXECUTE format(sentencia,lote,1,'1.1','1',huella,propietario,5,NULL,'{"DUPLICATE_OR_AMBIGUOUS_CODE":1}')
        || ' RETURNING id' INTO analisis;
    EXECUTE format(sentencia,lote,2,'1.1','2',huella,propietario,5,'REGLAS_NUEVAS','{}')
        || ' RETURNING id' INTO reproceso;
    PERFORM pg_temp.esperar_error(format(sentencia,lote,3,'1.1','2',huella,propietario,5,'REGLAS_NUEVAS','{}'), '23505');
    PERFORM pg_temp.esperar_error(format(sentencia,lote,3,'1.1','3',huella,propietario,6,'REGLAS_NUEVAS','{}'), '23514');
    PERFORM pg_temp.esperar_error(format(sentencia,lote,3,'1.1','3',huella,propietario,5,NULL,'{}'), '23514');

    INSERT INTO public.legacy_operacion_origen
        (analisis_id,fila_excel,validacion,cod_opera_original,cod_opera_normalizado,
         codcre_mig,mon_aproba,cap_mora,fch_ultpag,presencia,literales_origen)
        VALUES (analisis,2,'ELIGIBLE','00017','00017','00009',125.1234567890123456789,0.0000,'2026-11-23',
            '{"mon_aproba":"PRESENT","cap_mora":"EXPLICIT_ZERO","monto_cuot":"EMPTY_CELL"}','{"cap_mora":"0,0000"}'),
               (analisis,3,'INVALID','00017','00017',NULL,NULL,NULL,NULL,'{"cap_mora":"INVALID"}','{"cap_mora":"?"}'),
               (reproceso,2,'ELIGIBLE','00017','00017',NULL,NULL,NULL,NULL,'{}','{}');
    IF NOT EXISTS (SELECT FROM public.legacy_operacion_origen WHERE analisis_id=analisis AND fila_excel=2
        AND cod_opera_original='00017' AND codcre_mig='00009' AND mon_aproba=125.1234567890123456789
        AND cap_mora=0 AND scale(cap_mora)=4 AND monto_cuot IS NULL AND fch_ultpag=DATE '2026-11-23'
        AND modalidad='UNKNOWN') THEN
        RAISE EXCEPTION 'No se conservó la observación de origen';
    END IF;
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_operacion_origen SET en_ejecuc=%L WHERE analisis_id=%s','F',analisis), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_operacion_origen SET modalidad=%L WHERE analisis_id=%s','GROUP',analisis), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_operacion_origen SET cap_mora=%L WHERE analisis_id=%s','NaN',analisis), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_operacion_origen SET presencia=%L WHERE analisis_id=%s',
        '{"cap_mora":"OTRO"}',analisis), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_operacion_origen SET literales_origen=%L WHERE analisis_id=%s',
        '{"des_client":"dato duplicado"}',analisis), '23514');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_operacion_origen SET fila_excel=2 WHERE analisis_id=%s AND fila_excel=3',
        analisis), '23505');

    INSERT INTO public.legacy_incidencia(analisis_id,fila_excel,clase,severidad,codigo)
        VALUES (analisis,NULL,'VALIDACION','WARNING','UNKNOWN_COLUMN'),
               (analisis,3,'BLOQUEO','ERROR','AMBIGUOUS_OPERATION');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_incidencia SET analisis_id=%s WHERE fila_excel=3',
        reproceso), '23503');
    INSERT INTO public.legacy_revision(analisis_id,fila_excel,estado) VALUES (analisis,2,'PENDIENTE');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_revision SET version=-1', '23514');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_revision SET estado=''APROBADA''', '23514');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_revision SET estado=''REVISADA''', '23514');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_revision SET fila_excel=99', '23503');
    INSERT INTO public.legacy_evento(lote_id,analisis_id,fila_excel,actor_id,accion)
        VALUES (lote,analisis,2,propietario,'CONSULTAR_DETALLE');
    PERFORM pg_temp.esperar_error(format('UPDATE public.legacy_evento SET lote_id=%L',lote_ajeno), '23503');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_evento SET fila_excel=99', '23503');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_evento SET analisis_id=NULL', '23514');
    PERFORM pg_temp.esperar_error('UPDATE public.legacy_evento SET version_anterior=1,version_nueva=3', '23514');

    BEGIN
        UPDATE public.legacy_revision SET version=1;
        INSERT INTO public.legacy_evento(lote_id,analisis_id,fila_excel,actor_id,accion)
            VALUES (lote,analisis,99,propietario,'CONSULTAR_DETALLE');
    EXCEPTION WHEN foreign_key_violation THEN
        IF (SELECT version FROM public.legacy_revision WHERE analisis_id=analisis AND fila_excel=2) <> 0 THEN
            RAISE EXCEPTION 'La actualización sobrevivió al rollback';
        END IF;
    END;
    RAISE NOTICE 'Legacy 3B.1: restricciones, precisión, identidades, reproceso y rollback verificados';
END $$;
ROLLBACK;
