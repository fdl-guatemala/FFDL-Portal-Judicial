-- Complemento de legacy_3d1_api.sql, ejecutado exclusivamente en el laboratorio.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3d1_[0-9a-f]{12}$'
        OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
        OR inet_server_port() IN (5432, 5433)
        OR current_setting('server_version_num')::int / 10000 <> 17 THEN
        RAISE EXCEPTION 'Base de prueba no autorizada';
    END IF;
    EXECUTE format('REVOKE TEMP ON DATABASE %I FROM PUBLIC', current_database());
END $$;
REVOKE UPDATE (retener_hasta) ON public.legacy_lote FROM legacy_writer;
REVOKE SELECT ON public.legacy_operacion_origen, public.legacy_incidencia,
    public.legacy_revision, public.legacy_evento FROM legacy_writer;
ALTER FUNCTION legacy_test.fallar_auditoria_api() SECURITY DEFINER;
ALTER FUNCTION legacy_test.fallar_auditoria_api() SET search_path = pg_catalog, pg_temp;
REVOKE EXECUTE ON FUNCTION legacy_test.fallar_auditoria_api() FROM PUBLIC;

CREATE TABLE legacy_test.escrituras (
    id bigint GENERATED ALWAYS AS IDENTITY,
    objeto name NOT NULL,
    pid integer NOT NULL,
    transaccion xid8 NOT NULL,
    identidad name NOT NULL
);
CREATE FUNCTION legacy_test.registrar_escritura() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    INSERT INTO legacy_test.escrituras (objeto,pid,transaccion,identidad)
    VALUES (TG_TABLE_NAME,pg_backend_pid(),pg_current_xact_id(),session_user);
    RETURN NEW;
END $$;
REVOKE EXECUTE ON FUNCTION legacy_test.registrar_escritura() FROM PUBLIC;
DO $$
DECLARE
    objeto text;
BEGIN
    FOREACH objeto IN ARRAY ARRAY['legacy_lote','legacy_analisis','legacy_operacion_origen',
                                  'legacy_incidencia','legacy_revision','legacy_evento'] LOOP
        EXECUTE format('CREATE TRIGGER legacy_trace AFTER INSERT ON public.%I
            FOR EACH ROW EXECUTE FUNCTION legacy_test.registrar_escritura()', objeto);
    END LOOP;
END $$;
COMMIT;

-- Ensayo del bloqueo alternativo. Los cambios de ACL, la función y el lote se revierten.
BEGIN;
CREATE ROLE legacy_bloqueo_fixture NOLOGIN NOSUPERUSER NOCREATEROLE NOCREATEDB NOREPLICATION NOBYPASSRLS;
GRANT USAGE ON SCHEMA legacy_test TO legacy_bloqueo_fixture;
GRANT CREATE ON SCHEMA legacy_test TO legacy_bloqueo_fixture;
GRANT SELECT (id, propietario_id) ON public.legacy_lote TO legacy_bloqueo_fixture;
GRANT UPDATE (id) ON public.legacy_lote TO legacy_bloqueo_fixture;
CREATE FUNCTION legacy_test.bloquear_lote_fixture(lote uuid, propietario integer) RETURNS uuid
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    SELECT id FROM public.legacy_lote WHERE id=lote AND propietario_id=propietario FOR UPDATE
$$;
ALTER FUNCTION legacy_test.bloquear_lote_fixture(uuid,integer) OWNER TO legacy_bloqueo_fixture;
REVOKE CREATE ON SCHEMA legacy_test FROM legacy_bloqueo_fixture;
REVOKE EXECUTE ON FUNCTION legacy_test.bloquear_lote_fixture(uuid,integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION legacy_test.bloquear_lote_fixture(uuid,integer) TO legacy_writer;
REVOKE UPDATE (id) ON public.legacy_lote FROM legacy_writer;
INSERT INTO public.legacy_lote (id,propietario_id,fuente,sha256,tamano_bytes)
VALUES ('00000000-0000-0000-0000-000000000035',1,'EXCEL',decode(repeat('ab',32),'hex'),1);
SET LOCAL ROLE legacy_writer;
DO $$
DECLARE lote uuid := '00000000-0000-0000-0000-000000000035';
BEGIN
    BEGIN
        PERFORM id FROM public.legacy_lote WHERE id=lote FOR UPDATE;
        RAISE EXCEPTION 'El escritor pudo bloquear directamente';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    IF legacy_test.bloquear_lote_fixture(lote,1) IS DISTINCT FROM lote
       OR legacy_test.bloquear_lote_fixture(lote,2) IS NOT NULL THEN
        RAISE EXCEPTION 'El bloqueo restringido no respeta propietario';
    END IF;
    RAISE NOTICE 'Bloqueo restringido comprobado sin UPDATE directo del escritor';
END $$;
ROLLBACK;
