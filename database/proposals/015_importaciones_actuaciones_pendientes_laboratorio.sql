BEGIN;
DO $$ BEGIN
    IF current_database() !~ '^importaciones7a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::integer / 10000 <> 17
       OR to_regclass('historico7b.ejecucion') IS NULL THEN
        RAISE EXCEPTION 'Se requiere el laboratorio desechable H2B';
    END IF;
END $$;

CREATE TABLE historico7b.actuacion_pendiente (
    referencia uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    origen char(64) PRIMARY KEY CHECK (origen ~ '^[0-9a-f]{64}$'),
    archivo char(64) NOT NULL CHECK (archivo ~ '^[0-9a-f]{64}$'),
    hoja int NOT NULL CHECK (hoja > 0),
    fila int NOT NULL CHECK (fila > 0),
    ejecucion_id int NOT NULL REFERENCES historico7b.ejecucion(id),
    caso_origen char(64) REFERENCES historico7b.caso_importado(origen),
    sucursal_id int REFERENCES public.sucursales(id),
    codigo_sucursal varchar(10),
    motivo text NOT NULL CHECK (motivo IN ('AUTHOR_UNKNOWN','ASSOCIATION_UNVERIFIED','SOURCE_CONTENT_UNVERIFIED',
        'POSSIBLE_DUPLICATE','PARENT_CASE_BLOCKED','FOLLOWUP_REVIEW_REQUIRED')),
    clave char(64) NOT NULL CHECK (clave ~ '^[0-9a-f]{64}$'),
    nonce bytea NOT NULL CHECK (octet_length(nonce)=12),
    contenido bytea NOT NULL CHECK (octet_length(contenido) BETWEEN 17 AND 1048576),
    fecha timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (archivo, hoja, fila),
    UNIQUE (clave, nonce),
    CHECK ((caso_origen IS NULL AND sucursal_id IS NULL AND codigo_sucursal IS NULL) OR
           (caso_origen IS NOT NULL AND sucursal_id IS NOT NULL AND codigo_sucursal IS NOT NULL)),
    CHECK (motivo <> 'ASSOCIATION_UNVERIFIED' OR caso_origen IS NULL)
);
CREATE INDEX actuacion_pendiente_ejecucion_idx ON historico7b.actuacion_pendiente(ejecucion_id);
CREATE INDEX actuacion_pendiente_alcance_idx ON historico7b.actuacion_pendiente(sucursal_id, caso_origen);

-- Reserved for a later authorized workflow. The lab writer receives no grant on this table.
CREATE TABLE historico7b.actuacion_pendiente_evento (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    origen char(64) NOT NULL REFERENCES historico7b.actuacion_pendiente(origen),
    actor_id int NOT NULL REFERENCES public.usuarios(id),
    accion text NOT NULL CHECK (accion IN ('CORREGIR_EVIDENCIA','VINCULAR','MIGRAR','DESCARTAR')),
    caso_id int REFERENCES public.casos(id),
    actuacion_id int REFERENCES public.actuaciones(id),
    evidencia char(64) NOT NULL CHECK (evidencia ~ '^[0-9a-f]{64}$'),
    clave char(64) CHECK (clave ~ '^[0-9a-f]{64}$'),
    nonce bytea CHECK (octet_length(nonce)=12),
    correccion bytea CHECK (octet_length(correccion) BETWEEN 17 AND 1048576),
    fecha timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((accion = 'CORREGIR_EVIDENCIA' AND clave IS NOT NULL AND nonce IS NOT NULL AND correccion IS NOT NULL) OR
           (accion <> 'CORREGIR_EVIDENCIA' AND clave IS NULL AND nonce IS NULL AND correccion IS NULL)),
    CHECK (accion NOT IN ('VINCULAR','MIGRAR') OR caso_id IS NOT NULL),
    CHECK (accion <> 'MIGRAR' OR actuacion_id IS NOT NULL)
);
COMMIT;
