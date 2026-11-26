-- Fixture 3C.4C. No forma parte de las migraciones ni del JAR.
BEGIN;
DO $$
BEGIN
    IF session_user <> 'legacy_fixture' OR current_database() !~ '^legacy3c3a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::int / 10000 <> 17
       OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet OR inet_server_port() IN (5432,5433)
       OR NOT EXISTS (SELECT 1 FROM legacy_test.purga_entorno
            WHERE iniciado_en=pg_postmaster_start_time() AND puerto=inet_server_port()) THEN
        RAISE EXCEPTION 'LAB_OUTBOX_DESTINO_INVALIDO';
    END IF;
END $$;

CREATE ROLE legacy_4c_publicador LOGIN NOINHERIT PASSWORD :'password_publicador';
CREATE SCHEMA legacy_4c;
REVOKE ALL ON SCHEMA legacy_4c FROM PUBLIC;
GRANT USAGE ON SCHEMA legacy_4c TO legacy_4a_propietario, legacy_4c_publicador;
-- Permite probar que el publicador carece de EXECUTE aun con acceso al esquema.
GRANT USAGE ON SCHEMA legacy_4a TO legacy_4c_publicador;

CREATE TABLE legacy_4c.outbox (
    evento_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    clave_ejecucion uuid NOT NULL UNIQUE REFERENCES public.legacy_evidencia_disposicion(clave_ejecucion),
    disposicion_ref uuid NOT NULL UNIQUE,
    lote_ref uuid NOT NULL UNIQUE,
    tipo text NOT NULL DEFAULT 'DISPOSICION_CONFIRMADA' CHECK (tipo='DISPOSICION_CONFIRMADA'),
    version smallint NOT NULL DEFAULT 1 CHECK (version=1),
    confirmada_en timestamptz NOT NULL,
    version_politica varchar(40) NOT NULL CHECK (version_politica ~ '^[A-Z][A-Z0-9_]*$'),
    resultado varchar(12) NOT NULL CHECK (resultado='CONFIRMADA'),
    lotes_eliminados bigint NOT NULL CHECK (lotes_eliminados=1),
    analisis_eliminados bigint NOT NULL CHECK (analisis_eliminados>=0),
    operaciones_eliminadas bigint NOT NULL CHECK (operaciones_eliminadas>=0),
    incidencias_eliminadas bigint NOT NULL CHECK (incidencias_eliminadas>=0),
    revisiones_eliminadas bigint NOT NULL CHECK (revisiones_eliminadas>=0),
    eventos_preparacion_eliminados bigint NOT NULL CHECK (eventos_preparacion_eliminados>=0),
    recibo_hash varchar(64) CHECK (recibo_hash ~ '^[0-9a-f]{64}$'),
    publicado_en timestamptz,
    estado text GENERATED ALWAYS AS
        (CASE WHEN recibo_hash IS NULL THEN 'PENDIENTE' ELSE 'PUBLICADO' END) STORED,
    CHECK ((recibo_hash IS NULL) = (publicado_en IS NULL))
);
GRANT INSERT ON legacy_4c.outbox TO legacy_4a_propietario;
GRANT SELECT ON legacy_4c.outbox TO legacy_4c_publicador;
GRANT UPDATE (recibo_hash) ON legacy_4c.outbox TO legacy_4c_publicador;

CREATE FUNCTION legacy_4c.capturar_confirmacion() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,pg_temp AS $$
BEGIN
    IF session_user <> 'legacy_4a_ejecutor' OR current_user <> 'legacy_4a_propietario'
       OR NEW.ejecutor_tecnico <> 'legacy_4a_ejecutor' THEN
        RAISE EXCEPTION 'LAB_OUTBOX_IDENTIDAD_INVALIDA' USING ERRCODE='42501';
    END IF;
    IF current_setting('legacy_test.fallo_outbox', true) = 'on' THEN
        RAISE EXCEPTION 'LAB_OUTBOX_FALLO_INDUCIDO' USING ERRCODE='23514';
    END IF;
    INSERT INTO legacy_4c.outbox (clave_ejecucion,disposicion_ref,lote_ref,confirmada_en,version_politica,resultado,
        lotes_eliminados,analisis_eliminados,operaciones_eliminadas,incidencias_eliminadas,revisiones_eliminadas,
        eventos_preparacion_eliminados)
    VALUES (NEW.clave_ejecucion,NEW.disposicion_ref,NEW.lote_ref,NEW.confirmada_en,NEW.version_politica,NEW.resultado,
        NEW.lotes_eliminados,NEW.analisis_eliminados,NEW.operaciones_eliminadas,NEW.incidencias_eliminadas,
        NEW.revisiones_eliminadas,NEW.eventos_preparacion_eliminados);
    RETURN NULL;
END;
$$;
REVOKE ALL ON FUNCTION legacy_4c.capturar_confirmacion() FROM PUBLIC;
CREATE TRIGGER legacy_4c_outbox_confirmacion AFTER INSERT ON public.legacy_evidencia_disposicion
    FOR EACH ROW EXECUTE FUNCTION legacy_4c.capturar_confirmacion();

CREATE FUNCTION legacy_4c.confirmacion_inmutable() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,pg_temp AS $$
BEGIN
    IF OLD.recibo_hash IS NOT NULL OR NEW.recibo_hash IS NULL THEN
        RAISE EXCEPTION 'LAB_OUTBOX_CONFIRMACION_INMUTABLE' USING ERRCODE='55000';
    END IF;
    NEW.publicado_en := clock_timestamp();
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION legacy_4c.confirmacion_inmutable() FROM PUBLIC;
CREATE TRIGGER legacy_4c_outbox_confirmacion_inmutable BEFORE UPDATE ON legacy_4c.outbox
    FOR EACH ROW EXECUTE FUNCTION legacy_4c.confirmacion_inmutable();
COMMIT;
