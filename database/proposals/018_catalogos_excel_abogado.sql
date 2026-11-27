-- Propuesta para revisión. Ejecutar con psql desde el directorio generado,
-- con altas-aprobadas.csv en UTF-8 y la conexión autorizada. Ejemplo:
-- psql -X -q -v destino=NOMBRE_DE_LA_BASE_AUTORIZADA -f 018_catalogos_excel_abogado.sql
-- altas-aprobadas.csv: propuesta,celda,nombre_aprobado,evidencia
-- Celda vacía comprende todas las ocurrencias de esa propuesta. Para acotar
-- una decisión, indicar la celda de Excel (por ejemplo D2). Las referencias
-- distintas se aprueban por separado aunque compartan nombre de destino.
-- Solo escribe nombre en los cuatro catálogos existentes. La salida CSV tras
-- COMMIT es un insumo de cotejo para el registro autorizado de H2B.
-- Si falla alguna validación, el lote revierte. Si ya se confirmó, conservar
-- los registros y la salida para conciliación; el reintento devuelve los IDs.
\set ON_ERROR_STOP on
\if :{?destino}
\else
  DO $$ BEGIN RAISE EXCEPTION 'Falta indicar la base autorizada en la variable destino'; END $$;
\endif

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL search_path = pg_catalog, pg_temp;
SELECT current_database() = :'destino' AND current_setting('server_encoding') = 'UTF8' AS destino_verificado \gset
\if :destino_verificado
\else
  DO $$ BEGIN RAISE EXCEPTION 'La base o su codificacion difieren del destino indicado'; END $$;
\endif

CREATE TEMP TABLE origen_catalogo (
    archivo text NOT NULL CHECK (archivo = '58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d'),
    propuesta text NOT NULL CHECK (propuesta ~ '^PROPOSAL-[0-9]{3}$'),
    catalogo text NOT NULL CHECK (catalogo IN ('juzgados','oficiales','tipos_garantia','tipos_juicio')),
    hoja int NOT NULL CHECK (hoja = 1),
    fila int NOT NULL CHECK (fila BETWEEN 2 AND 42),
    celda text NOT NULL CHECK (celda =
        (CASE catalogo WHEN 'juzgados' THEN 'E' WHEN 'oficiales' THEN 'G'
         WHEN 'tipos_garantia' THEN 'D' WHEN 'tipos_juicio' THEN 'I' END) || fila),
    tipo_fuente text NOT NULL CHECK (tipo_fuente IN ('STRING','FORMULA')),
    literal_utf8_base64 text NOT NULL,
    PRIMARY KEY (hoja, celda)
);
CREATE TEMP TABLE altas_catalogo (
    propuesta text NOT NULL,
    celda text,
    nombre_aprobado text NOT NULL CHECK (nombre_aprobado = btrim(nombre_aprobado) AND nombre_aprobado <> ''),
    evidencia text NOT NULL CHECK (btrim(evidencia) <> '')
);
\copy pg_temp.origen_catalogo FROM 'celdas-catalogo.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')
\copy pg_temp.altas_catalogo FROM 'altas-aprobadas.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')

-- Misma clave de cotejo que HistoricalWorkbookReader para los nombres del libro.
CREATE FUNCTION pg_temp.clave_catalogo(text) RETURNS text
LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT regexp_replace(translate(normalize($1, NFD),
        'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz'), '[^a-z0-9]', '', 'g')
$$;

CREATE TEMP TABLE destinos_catalogo (
    catalogo text NOT NULL,
    nombre text NOT NULL,
    id int NOT NULL,
    PRIMARY KEY (catalogo, nombre)
);

DO $$
BEGIN
    IF (SELECT count(*) FROM pg_temp.origen_catalogo) <> 164 THEN
        RAISE EXCEPTION 'El inventario de origen debe contener las 164 celdas';
    END IF;
    IF EXISTS (
        SELECT 1 FROM pg_temp.altas_catalogo a
        WHERE NOT EXISTS (SELECT 1 FROM pg_temp.origen_catalogo o
            WHERE o.propuesta = a.propuesta AND (a.celda IS NULL OR o.celda = a.celda))
    ) THEN
        RAISE EXCEPTION 'Una autorizacion no corresponde a una celda del inventario';
    END IF;
    IF EXISTS (
        SELECT 1 FROM pg_temp.altas_catalogo a JOIN pg_temp.origen_catalogo o
          ON o.propuesta = a.propuesta AND (a.celda IS NULL OR o.celda = a.celda)
        WHERE o.tipo_fuente <> 'STRING'
           OR pg_temp.clave_catalogo(a.nombre_aprobado) = ''
           OR pg_temp.clave_catalogo(a.nombre_aprobado) <>
              pg_temp.clave_catalogo(convert_from(decode(o.literal_utf8_base64, 'base64'), 'UTF8'))
    ) THEN
        RAISE EXCEPTION 'Fuente en formula o nombre incompatible con el cotejo H2B';
    END IF;
END $$;

CREATE TEMP TABLE celdas_aprobadas AS
    SELECT o.*, a.nombre_aprobado, a.evidencia
    FROM pg_temp.altas_catalogo a JOIN pg_temp.origen_catalogo o
      ON o.propuesta = a.propuesta AND (a.celda IS NULL OR o.celda = a.celda);
ALTER TABLE pg_temp.celdas_aprobadas ADD PRIMARY KEY (hoja, celda);

DO $$
DECLARE
    registro record;
    coincidencias bigint;
    destino_id int;
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_temp.celdas_aprobadas
        GROUP BY catalogo, pg_temp.clave_catalogo(nombre_aprobado)
        HAVING count(DISTINCT nombre_aprobado COLLATE "C") > 1
    ) THEN
        RAISE EXCEPTION 'Una misma clave de cotejo presenta destinos distintos';
    END IF;

    -- Solo toma bloqueos para catálogos con altas explícitas y siempre en el mismo orden.
    FOR registro IN SELECT DISTINCT catalogo FROM pg_temp.celdas_aprobadas ORDER BY catalogo LOOP
        EXECUTE format('LOCK TABLE public.%I IN SHARE ROW EXCLUSIVE MODE', registro.catalogo);
    END LOOP;
    FOR registro IN
        SELECT DISTINCT catalogo, nombre_aprobado FROM pg_temp.celdas_aprobadas
        ORDER BY catalogo, nombre_aprobado
    LOOP
        EXECUTE format('SELECT count(*), min(id) FILTER (WHERE nombre COLLATE "C" = $1 COLLATE "C")
            FROM public.%I WHERE pg_temp.clave_catalogo(nombre) = pg_temp.clave_catalogo($1)', registro.catalogo)
            INTO coincidencias, destino_id USING registro.nombre_aprobado;

        IF coincidencias = 0 THEN
            EXECUTE format('INSERT INTO public.%I(nombre) VALUES ($1) RETURNING id', registro.catalogo)
                INTO destino_id USING registro.nombre_aprobado;
        ELSIF coincidencias <> 1 OR destino_id IS NULL THEN
            RAISE EXCEPTION 'El catalogo % tiene un destino ambiguo o una variante ya registrada; revisar antes del alta', registro.catalogo;
        END IF;
        INSERT INTO pg_temp.destinos_catalogo VALUES (registro.catalogo, registro.nombre_aprobado, destino_id);
    END LOOP;
END $$;

COMMIT;
\pset format csv
SELECT o.archivo, o.propuesta, o.catalogo, o.hoja, o.fila, o.celda, o.literal_utf8_base64,
       d.id AS destino_id, d.nombre AS nombre_destino, o.evidencia
FROM pg_temp.celdas_aprobadas o JOIN pg_temp.destinos_catalogo d
  ON d.catalogo = o.catalogo AND d.nombre = o.nombre_aprobado
ORDER BY o.hoja, o.fila, o.celda;
