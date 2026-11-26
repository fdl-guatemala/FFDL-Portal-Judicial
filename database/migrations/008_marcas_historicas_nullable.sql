-- H2A.9. MANUAL: solo con respaldo restaurado y pruebas previas satisfactorias.
-- Objetivo: UNKNOWN se conserva como NULL en Cancelado y Transaccion.
-- No altera valores existentes, FK, UNIQUE, indices, roles, estados ni versiones.
-- estado_id ya es nullable; no se crea ningun estado ni se cambian sus relaciones.
-- Compatible con lectores Boolean; versiones antiguas con boolean NO leen NULL.
-- Riesgo: clientes con defaults silenciosos deben actualizarse antes de recibir NULL.
-- Validar: nulabilidad/defaults, valores antes/despues, FK/indices, API/auditoria.
-- Recuperacion: NO restaurar NOT NULL si existen NULL. Revisar y detenerse;
-- nunca convertirlos a false. Si no hay NULL, restaurar NOT NULL y DEFAULT false
-- en ambas columnas, en una transaccion revisada. Ver HISTORICO-H2A.9.md.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
ALTER TABLE public.casos
    ALTER COLUMN cancelado DROP NOT NULL,
    ALTER COLUMN cancelado DROP DEFAULT,
    ALTER COLUMN transaccion DROP NOT NULL,
    ALTER COLUMN transaccion DROP DEFAULT;
COMMIT;
