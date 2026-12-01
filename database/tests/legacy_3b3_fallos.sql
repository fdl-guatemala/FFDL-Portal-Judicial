-- Fixture de integración. Aplicar después de 009, solo en el PostgreSQL desechable.
BEGIN;
DO $$
BEGIN
    IF current_database() !~ '^legacy3b3_[0-9a-f]{12}$' THEN
        RAISE EXCEPTION 'Base de prueba no autorizada';
    END IF;
END $$;
-- Misma identidad principal que el ensayo HTTP, separada del escritor financiero.
GRANT SELECT ON public.usuarios, public.roles TO legacy_auth;
GRANT UPDATE (nombre) ON public.usuarios TO legacy_auth;
CREATE SCHEMA legacy_test;
CREATE FUNCTION legacy_test.fallar_insercion() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF current_setting('legacy_test.fallo', true) = TG_TABLE_NAME THEN
        RAISE EXCEPTION 'Fallo sintético de %', TG_TABLE_NAME USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER legacy_test_fallo BEFORE INSERT ON public.legacy_operacion_origen
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_insercion();
CREATE TRIGGER legacy_test_fallo BEFORE INSERT ON public.legacy_incidencia
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_insercion();
CREATE TRIGGER legacy_test_fallo BEFORE INSERT ON public.legacy_revision
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_insercion();
CREATE TRIGGER legacy_test_fallo BEFORE INSERT ON public.legacy_evento
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_insercion();
COMMIT;
