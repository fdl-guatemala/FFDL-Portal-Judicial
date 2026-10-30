-- Aplicacion MANUAL, con la aplicacion detenida. No elimina registros ni tablas.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE casos ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0);
ALTER TABLE demandados ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0);
ALTER TABLE grupos ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0);
COMMIT;
