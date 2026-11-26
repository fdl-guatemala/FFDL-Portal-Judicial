-- PostgreSQL 17 desechable, después de 009–011.
-- Ejecutar como propietario del laboratorio con -v testigo=<UUID aleatorio>.
-- El rol sintético legacy_writer debe existir en este clúster desechable.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3d1_[0-9a-f]{12}$'
       OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
       OR inet_server_port() <= 1024 OR inet_server_port() IN (5432,5433)
       OR current_setting('server_version_num')::int / 10000 <> 17 THEN
        RAISE EXCEPTION 'Destino de prueba de preparación no autorizado';
    END IF;
END $$;

INSERT INTO public.usuarios(nombre,correo,contrasena_hash,rol_id,activo)
SELECT 'Sintetico', x.correo, 'sin-autenticacion', r.id, x.activo
FROM (VALUES (1,'uno@example.test','Admin',true),(2,'dos@example.test','Admin',true),
             (3,'tres@example.test','Auditoria',true),(4,'cuatro@example.test','Admin',false))
     x(orden,correo,rol,activo)
JOIN public.roles r ON r.nombre=x.rol
ORDER BY x.orden;

CREATE SCHEMA IF NOT EXISTS legacy_test;
CREATE TABLE legacy_test.preparacion_api (
    testigo uuid PRIMARY KEY,
    iniciado_en timestamptz NOT NULL
);
INSERT INTO legacy_test.preparacion_api VALUES (:'testigo'::uuid, pg_postmaster_start_time());
GRANT USAGE ON SCHEMA legacy_test TO legacy_writer;
GRANT SELECT ON legacy_test.preparacion_api TO legacy_writer;
GRANT SELECT, INSERT ON public.legacy_lote, public.legacy_analisis, public.legacy_operacion_origen,
    public.legacy_incidencia, public.legacy_revision, public.legacy_evento TO legacy_writer;
GRANT UPDATE(id,retener_hasta) ON public.legacy_lote TO legacy_writer;
GRANT USAGE ON SEQUENCE public.legacy_analisis_id_seq, public.legacy_incidencia_id_seq,
    public.legacy_evento_id_seq TO legacy_writer;

CREATE FUNCTION legacy_test.fallar_auditoria_api() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.legacy_operacion_origen
               WHERE analisis_id=NEW.analisis_id AND cod_opera_original='SINT-HTTP-ROLLBACK') THEN
        RAISE EXCEPTION 'Fallo sintético de auditoría' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER legacy_test_fallo_api BEFORE INSERT ON public.legacy_evento
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_auditoria_api();
COMMIT;
