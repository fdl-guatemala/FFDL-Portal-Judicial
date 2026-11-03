-- Aplicacion MANUAL futura con escritores detenidos; nunca se ejecuta al arrancar.
-- Objetivo, validacion y recuperacion: backend/CONCURRENCIA.md (Fase 2C).
-- Conserva IDs, relaciones, fechas y valores historicos; inicia version en 0.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE actuaciones ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0);
ALTER TABLE documentos ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0);
ALTER TABLE usuarios ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version >= 0);
COMMIT;
