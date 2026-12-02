-- Ejecutar con psql -X -v ON_ERROR_STOP=1 y variables sintéticas de laboratorio.
-- Requiere una instancia PostgreSQL desechable nueva y las migraciones 009 a 011.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3c3a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::int / 10000 <> 17
       OR inet_server_addr() <> '127.0.0.1'::inet OR inet_server_port() IN (5432, 5433)
       OR session_user <> 'legacy_fixture' THEN
        RAISE EXCEPTION 'Destino de prueba de purga no autorizado';
    END IF;
END $$;
CREATE ROLE legacy_purga_test LOGIN NOINHERIT PASSWORD :'password_ejecutor';
CREATE ROLE legacy_purga_fixture LOGIN NOINHERIT PASSWORD :'password_fixture';
CREATE SCHEMA legacy_test;
REVOKE ALL ON SCHEMA legacy_test FROM PUBLIC;
GRANT USAGE ON SCHEMA legacy_test TO legacy_purga_test, legacy_purga_fixture;
CREATE TABLE legacy_test.purga_entorno (
    testigo uuid PRIMARY KEY,
    iniciado_en timestamptz NOT NULL,
    puerto integer NOT NULL
);
INSERT INTO legacy_test.purga_entorno VALUES (:'testigo', pg_postmaster_start_time(), inet_server_port());
CREATE TABLE legacy_test.purga_autorizada (
    lote_ref uuid PRIMARY KEY,
    clave_ejecucion uuid NOT NULL UNIQUE,
    retirar_eventos_009 boolean NOT NULL
);
GRANT SELECT ON legacy_test.purga_entorno TO legacy_purga_test, legacy_purga_fixture;
GRANT SELECT ON legacy_test.purga_autorizada TO legacy_purga_test;
GRANT INSERT ON legacy_test.purga_autorizada TO legacy_purga_fixture;

INSERT INTO public.usuarios (nombre, correo, contrasena_hash, rol_id, activo)
SELECT 'Sintetico', x.correo, 'sin-autenticacion', r.id, true
FROM (VALUES ('purga1@example.test'), ('purga2@example.test')) x(correo)
JOIN public.roles r ON r.nombre='Admin' ORDER BY x.correo;

GRANT DELETE ON public.legacy_lote, public.legacy_analisis, public.legacy_operacion_origen,
    public.legacy_incidencia, public.legacy_revision, public.legacy_evento TO legacy_purga_test;
-- PostgreSQL requiere UPDATE en alguna columna para SELECT FOR UPDATE.
GRANT UPDATE (id) ON public.legacy_lote TO legacy_purga_test;
GRANT SELECT (id, retener_hasta, estado) ON public.legacy_lote TO legacy_purga_test;
GRANT SELECT (id, lote_id) ON public.legacy_analisis TO legacy_purga_test;
GRANT SELECT (analisis_id) ON public.legacy_operacion_origen, public.legacy_incidencia, public.legacy_revision
    TO legacy_purga_test;
GRANT SELECT (lote_id, accion) ON public.legacy_evento TO legacy_purga_test;
GRANT SELECT (id, version_politica, revisor_id, revisada_en, lote_id, lote_ref, clave_ejecucion,
              estado, resultado, programada_para) ON public.legacy_disposicion TO legacy_purga_test;
GRANT SELECT (disposicion_id, accion, actor_id, fecha, comando_id) ON public.legacy_disposicion_evento
    TO legacy_purga_test;
GRANT SELECT (disposicion_id, estado) ON public.legacy_suspension TO legacy_purga_test;
GRANT SELECT, INSERT ON public.legacy_evidencia_disposicion TO legacy_purga_test;

GRANT SELECT, INSERT ON public.legacy_lote, public.legacy_analisis, public.legacy_operacion_origen,
    public.legacy_incidencia, public.legacy_revision, public.legacy_evento,
    public.legacy_disposicion, public.legacy_disposicion_evento, public.legacy_suspension TO legacy_purga_fixture;
GRANT UPDATE (id) ON public.legacy_lote TO legacy_purga_fixture;
GRANT UPDATE ON public.legacy_disposicion, public.legacy_suspension TO legacy_purga_fixture;
GRANT SELECT ON public.legacy_evidencia_disposicion TO legacy_purga_fixture;
GRANT USAGE ON SEQUENCE public.legacy_analisis_id_seq, public.legacy_incidencia_id_seq, public.legacy_evento_id_seq
    TO legacy_purga_fixture;

CREATE FUNCTION legacy_test.fallar_purga() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF current_setting('legacy_test.fallo_purga', true) = TG_TABLE_NAME THEN
        RAISE EXCEPTION 'Fallo sintetico de purga' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER fallar_purga BEFORE DELETE ON public.legacy_analisis
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_purga();
CREATE TRIGGER fallar_purga BEFORE INSERT ON public.legacy_evidencia_disposicion
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_purga();
COMMIT;
