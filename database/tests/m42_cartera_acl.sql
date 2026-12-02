-- SOLO laboratorio M4.2, PostgreSQL desechable. No ejecutar en la base habitual.
-- Complementa schema.sql con las identidades separadas de AT7; sin contraseñas.
BEGIN;
DO $$
BEGIN
    IF current_database() <> 'm42_aislado'
        OR current_setting('server_version_num')::int / 10000 <> 17 THEN
        RAISE EXCEPTION 'Destino de laboratorio M4.2 no autorizado';
    END IF;
END $$;
CREATE ROLE legacy_writer LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
CREATE ROLE legacy_auth LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
CREATE ROLE legacy_bloqueo_lote NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA legacy_privado;
REVOKE ALL ON SCHEMA legacy_privado FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO legacy_writer, legacy_auth, legacy_bloqueo_lote;
GRANT USAGE ON SCHEMA legacy_privado TO legacy_writer, legacy_bloqueo_lote;
GRANT SELECT ON public.usuarios, public.roles, public.sucursales TO legacy_auth;
-- SELECT FOR SHARE requiere UPDATE, acotado a id; el servicio nunca escribe cuentas.
GRANT UPDATE(id) ON public.usuarios TO legacy_auth;
GRANT SELECT, INSERT ON public.legacy_lote, public.legacy_analisis, public.legacy_operacion_origen,
    public.legacy_incidencia, public.legacy_revision, public.legacy_evento, public.legacy_publicacion_cartera TO legacy_writer;
GRANT UPDATE(version,lote_id,analisis_id) ON public.legacy_publicacion_cartera TO legacy_writer;
GRANT USAGE ON SEQUENCE public.legacy_analisis_id_seq, public.legacy_incidencia_id_seq,
    public.legacy_evento_id_seq TO legacy_writer;
GRANT SELECT(id,propietario_id,fuente,sha256,estado,retener_hasta), UPDATE(id)
    ON public.legacy_lote TO legacy_bloqueo_lote;
GRANT CREATE ON SCHEMA legacy_privado TO legacy_bloqueo_lote;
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
ALTER FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea) OWNER TO legacy_bloqueo_lote;
REVOKE CREATE ON SCHEMA legacy_privado FROM legacy_bloqueo_lote;
REVOKE ALL ON FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea) TO legacy_writer;
GRANT SELECT(sucursal_id) ON public.legacy_lote TO legacy_bloqueo_lote;
GRANT CREATE ON SCHEMA legacy_privado TO legacy_bloqueo_lote;
CREATE FUNCTION legacy_privado.bloquear_lote_cartera(sucursal integer, lote uuid)
RETURNS TABLE (id uuid, estado varchar, retener_hasta timestamptz)
LANGUAGE plpgsql VOLATILE PARALLEL UNSAFE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
SET lock_timeout = '3s'
AS $$
BEGIN
    IF session_user <> 'legacy_writer' THEN
        RAISE insufficient_privilege USING MESSAGE = 'Identidad financiera no autorizada';
    END IF;
    IF sucursal IS NULL OR sucursal <= 0 OR lote IS NULL THEN
        RETURN;
    END IF;
    RETURN QUERY SELECT l.id, l.estado, l.retener_hasta
        FROM public.legacy_lote AS l
        WHERE l.sucursal_id = sucursal AND l.fuente = 'CARTERA' AND l.id = lote
        FOR UPDATE OF l;
END $$;
ALTER FUNCTION legacy_privado.bloquear_lote_cartera(integer,uuid) OWNER TO legacy_bloqueo_lote;
REVOKE CREATE ON SCHEMA legacy_privado FROM legacy_bloqueo_lote;
REVOKE ALL ON FUNCTION legacy_privado.bloquear_lote_cartera(integer,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION legacy_privado.bloquear_lote_cartera(integer,uuid) TO legacy_writer;
-- Identidad sin lectura de datos financieros para ensayar la retirada de contenido.
CREATE ROLE m42_purga NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
GRANT USAGE ON SCHEMA public TO m42_purga;
GRANT DELETE ON public.legacy_lote, public.legacy_analisis, public.legacy_operacion_origen,
    public.legacy_incidencia, public.legacy_revision, public.legacy_evento TO m42_purga;
GRANT SELECT(id) ON public.legacy_lote TO m42_purga;
GRANT SELECT(id,lote_id) ON public.legacy_analisis TO m42_purga;
GRANT SELECT(analisis_id) ON public.legacy_operacion_origen, public.legacy_incidencia, public.legacy_revision TO m42_purga;
GRANT SELECT(lote_id,accion) ON public.legacy_evento TO m42_purga;
COMMIT;
