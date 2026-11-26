-- Synthetic catalogs only. Installed by importaciones_6b_laboratorio.ps1.
BEGIN;
CREATE ROLE i6b_mecanismo NOLOGIN;
CREATE ROLE i6b_bloqueo NOLOGIN;
CREATE ROLE i6b_lector LOGIN;
CREATE ROLE i6b_escritor LOGIN;
CREATE SCHEMA i6b;
REVOKE ALL ON SCHEMA i6b FROM PUBLIC;
GRANT USAGE ON SCHEMA i6b TO i6b_mecanismo, i6b_bloqueo, i6b_lector, i6b_escritor;

CREATE TABLE i6b.juzgados (id int PRIMARY KEY, nombre varchar(150) NOT NULL UNIQUE);
CREATE TABLE i6b.estados (LIKE public.estados INCLUDING ALL);
CREATE TABLE i6b.oficiales (LIKE public.oficiales INCLUDING ALL);
CREATE TABLE i6b.tipos_garantia (LIKE public.tipos_garantia INCLUDING ALL);
CREATE TABLE i6b.tipos_juicio (LIKE public.tipos_juicio INCLUDING ALL);
CREATE TABLE i6b.revision (
    catalogo text PRIMARY KEY,
    valor bigint NOT NULL DEFAULT 0 CHECK (valor >= 0)
);
INSERT INTO i6b.revision(catalogo) VALUES
    ('estados'), ('juzgados'), ('oficiales'), ('tipos_garantia'), ('tipos_juicio');
GRANT SELECT ON i6b.revision TO i6b_mecanismo, i6b_lector;
GRANT UPDATE (valor) ON i6b.revision TO i6b_mecanismo;

CREATE FUNCTION i6b.incrementar() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF TG_TABLE_SCHEMA <> 'i6b' THEN
        RAISE EXCEPTION 'Catalogo fuera del laboratorio';
    END IF;
    UPDATE i6b.revision SET valor = valor + 1 WHERE catalogo = TG_TABLE_NAME;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Catalogo sin revision';
    END IF;
    RETURN NULL;
END;
$$;
ALTER FUNCTION i6b.incrementar() OWNER TO i6b_mecanismo;
REVOKE ALL ON FUNCTION i6b.incrementar() FROM PUBLIC;

DO $$
DECLARE nombre text;
BEGIN
    FOR nombre IN SELECT catalogo FROM i6b.revision ORDER BY catalogo LOOP
        EXECUTE format('CREATE TRIGGER revisar AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE
            ON i6b.%I FOR EACH STATEMENT EXECUTE FUNCTION i6b.incrementar()', nombre);
        EXECUTE format('ALTER TABLE i6b.%I ENABLE ALWAYS TRIGGER revisar', nombre);
        EXECUTE format('GRANT SELECT ON i6b.%I TO i6b_lector', nombre);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON i6b.%I TO i6b_escritor', nombre);
        EXECUTE format('GRANT MAINTAIN ON i6b.%I TO i6b_bloqueo', nombre);
    END LOOP;
END;
$$;

CREATE FUNCTION i6b.bloquear(nombre text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
SET lock_timeout = '250ms'
AS $$
BEGIN
    IF nombre IS NULL OR nombre NOT IN ('estados','juzgados','oficiales','tipos_garantia','tipos_juicio') THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Catalogo no permitido';
    END IF;
    IF current_setting('transaction_isolation') <> 'read committed' THEN
        RAISE EXCEPTION USING ERRCODE = '25000', MESSAGE = 'La revalidacion exige READ COMMITTED';
    END IF;
    EXECUTE format('LOCK TABLE i6b.%I IN SHARE MODE', nombre);
END;
$$;
ALTER FUNCTION i6b.bloquear(text) OWNER TO i6b_bloqueo;
REVOKE ALL ON FUNCTION i6b.bloquear(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION i6b.bloquear(text) TO i6b_lector;

-- Lab witness for the 'estados' catalog, using the existing sha256-v1 framing.
CREATE VIEW i6b.evidencia_estado AS
WITH prefijo AS (SELECT convert_to('sha256-v1','UTF8') || decode('00','hex') AS version,
                        decode('00','hex') AS separador),
registros AS (
    SELECT id, encode(sha256(version || convert_to('record','UTF8') || separador ||
        convert_to('estados','UTF8') || separador ||
        convert_to(id || ':' ||
            (length(nombre) + regexp_count(nombre, U&'[\+010000-\+10FFFF]')) || ':' ||
            nombre || CASE WHEN es_final THEN '1' ELSE '0' END, 'UTF8')), 'hex') AS huella
    FROM i6b.estados CROSS JOIN prefijo
)
SELECT valor AS revision,
    encode(sha256(version || convert_to('catalog','UTF8') || separador ||
        convert_to('estados','UTF8') || separador ||
        convert_to(coalesce((SELECT string_agg(huella, '' ORDER BY id) FROM registros), ''), 'UTF8')), 'hex') AS catalogo,
    (SELECT huella FROM registros WHERE id = 1) AS registro
FROM i6b.revision CROSS JOIN prefijo WHERE catalogo = 'estados';
GRANT SELECT ON i6b.evidencia_estado TO i6b_lector;
INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (1, 'Estado sintetico');
COMMIT;
