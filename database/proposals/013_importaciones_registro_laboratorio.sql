-- 7A only. Disposable database name is checked before any DDL.
BEGIN;
DO $$ BEGIN
    IF current_database() !~ '^importaciones7a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::integer / 10000 <> 17 THEN
        RAISE EXCEPTION 'Se requiere PostgreSQL 17 desechable de Importaciones 7A';
    END IF;
END $$;

CREATE ROLE historico7a_contador NOLOGIN;
CREATE ROLE historico7a_bloqueo NOLOGIN;
CREATE SCHEMA historico7a;
REVOKE ALL ON SCHEMA historico7a FROM PUBLIC;
GRANT USAGE ON SCHEMA historico7a TO historico7a_contador, historico7a_bloqueo;

CREATE TABLE historico7a.revision (
    catalogo text PRIMARY KEY,
    valor bigint NOT NULL DEFAULT 0 CHECK (valor >= 0)
);
INSERT INTO historico7a.revision(catalogo) VALUES
    ('estados'), ('juzgados'), ('oficiales'), ('tipos_garantia'), ('tipos_juicio');
GRANT SELECT ON historico7a.revision TO historico7a_contador;
GRANT UPDATE (valor) ON historico7a.revision TO historico7a_contador;

CREATE FUNCTION historico7a.incrementar() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF TG_TABLE_SCHEMA <> 'public' THEN RAISE EXCEPTION 'Esquema no permitido'; END IF;
    UPDATE historico7a.revision SET valor = valor + 1 WHERE catalogo = TG_TABLE_NAME;
    IF NOT FOUND THEN RAISE EXCEPTION 'Falta revision'; END IF;
    RETURN NULL;
END $$;
ALTER FUNCTION historico7a.incrementar() OWNER TO historico7a_contador;
REVOKE ALL ON FUNCTION historico7a.incrementar() FROM PUBLIC;
DO $$ DECLARE nombre text;
BEGIN
    FOR nombre IN SELECT catalogo FROM historico7a.revision ORDER BY catalogo LOOP
        EXECUTE format('CREATE TRIGGER historico7a_revision AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE
          ON public.%I FOR EACH STATEMENT EXECUTE FUNCTION historico7a.incrementar()', nombre);
        EXECUTE format('ALTER TABLE public.%I ENABLE ALWAYS TRIGGER historico7a_revision', nombre);
        EXECUTE format('GRANT MAINTAIN ON public.%I TO historico7a_bloqueo', nombre);
    END LOOP;
END $$;
GRANT MAINTAIN ON public.sucursales, public.usuarios, public.roles TO historico7a_bloqueo;

CREATE FUNCTION historico7a.bloquear(nombre text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp SET lock_timeout = '250ms'
AS $$
BEGIN
    IF nombre IS NULL OR nombre NOT IN ('estados','juzgados','oficiales','tipos_garantia','tipos_juicio')
        OR current_setting('transaction_isolation') <> 'read committed' THEN
        RAISE EXCEPTION 'Catalogo o aislamiento no permitido';
    END IF;
    LOCK TABLE public.roles, public.sucursales, public.usuarios IN SHARE MODE;
    EXECUTE format('LOCK TABLE public.%I IN SHARE MODE', nombre);
    IF NOT EXISTS (SELECT 1 FROM pg_trigger
        WHERE tgrelid = to_regclass(format('public.%I', nombre)) AND tgname = 'historico7a_revision'
          AND tgenabled = 'A' AND tgfoid = 'historico7a.incrementar()'::regprocedure) THEN
        RAISE EXCEPTION 'Disparador de continuidad ausente';
    END IF;
END $$;
ALTER FUNCTION historico7a.bloquear(text) OWNER TO historico7a_bloqueo;
REVOKE ALL ON FUNCTION historico7a.bloquear(text) FROM PUBLIC;

CREATE TABLE historico7a.propuesta (
    id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    referencia uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    grupo char(64) NOT NULL CHECK (grupo ~ '^[0-9a-f]{64}$'),
    archivo char(64) NOT NULL CHECK (archivo ~ '^[0-9a-f]{64}$'),
    literal char(64) NOT NULL CHECK (literal ~ '^[0-9a-f]{64}$'),
    catalogo text NOT NULL REFERENCES historico7a.revision(catalogo),
    destino int NOT NULL CHECK (destino > 0),
    generacion uuid NOT NULL,
    revision bigint NOT NULL CHECK (revision >= 0),
    version_huella text NOT NULL CHECK (version_huella = 'sha256-v1'),
    huella_catalogo char(64) NOT NULL CHECK (huella_catalogo ~ '^[0-9a-f]{64}$'),
    huella_destino char(64) NOT NULL CHECK (huella_destino ~ '^[0-9a-f]{64}$'),
    estado text NOT NULL DEFAULT 'PROPOSED',
    version int NOT NULL DEFAULT 0,
    CHECK ((estado = 'PROPOSED' AND version = 0)
        OR (estado IN ('APPROVED','REJECTED') AND version = 1)
        OR (estado = 'REVOKED' AND version = 2))
);
CREATE INDEX propuesta_grupo_idx ON historico7a.propuesta(grupo, id DESC);

CREATE TABLE historico7a.celda (
    propuesta_id int NOT NULL REFERENCES historico7a.propuesta(id),
    referencia char(64) NOT NULL CHECK (referencia ~ '^[0-9a-f]{64}$'),
    sucursal_id int NOT NULL CHECK (sucursal_id > 0),
    codigo_sucursal varchar(10) NOT NULL CHECK (codigo_sucursal <> ''),
    PRIMARY KEY (propuesta_id, referencia)
);

CREATE TABLE historico7a.evento (
    propuesta_id int NOT NULL REFERENCES historico7a.propuesta(id),
    version int NOT NULL,
    estado text NOT NULL,
    actor_id int NOT NULL CHECK (actor_id > 0),
    solicitud uuid NOT NULL,
    huella_solicitud char(64) NOT NULL CHECK (huella_solicitud ~ '^[0-9a-f]{64}$'),
    motivo text NOT NULL CHECK (length(btrim(motivo)) BETWEEN 1 AND 300),
    fecha timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (propuesta_id, version),
    UNIQUE (actor_id, solicitud),
    CHECK ((estado = 'PROPOSED' AND version = 0)
        OR (estado IN ('APPROVED','REJECTED') AND version = 1)
        OR (estado = 'REVOKED' AND version = 2))
);
COMMIT;
