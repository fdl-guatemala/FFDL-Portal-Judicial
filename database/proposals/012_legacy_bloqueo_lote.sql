-- BORRADOR 3D.6. Solo PostgreSQL 17 desechable. Fuera del directorio de migraciones.
-- Requiere 009–011, roles sintéticos del laboratorio y testigo del proceso actual.
-- La versión operativa requiere aprobación de identidad, ACL y orden de despliegue.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

SELECT pg_catalog.set_config('legacy_lab.testigo', :'testigo', true);
DO $$
BEGIN
    IF current_database() !~ '^legacy3d1_[0-9a-f]{12}$'
        OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
        OR inet_server_port() IN (5432, 5433)
        OR current_setting('server_version_num')::int / 10000 <> 17
        OR NOT EXISTS (
            SELECT 1 FROM legacy_test.preparacion_api
            WHERE testigo = current_setting('legacy_lab.testigo')::uuid
                AND iniciado_en = pg_postmaster_start_time()
        )
        OR to_regclass('public.legacy_lote') IS NULL
        OR to_regclass('public.legacy_disposicion') IS NULL
        OR to_regclass('public.legacy_evidencia_disposicion') IS NULL THEN
        RAISE EXCEPTION 'Destino desechable no verificado';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_roles r
        WHERE r.rolname = 'legacy_writer' AND r.rolcanlogin
            AND NOT (r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolreplication OR r.rolbypassrls)
            AND NOT EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member = r.oid)
    ) THEN
        RAISE EXCEPTION 'Identidad escritora no autorizada';
    END IF;
END $$;

CREATE ROLE legacy_bloqueo_lote NOLOGIN NOINHERIT NOSUPERUSER
    NOCREATEROLE NOCREATEDB NOREPLICATION NOBYPASSRLS;
CREATE SCHEMA legacy_privado;
REVOKE ALL ON SCHEMA legacy_privado FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO legacy_bloqueo_lote;
GRANT SELECT (id, propietario_id, fuente, sha256, estado, retener_hasta),
    UPDATE (id) ON public.legacy_lote TO legacy_bloqueo_lote;
GRANT USAGE, CREATE ON SCHEMA legacy_privado TO legacy_bloqueo_lote;

CREATE FUNCTION legacy_privado.bloquear_lote_excel(actor integer, huella bytea)
RETURNS TABLE (id uuid, estado varchar, retener_hasta timestamptz)
LANGUAGE plpgsql VOLATILE PARALLEL UNSAFE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
SET lock_timeout = '3s'
AS $$
BEGIN
    IF session_user <> 'legacy_writer' THEN
        RAISE insufficient_privilege USING MESSAGE = 'Identidad financiera no autorizada';
    END IF;
    IF actor IS NULL OR actor <= 0 OR huella IS NULL OR pg_catalog.octet_length(huella) <> 32 THEN
        RETURN;
    END IF;
    RETURN QUERY SELECT l.id, l.estado, l.retener_hasta
        FROM public.legacy_lote AS l
        WHERE l.propietario_id = actor AND l.fuente = 'EXCEL' AND l.sha256 = huella
        FOR UPDATE OF l;
END $$;

ALTER FUNCTION legacy_privado.bloquear_lote_excel(integer, bytea) OWNER TO legacy_bloqueo_lote;
REVOKE CREATE ON SCHEMA legacy_privado FROM legacy_bloqueo_lote;
REVOKE ALL ON FUNCTION legacy_privado.bloquear_lote_excel(integer, bytea) FROM PUBLIC;
GRANT USAGE ON SCHEMA legacy_privado TO legacy_writer;
GRANT EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(integer, bytea) TO legacy_writer;
REVOKE UPDATE (id) ON public.legacy_lote FROM legacy_writer;

DO $$
BEGIN
    IF has_any_column_privilege('legacy_writer', 'public.legacy_lote', 'UPDATE')
        OR NOT has_function_privilege('legacy_writer', 'legacy_privado.bloquear_lote_excel(integer,bytea)', 'EXECUTE')
        OR has_schema_privilege('legacy_writer', 'legacy_privado', 'CREATE')
        OR has_schema_privilege('legacy_bloqueo_lote', 'legacy_privado', 'CREATE')
        OR pg_has_role('legacy_writer', 'legacy_bloqueo_lote', 'MEMBER')
        OR EXISTS (
            SELECT 1 FROM pg_proc p, LATERAL aclexplode(p.proacl) a
            WHERE p.oid = 'legacy_privado.bloquear_lote_excel(integer,bytea)'::regprocedure
                AND a.privilege_type = 'EXECUTE'
                AND a.grantee NOT IN (p.proowner, 'legacy_writer'::regrole::oid)
        )
    THEN
        RAISE EXCEPTION 'Privilegios inesperados tras instalar el bloqueo';
    END IF;
END $$;
COMMIT;

-- Reversión posterior al COMMIT. Apagar el guardado, drenar conexiones y revertir
-- el selector JDBC en el mismo cambio. Retirar EXECUTE, eliminar solo esta función
-- y el esquema vacío sin CASCADE, revocar los grants de tabla y esquema public al
-- dueño técnico y retirarlo tras revisar dependencias. Mantener UPDATE revocado.
-- El mecanismo anterior solo puede reactivarse con una excepción aprobada.
