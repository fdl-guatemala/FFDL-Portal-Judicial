-- MANUAL. Legacy 3C.2. Requiere 009 aplicada en PostgreSQL 17.
-- Incorpora revisión de disposición, suspensiones e historial técnico.
-- Compatible con 009 y Legacy 2C. No activa tareas ni concede permisos.
-- Riesgo: las FK requieren bloqueos breves sobre legacy_lote y usuarios.
-- Validar la migración y la suite Legacy en PostgreSQL 17 desechable.
-- Un fallo antes de COMMIT revierte el DDL. Tras aplicar, deshabilitar el servicio
-- ante incidencias y preparar una recuperación aprobada que preserve el historial.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

CREATE TABLE public.legacy_disposicion (
    id uuid PRIMARY KEY,
    lote_ref uuid NOT NULL UNIQUE,
    lote_id uuid UNIQUE REFERENCES public.legacy_lote(id) ON DELETE SET NULL,
    clave_ejecucion uuid NOT NULL UNIQUE,
    estado varchar(24) NOT NULL CHECK (estado IN ('PENDIENTE_REVISION','PENDIENTE_DISPOSICION','PROGRAMADA')),
    abierta_en timestamptz NOT NULL,
    programada_para timestamptz,
    revisor_id integer REFERENCES public.usuarios(id),
    revisada_en timestamptz,
    resultado varchar(12) CHECK (resultado IN ('CONFORME','OBSERVADA')),
    version_politica varchar(40) NOT NULL CHECK (version_politica ~ '^[A-Z][A-Z0-9_]*$'),
    CHECK (lote_id IS NULL OR lote_id = lote_ref),
    CHECK ((revisor_id IS NULL) = (revisada_en IS NULL) AND (revisada_en IS NULL) = (resultado IS NULL)),
    CHECK (revisada_en >= abierta_en),
    CHECK (programada_para >= revisada_en),
    CHECK ((estado = 'PROGRAMADA') = (programada_para IS NOT NULL)),
    CHECK ((estado = 'PROGRAMADA') = (COALESCE(resultado, '') = 'CONFORME'))
);

CREATE TABLE public.legacy_suspension (
    id uuid PRIMARY KEY,
    disposicion_id uuid NOT NULL REFERENCES public.legacy_disposicion(id),
    estado varchar(12) NOT NULL CHECK (estado IN ('SOLICITADA','APROBADA','DENEGADA','LEVANTADA')),
    solicitante_id integer NOT NULL REFERENCES public.usuarios(id),
    solicitada_en timestamptz NOT NULL,
    decisor_id integer REFERENCES public.usuarios(id),
    decidida_en timestamptz,
    levantada_por integer REFERENCES public.usuarios(id),
    levantada_en timestamptz,
    revisar_en timestamptz,
    motivo varchar(32) NOT NULL CHECK (motivo IN ('ORDEN_DE_CONSERVACION','REVISION_DE_EXCEPCION')),
    CHECK ((estado = 'SOLICITADA') = (decisor_id IS NULL)),
    CHECK ((decisor_id IS NULL) = (decidida_en IS NULL)),
    CHECK (decisor_id <> solicitante_id AND decidida_en >= solicitada_en),
    CHECK ((estado = 'LEVANTADA') = (levantada_por IS NOT NULL)),
    CHECK ((levantada_por IS NULL) = (levantada_en IS NULL)),
    CHECK (levantada_en >= decidida_en),
    CHECK (revisar_en >= solicitada_en),
    UNIQUE (disposicion_id, id)
);

CREATE INDEX idx_legacy_suspension_activa ON public.legacy_suspension(disposicion_id)
    WHERE estado = 'APROBADA';

CREATE TABLE public.legacy_disposicion_evento (
    comando_id uuid PRIMARY KEY,
    disposicion_id uuid NOT NULL REFERENCES public.legacy_disposicion(id),
    suspension_id uuid,
    actor_id integer NOT NULL REFERENCES public.usuarios(id),
    accion varchar(32) NOT NULL CHECK (accion IN ('ABRIR','VENCIDA_SIN_REVISION','REVISION_CONFORME',
        'REVISION_OBSERVADA','SOLICITAR_SUSPENSION','APROBAR_SUSPENSION','DENEGAR_SUSPENSION','LEVANTAR_SUSPENSION')),
    fecha timestamptz NOT NULL,
    motivo varchar(32) CHECK (motivo IN ('ORDEN_DE_CONSERVACION','REVISION_DE_EXCEPCION')),
    revisar_en timestamptz,
    FOREIGN KEY (disposicion_id, suspension_id) REFERENCES public.legacy_suspension(disposicion_id, id),
    CHECK ((suspension_id IS NOT NULL) = (accion LIKE '%_SUSPENSION')),
    CHECK ((motivo IS NOT NULL) = (accion = 'SOLICITAR_SUSPENSION')),
    CHECK (revisar_en IS NULL OR accion = 'SOLICITAR_SUSPENSION')
);

CREATE INDEX idx_legacy_disposicion_evento_fecha ON public.legacy_disposicion_evento(disposicion_id, fecha);
CREATE UNIQUE INDEX uq_legacy_disposicion_incidencia ON public.legacy_disposicion_evento(disposicion_id)
    WHERE accion = 'VENCIDA_SIN_REVISION';

CREATE FUNCTION public.legacy_disposicion_evento_inmutable() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'El historial de disposición es inmutable' USING ERRCODE = '55000';
END;
$$;
CREATE TRIGGER legacy_disposicion_evento_inmutable
    BEFORE UPDATE OR DELETE OR TRUNCATE ON public.legacy_disposicion_evento
    FOR EACH STATEMENT EXECUTE FUNCTION public.legacy_disposicion_evento_inmutable();

COMMIT;
