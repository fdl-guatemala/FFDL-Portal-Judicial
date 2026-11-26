-- MANUAL. Legacy 3C.3A. Requiere 009 y 010 en PostgreSQL 17.
-- Añade evidencia mínima independiente y verificable por clave de ejecución.
-- Sin DML, cambios a datos judiciales, permisos, tareas ni política de retención.
-- Validar con datos sintéticos y la cuenta restringida del laboratorio.
-- Un fallo antes de COMMIT revierte el DDL. Tras aplicar, conservar la evidencia
-- y someter cualquier cambio de disposición a revisión; no borrar para recuperar.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

CREATE TABLE public.legacy_evidencia_disposicion (
    clave_ejecucion uuid PRIMARY KEY,
    disposicion_ref uuid NOT NULL UNIQUE,
    lote_ref uuid NOT NULL UNIQUE,
    autorizacion_ref uuid NOT NULL UNIQUE,
    confirmada_en timestamptz NOT NULL,
    version_politica varchar(40) NOT NULL CHECK (version_politica ~ '^[A-Z][A-Z0-9_]*$'),
    ejecutor_tecnico varchar(63) NOT NULL CHECK (ejecutor_tecnico ~ '^[a-z][a-z0-9_]*$'),
    resultado varchar(12) NOT NULL CHECK (resultado = 'CONFIRMADA'),
    lotes_eliminados bigint NOT NULL CHECK (lotes_eliminados = 1),
    analisis_eliminados bigint NOT NULL CHECK (analisis_eliminados >= 0),
    operaciones_eliminadas bigint NOT NULL CHECK (operaciones_eliminadas >= 0),
    incidencias_eliminadas bigint NOT NULL CHECK (incidencias_eliminadas >= 0),
    revisiones_eliminadas bigint NOT NULL CHECK (revisiones_eliminadas >= 0),
    eventos_preparacion_eliminados bigint NOT NULL CHECK (eventos_preparacion_eliminados >= 0)
);
-- Las referencias son opacas. La política futura podrá disponer del contenido,
-- el historial del trámite y esta evidencia con independencia referencial.
COMMIT;
