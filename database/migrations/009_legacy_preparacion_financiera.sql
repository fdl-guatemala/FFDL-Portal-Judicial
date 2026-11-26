-- MANUAL. Legacy 3B.1. Aplicar en PostgreSQL 17 con public.usuarios existente.
-- Objetivo: separar la captura financiera y su trazabilidad de las tablas judiciales.
-- Cambios: seis tablas nuevas, restricciones e índices. Sin DML ni procesos automáticos.
-- Compatibilidad: Legacy 2C conserva su API y DRY-RUN; la aplicación no usa estas tablas.
-- Riesgos: el DDL toma un bloqueo breve sobre usuarios al crear las FK. Confirmar
-- disponibilidad de nombres y permisos antes de una aplicación futura autorizada.
-- Validación: ejecutar database/tests/009_legacy_preparacion_financiera_test.sql
-- en una base desechable. Comparar el esquema y datos preexistentes antes y después.
-- Recuperación: un fallo revierte todo el DDL. Tras COMMIT no borrar tablas ni
-- datos automáticamente. Conservar la aplicación sin acceso y revisar una
-- recuperación explícita con respaldo si se requiere.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

CREATE TABLE public.legacy_lote (
    id uuid PRIMARY KEY,
    propietario_id integer NOT NULL REFERENCES public.usuarios(id),
    fuente varchar(60) NOT NULL CHECK (btrim(fuente) <> ''),
    sha256 bytea NOT NULL CHECK (octet_length(sha256) = 32),
    tamano_bytes bigint NOT NULL CHECK (tamano_bytes > 0),
    creado_en timestamptz NOT NULL DEFAULT now(),
    -- NULL hasta aprobar una política de retención. Este campo no activa purgas.
    retener_hasta timestamptz CHECK (retener_hasta >= creado_en),
    estado varchar(12) NOT NULL DEFAULT 'VIGENTE'
        CHECK (estado IN ('VIGENTE', 'EXPIRADO', 'PURGADO')),
    CONSTRAINT uq_legacy_lote_archivo UNIQUE (propietario_id, fuente, sha256),
    CONSTRAINT ck_legacy_lote_expirado CHECK (estado <> 'EXPIRADO' OR retener_hasta IS NOT NULL)
);

CREATE TABLE public.legacy_analisis (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lote_id uuid NOT NULL REFERENCES public.legacy_lote(id),
    numero integer NOT NULL CHECK (numero > 0),
    version_lector varchar(60) NOT NULL CHECK (btrim(version_lector) <> ''),
    version_reglas varchar(60) NOT NULL CHECK (btrim(version_reglas) <> ''),
    huella_configuracion bytea NOT NULL CHECK (octet_length(huella_configuracion) = 32),
    actor_id integer NOT NULL REFERENCES public.usuarios(id),
    analizado_en timestamptz NOT NULL DEFAULT now(),
    archivo_valido boolean NOT NULL,
    motivo_reproceso varchar(60) CHECK (btrim(motivo_reproceso) <> ''),
    total_filas integer NOT NULL CHECK (total_filas >= 0),
    filas_v_elegibles integer NOT NULL CHECK (filas_v_elegibles >= 0),
    filas_v_invalidas integer NOT NULL CHECK (filas_v_invalidas >= 0),
    filas_f_excluidas integer NOT NULL CHECK (filas_f_excluidas >= 0),
    filas_f_invalidas integer NOT NULL CHECK (filas_f_invalidas >= 0),
    filas_indicador_invalido integer NOT NULL CHECK (filas_indicador_invalido >= 0),
    -- Solo código -> total. En 3B.2 se validarán los códigos y conteos no negativos.
    errores_f jsonb NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(errores_f) = 'object'),
    errores_indicador_invalido jsonb NOT NULL DEFAULT '{}'
        CHECK (jsonb_typeof(errores_indicador_invalido) = 'object'),
    CONSTRAINT uq_legacy_analisis_numero UNIQUE (lote_id, numero),
    CONSTRAINT uq_legacy_analisis_version
        UNIQUE (lote_id, version_lector, version_reglas, huella_configuracion),
    CONSTRAINT uq_legacy_analisis_lote_id UNIQUE (lote_id, id),
    CONSTRAINT ck_legacy_analisis_conteos CHECK (
        total_filas = filas_v_elegibles::bigint + filas_v_invalidas + filas_f_excluidas
                      + filas_f_invalidas + filas_indicador_invalido
    ),
    CONSTRAINT ck_legacy_analisis_archivo CHECK (archivo_valido = (total_filas > 0)),
    CONSTRAINT ck_legacy_analisis_motivo CHECK (numero = 1 OR motivo_reproceso IS NOT NULL),
    CONSTRAINT ck_legacy_analisis_errores CHECK (
        (filas_f_invalidas > 0 OR errores_f = '{}'::jsonb)
        AND (filas_indicador_invalido > 0 OR errores_indicador_invalido = '{}'::jsonb)
    )
);

CREATE TABLE public.legacy_operacion_origen (
    analisis_id bigint NOT NULL REFERENCES public.legacy_analisis(id),
    fila_excel integer NOT NULL CHECK (fila_excel >= 2),
    en_ejecuc char(1) NOT NULL DEFAULT 'V' CHECK (en_ejecuc = 'V'),
    validacion varchar(12) NOT NULL CHECK (validacion IN ('ELIGIBLE', 'INVALID')),
    cod_opera_original text,
    cod_opera_normalizado text,
    cod_regist text,
    codcre_mig text,
    des_client text,
    mon_aproba numeric,
    cap_vencid numeric,
    cap_mora numeric,
    int_mora numeric,
    mor_actual numeric,
    total_mora numeric,
    monto_cuot numeric,
    fch_ultpag date,
    fch_evento date,
    -- Solo estados de presencia, sin copiar des_client ni los valores interpretados.
    -- El servicio validará la cobertura de claves y su coherencia con cada valor.
    presencia jsonb NOT NULL CHECK (
        jsonb_typeof(presencia) = 'object'
        AND presencia - ARRAY['cod_opera','cod_regist','codcre_mig','des_client','en_ejecuc',
            'mon_aproba','cap_vencid','cap_mora','int_mora','mor_actual','total_mora',
            'monto_cuot','fch_ultpag','fch_evento'] = '{}'::jsonb
        AND NOT jsonb_path_exists(presencia, '$.* ? (
            @.type() != "string" || (
                @ != "PRESENT" && @ != "EXPLICIT_ZERO" && @ != "EMPTY_CELL"
                && @ != "COLUMN_ABSENT" && @ != "ABSENT_MARKER" && @ != "INVALID"
            )
        )')
    ),
    literales_origen jsonb NOT NULL DEFAULT '{}' CHECK (
        jsonb_typeof(literales_origen) = 'object'
        AND literales_origen - ARRAY['mon_aproba','cap_vencid','cap_mora','int_mora',
            'mor_actual','total_mora','monto_cuot','fch_ultpag','fch_evento'] = '{}'::jsonb
    ),
    modalidad varchar(12) NOT NULL DEFAULT 'UNKNOWN' CHECK (modalidad = 'UNKNOWN'),
    PRIMARY KEY (analisis_id, fila_excel),
    CONSTRAINT ck_legacy_operacion_codigo CHECK (
        validacion <> 'ELIGIBLE' OR (
            cod_opera_original IS NOT NULL AND btrim(cod_opera_original) <> ''
            AND cod_opera_normalizado IS NOT NULL AND btrim(cod_opera_normalizado) <> ''
        )
    ),
    CONSTRAINT ck_legacy_operacion_importes_finitos CHECK (
        NOT (ARRAY[mon_aproba,cap_vencid,cap_mora,int_mora,mor_actual,total_mora,monto_cuot]
             && ARRAY['NaN'::numeric,'Infinity'::numeric,'-Infinity'::numeric])
    )
);

CREATE TABLE public.legacy_incidencia (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    analisis_id bigint NOT NULL REFERENCES public.legacy_analisis(id),
    fila_excel integer,
    clase varchar(12) NOT NULL CHECK (clase IN ('VALIDACION', 'BLOQUEO')),
    severidad varchar(7) NOT NULL CHECK (severidad IN ('WARNING', 'ERROR')),
    columna varchar(60),
    codigo varchar(80) NOT NULL CHECK (codigo ~ '^[A-Z][A-Z0-9_]*$'),
    CONSTRAINT fk_legacy_incidencia_fila FOREIGN KEY (analisis_id, fila_excel)
        REFERENCES public.legacy_operacion_origen(analisis_id, fila_excel),
    CONSTRAINT ck_legacy_incidencia_bloqueo CHECK (clase <> 'BLOQUEO' OR fila_excel IS NOT NULL)
);

CREATE TABLE public.legacy_revision (
    analisis_id bigint NOT NULL,
    fila_excel integer NOT NULL,
    estado varchar(14) NOT NULL CHECK (estado IN ('PENDIENTE', 'BLOQUEADA', 'REVISADA', 'DESCARTADA')),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    revisado_por integer REFERENCES public.usuarios(id),
    revisado_en timestamptz,
    motivo_codigo varchar(60) CHECK (motivo_codigo ~ '^[A-Z][A-Z0-9_]*$'),
    PRIMARY KEY (analisis_id, fila_excel),
    CONSTRAINT fk_legacy_revision_fila FOREIGN KEY (analisis_id, fila_excel)
        REFERENCES public.legacy_operacion_origen(analisis_id, fila_excel),
    CONSTRAINT ck_legacy_revision_actor CHECK ((revisado_por IS NULL) = (revisado_en IS NULL)),
    CONSTRAINT ck_legacy_revision_decision CHECK (
        estado NOT IN ('REVISADA', 'DESCARTADA') OR (revisado_por IS NOT NULL AND motivo_codigo IS NOT NULL)
    )
);

CREATE TABLE public.legacy_evento (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lote_id uuid NOT NULL REFERENCES public.legacy_lote(id),
    analisis_id bigint,
    fila_excel integer,
    actor_id integer REFERENCES public.usuarios(id),
    actor_sistema varchar(60) CHECK (actor_sistema ~ '^[A-Z][A-Z0-9_]*$'),
    accion varchar(24) NOT NULL CHECK (accion IN (
        'GUARDAR_LOTE', 'REPROCESAR', 'CONSULTAR_DETALLE', 'CAMBIAR_REVISION', 'EXPIRAR', 'PURGAR'
    )),
    fecha timestamptz NOT NULL DEFAULT now(),
    version_anterior bigint CHECK (version_anterior >= 0),
    version_nueva bigint CHECK (version_nueva >= 0),
    estado_anterior varchar(14),
    estado_nuevo varchar(14),
    motivo_codigo varchar(60) CHECK (motivo_codigo ~ '^[A-Z][A-Z0-9_]*$'),
    CONSTRAINT ck_legacy_evento_actor CHECK ((actor_id IS NULL) <> (actor_sistema IS NULL)),
    CONSTRAINT ck_legacy_evento_fila CHECK (fila_excel IS NULL OR analisis_id IS NOT NULL),
    CONSTRAINT fk_legacy_evento_analisis FOREIGN KEY (lote_id, analisis_id)
        REFERENCES public.legacy_analisis(lote_id, id),
    CONSTRAINT fk_legacy_evento_fila FOREIGN KEY (analisis_id, fila_excel)
        REFERENCES public.legacy_operacion_origen(analisis_id, fila_excel),
    CONSTRAINT ck_legacy_evento_version CHECK (
        (version_anterior IS NULL AND version_nueva IS NULL)
        OR (version_anterior IS NOT NULL AND version_nueva IS NOT NULL
            AND version_nueva::numeric = version_anterior::numeric + 1)
    ),
    CONSTRAINT ck_legacy_evento_estados CHECK (
        (estado_anterior IS NULL OR estado_anterior IN (
            'VIGENTE', 'EXPIRADO', 'PURGADO', 'PENDIENTE', 'BLOQUEADA', 'REVISADA', 'DESCARTADA'
        ))
        AND (estado_nuevo IS NULL OR estado_nuevo IN (
            'VIGENTE', 'EXPIRADO', 'PURGADO', 'PENDIENTE', 'BLOQUEADA', 'REVISADA', 'DESCARTADA'
        ))
    ),
    CONSTRAINT ck_legacy_evento_revision CHECK (
        accion <> 'CAMBIAR_REVISION' OR (
            fila_excel IS NOT NULL AND actor_id IS NOT NULL AND version_anterior IS NOT NULL
            AND estado_anterior IS NOT NULL AND estado_nuevo IS NOT NULL AND motivo_codigo IS NOT NULL
        )
    )
);

CREATE INDEX idx_legacy_lote_propietario_fecha ON public.legacy_lote (propietario_id, creado_en DESC);
CREATE INDEX idx_legacy_lote_retencion ON public.legacy_lote (estado, retener_hasta)
    WHERE retener_hasta IS NOT NULL;
CREATE INDEX idx_legacy_operacion_validacion ON public.legacy_operacion_origen (analisis_id, validacion, fila_excel);
CREATE INDEX idx_legacy_incidencia_fila ON public.legacy_incidencia (analisis_id, fila_excel);
CREATE INDEX idx_legacy_revision_estado ON public.legacy_revision (analisis_id, estado, fila_excel);
CREATE INDEX idx_legacy_evento_lote_fecha ON public.legacy_evento (lote_id, fecha DESC, id DESC);
CREATE INDEX idx_legacy_evento_fila ON public.legacy_evento (analisis_id, fila_excel)
    WHERE analisis_id IS NOT NULL;
COMMIT;
