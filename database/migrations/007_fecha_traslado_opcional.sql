-- H2A.1: manual, previa autorizacion y respaldo. No cambia fechas ni agrega DEFAULT.
-- Compatible con fechas existentes; no afecta indices, FK, UNIQUE ni versiones.
-- Reversion: SET NOT NULL solo tras comprobar que no existen NULL legitimos.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
ALTER TABLE public.casos ALTER COLUMN fecha_traslado_juridico DROP NOT NULL;
COMMIT;
