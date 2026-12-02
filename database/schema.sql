BEGIN;

CREATE TABLE public.sucursales (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo varchar(10) NOT NULL UNIQUE,
    nombre varchar(100) NOT NULL
);

CREATE TABLE public.roles (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(50) NOT NULL UNIQUE
);

CREATE TABLE public.estados (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(60) NOT NULL UNIQUE,
    es_final boolean NOT NULL DEFAULT false
);

CREATE TABLE public.tipos_juicio (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(80) NOT NULL UNIQUE
);

CREATE TABLE public.tipos_garantia (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(80) NOT NULL UNIQUE
);

CREATE TABLE public.oficiales (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(100) NOT NULL UNIQUE
);

CREATE TABLE public.grupos (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo varchar(30) NOT NULL UNIQUE,
    nombre varchar(150),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);

CREATE TABLE public.usuarios (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(100) NOT NULL,
    correo varchar(150) NOT NULL UNIQUE,
    contrasena_hash varchar(255) NOT NULL,
    rol_id integer NOT NULL REFERENCES public.roles(id),
    sucursal_id integer REFERENCES public.sucursales(id),
    activo boolean NOT NULL DEFAULT true,
    creado_en timestamp NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);

CREATE TABLE public.juzgados (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(150) NOT NULL UNIQUE CHECK (btrim(nombre) <> '')
);

CREATE TABLE public.categorias_documento (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(100) NOT NULL UNIQUE,
    CONSTRAINT ck_categorias_documento_nombre CHECK (btrim(nombre) <> '')
);

CREATE TABLE public.casos (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id integer NOT NULL REFERENCES public.sucursales(id),
    correlativo integer NOT NULL,
    grupo_id integer REFERENCES public.grupos(id),
    no_asistencia_financiera varchar(50),
    tipo_garantia_id integer REFERENCES public.tipos_garantia(id),
    fecha_traslado_juridico date,
    juzgado varchar(150),
    no_expediente varchar(50),
    oficial_id integer REFERENCES public.oficiales(id),
    tipo_juicio_id integer REFERENCES public.tipos_juicio(id),
    estado_id integer REFERENCES public.estados(id),
    fecha_presentacion_demanda date,
    demanda_presentada boolean NOT NULL DEFAULT true,
    con_lugar boolean NOT NULL DEFAULT false,
    oficios_entregados_juzgado boolean NOT NULL DEFAULT false,
    oficios_bancos_presentados boolean NOT NULL DEFAULT false,
    oficio_salario_presentado boolean NOT NULL DEFAULT false,
    cancelado boolean,
    desistido boolean NOT NULL DEFAULT false,
    archivado boolean NOT NULL DEFAULT false,
    actualizado_en timestamp NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    juzgado_id integer REFERENCES public.juzgados(id),
    no_proceso varchar(50),
    transaccion boolean,
    CONSTRAINT uq_caso_sucursal_correlativo UNIQUE (sucursal_id, correlativo),
    CONSTRAINT uq_casos_grupo UNIQUE (grupo_id)
);

CREATE TABLE public.correlativos_sucursal (
    sucursal_id integer PRIMARY KEY REFERENCES public.sucursales(id),
    siguiente bigint NOT NULL DEFAULT 351 CHECK (siguiente BETWEEN 1 AND 2147483648)
);

CREATE TABLE public.demandados (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    caso_id integer NOT NULL REFERENCES public.casos(id),
    nombre varchar(150) NOT NULL,
    monto_demanda numeric(12,2) CHECK (monto_demanda >= 0),
    capital numeric(12,2) NOT NULL DEFAULT 0 CHECK (capital >= 0),
    gastos_administrativos numeric(12,2) NOT NULL DEFAULT 0 CHECK (gastos_administrativos >= 0),
    mora numeric(12,2) NOT NULL DEFAULT 0 CHECK (mora >= 0),
    saldo_sistema numeric(12,2),
    gastos_cobranza numeric(12,2) NOT NULL DEFAULT 0 CHECK (gastos_cobranza >= 0),
    costas_procesales numeric(12,2) NOT NULL DEFAULT 500.00 CHECK (costas_procesales >= 0),
    edictos numeric(12,2) NOT NULL DEFAULT 0 CHECK (edictos >= 0),
    origen_datos varchar(30),
    referencia_origen varchar(150),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);

CREATE TABLE public.actuaciones (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    caso_id integer NOT NULL REFERENCES public.casos(id),
    demandado_id integer REFERENCES public.demandados(id),
    fecha date NOT NULL,
    descripcion text NOT NULL,
    usuario_id integer NOT NULL REFERENCES public.usuarios(id),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);

CREATE TABLE public.documentos (
    id integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    caso_id integer NOT NULL REFERENCES public.casos(id),
    demandado_id integer REFERENCES public.demandados(id),
    nombre varchar(255) NOT NULL,
    ruta varchar(500) NOT NULL,
    tipo varchar(100) NOT NULL,
    tamano_bytes integer NOT NULL CHECK (tamano_bytes > 0),
    subido_por integer NOT NULL REFERENCES public.usuarios(id),
    subido_en timestamp NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    categoria_id integer NOT NULL,
    CONSTRAINT fk_documentos_categoria
        FOREIGN KEY (categoria_id) REFERENCES public.categorias_documento(id)
);

CREATE TABLE public.auditoria (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id integer NOT NULL REFERENCES public.usuarios(id),
    accion varchar(20) NOT NULL,
    tabla varchar(50) NOT NULL,
    registro_id integer NOT NULL,
    valor_anterior jsonb,
    valor_nuevo jsonb,
    fecha timestamp NOT NULL DEFAULT now()
);

CREATE TABLE public.legacy_lote (
    id uuid PRIMARY KEY,
    propietario_id integer NOT NULL REFERENCES public.usuarios(id),
    fuente varchar(60) NOT NULL CHECK (btrim(fuente) <> ''),
    sucursal_id integer REFERENCES public.sucursales(id),
    CONSTRAINT ck_legacy_lote_sucursal CHECK ((fuente = 'CARTERA') = (sucursal_id IS NOT NULL)),
    CONSTRAINT uq_legacy_lote_fuente UNIQUE (id, fuente),
    CONSTRAINT uq_legacy_lote_destino UNIQUE (id, fuente, sucursal_id),
    sha256 bytea NOT NULL CHECK (octet_length(sha256) = 32),
    tamano_bytes bigint NOT NULL CHECK (tamano_bytes > 0),
    creado_en timestamptz NOT NULL DEFAULT now(),
    retener_hasta timestamptz CHECK (retener_hasta >= creado_en),
    estado varchar(12) NOT NULL DEFAULT 'VIGENTE'
        CHECK (estado IN ('VIGENTE', 'EXPIRADO', 'PURGADO')),
    CONSTRAINT ck_legacy_lote_expirado CHECK (estado <> 'EXPIRADO' OR retener_hasta IS NOT NULL)
);


CREATE TABLE public.legacy_analisis (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lote_id uuid NOT NULL REFERENCES public.legacy_lote(id),
    fuente varchar(60) NOT NULL DEFAULT 'EXCEL',
    CONSTRAINT fk_legacy_analisis_fuente FOREIGN KEY (lote_id, fuente) REFERENCES public.legacy_lote(id, fuente),
    CONSTRAINT uq_legacy_analisis_fuente UNIQUE (id, fuente),
    filas_cartera_elegibles integer NOT NULL DEFAULT 0 CHECK (filas_cartera_elegibles >= 0),
    filas_cartera_invalidas integer NOT NULL DEFAULT 0 CHECK (filas_cartera_invalidas >= 0),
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
    errores_f jsonb NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(errores_f) = 'object'),
    errores_indicador_invalido jsonb NOT NULL DEFAULT '{}'
        CHECK (jsonb_typeof(errores_indicador_invalido) = 'object'),
    CONSTRAINT uq_legacy_analisis_numero UNIQUE (lote_id, numero),
    CONSTRAINT uq_legacy_analisis_version
        UNIQUE (lote_id, version_lector, version_reglas, huella_configuracion),
    CONSTRAINT uq_legacy_analisis_lote_id UNIQUE (lote_id, id),
    CONSTRAINT ck_legacy_analisis_conteos CHECK (
        (fuente = 'CARTERA' AND total_filas = filas_cartera_elegibles::bigint + filas_cartera_invalidas
            AND filas_v_elegibles = 0 AND filas_v_invalidas = 0 AND filas_f_excluidas = 0
            AND filas_f_invalidas = 0 AND filas_indicador_invalido = 0)
        OR (fuente <> 'CARTERA' AND filas_cartera_elegibles = 0 AND filas_cartera_invalidas = 0
            AND total_filas = filas_v_elegibles::bigint + filas_v_invalidas + filas_f_excluidas
                      + filas_f_invalidas + filas_indicador_invalido)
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
    fuente varchar(60) NOT NULL DEFAULT 'EXCEL',
    CONSTRAINT fk_legacy_operacion_fuente FOREIGN KEY (analisis_id, fuente) REFERENCES public.legacy_analisis(id, fuente),
    en_ejecuc char(1) DEFAULT 'V',
    CONSTRAINT ck_legacy_operacion_indicador CHECK (
        (fuente = 'CARTERA' AND en_ejecuc IS NULL)
        OR (fuente <> 'CARTERA' AND en_ejecuc IS NOT NULL AND en_ejecuc = 'V')),
    ga_enmora numeric,
    ga_vencido numeric,
    int_morato numeric,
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
    presencia jsonb NOT NULL CHECK (
        jsonb_typeof(presencia) = 'object'
        AND presencia - ARRAY['cod_opera','cod_regist','codcre_mig','des_client','en_ejecuc',
            'mon_aproba','cap_vencid','cap_mora','int_mora','mor_actual','total_mora',
            'monto_cuot','fch_ultpag','fch_evento','ga_enmora','ga_vencido','int_morato'] = '{}'::jsonb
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
            'mor_actual','total_mora','monto_cuot','fch_ultpag','fch_evento','ga_enmora','ga_vencido','int_morato'] = '{}'::jsonb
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
        NOT (ARRAY[mon_aproba,cap_vencid,cap_mora,int_mora,mor_actual,total_mora,monto_cuot,ga_enmora,ga_vencido,int_morato]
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

CREATE TABLE public.legacy_publicacion_cartera (
    sucursal_id integer PRIMARY KEY REFERENCES public.sucursales(id),
    fuente varchar(60) NOT NULL DEFAULT 'CARTERA' CHECK (fuente = 'CARTERA'),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    lote_id uuid,
    analisis_id bigint,
    CONSTRAINT ck_legacy_publicacion_par CHECK ((lote_id IS NULL) = (analisis_id IS NULL)),
    CONSTRAINT fk_legacy_publicacion_destino FOREIGN KEY (lote_id, fuente, sucursal_id)
        REFERENCES public.legacy_lote(id, fuente, sucursal_id),
    CONSTRAINT fk_legacy_publicacion_analisis FOREIGN KEY (lote_id, analisis_id)
        REFERENCES public.legacy_analisis(lote_id, id) ON DELETE SET NULL
);

CREATE TABLE public.legacy_evento (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lote_id uuid REFERENCES public.legacy_lote(id) ON DELETE SET NULL,
    analisis_id bigint,
    fila_excel integer,
    actor_id integer REFERENCES public.usuarios(id),
    actor_sistema varchar(60) CHECK (actor_sistema ~ '^[A-Z][A-Z0-9_]*$'),
    accion varchar(24) NOT NULL CHECK (accion IN (
        'GUARDAR_LOTE', 'REPROCESAR', 'CONSULTAR_DETALLE', 'CAMBIAR_REVISION', 'EXPIRAR', 'PURGAR', 'PUBLICAR_CARTERA'
    )),
    sucursal_id integer REFERENCES public.sucursales(id),
    solicitud_id uuid,
    lote_anterior_ref uuid,
    analisis_anterior_ref bigint,
    lote_nuevo_ref uuid,
    analisis_nuevo_ref bigint,
    CONSTRAINT uq_legacy_evento_solicitud UNIQUE (sucursal_id, solicitud_id),
    CONSTRAINT ck_legacy_evento_publicacion CHECK (
        (accion = 'PUBLICAR_CARTERA' AND sucursal_id IS NOT NULL AND solicitud_id IS NOT NULL
         AND lote_nuevo_ref IS NOT NULL AND analisis_nuevo_ref IS NOT NULL
         AND actor_id IS NOT NULL AND version_anterior IS NOT NULL AND version_nueva IS NOT NULL
         AND (lote_id IS NULL OR lote_id=lote_nuevo_ref)
         AND (analisis_id IS NULL OR analisis_id=analisis_nuevo_ref)
         AND ((lote_anterior_ref IS NULL) = (analisis_anterior_ref IS NULL)))
        OR (accion <> 'PUBLICAR_CARTERA' AND lote_id IS NOT NULL AND solicitud_id IS NULL AND lote_nuevo_ref IS NULL)),
    fecha timestamptz NOT NULL DEFAULT now(),
    version_anterior bigint CHECK (version_anterior >= 0),
    version_nueva bigint CHECK (version_nueva >= 0),
    estado_anterior varchar(14),
    estado_nuevo varchar(14),
    motivo_codigo varchar(60) CHECK (motivo_codigo ~ '^[A-Z][A-Z0-9_]*$'),
    CONSTRAINT ck_legacy_evento_actor CHECK ((actor_id IS NULL) <> (actor_sistema IS NULL)),
    CONSTRAINT ck_legacy_evento_fila CHECK (fila_excel IS NULL OR analisis_id IS NOT NULL),
    CONSTRAINT fk_legacy_evento_analisis FOREIGN KEY (lote_id, analisis_id)
        REFERENCES public.legacy_analisis(lote_id, id) ON DELETE SET NULL,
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

CREATE TABLE public.auditoria_exportaciones_reportes (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id integer NOT NULL CHECK (actor_id > 0),
    rol varchar(50) NOT NULL,
    sucursal_id integer CHECK (sucursal_id > 0),
    fecha timestamptz NOT NULL DEFAULT current_timestamp,
    hojas jsonb NOT NULL CHECK (jsonb_typeof(hojas) = 'array'),
    filas integer CHECK (filas >= 0),
    bytes integer CHECK (bytes > 0),
    resultado varchar(15) NOT NULL CHECK (resultado IN ('GENERADO', 'RECHAZADO', 'ERROR')),
    CHECK (resultado <> 'GENERADO' OR (filas IS NOT NULL AND bytes IS NOT NULL))
);

CREATE INDEX idx_casos_estado ON public.casos (estado_id);
CREATE INDEX idx_casos_traslado ON public.casos (fecha_traslado_juridico);
CREATE INDEX idx_casos_grupo ON public.casos (grupo_id);
CREATE INDEX idx_demandados_caso ON public.demandados (caso_id);
CREATE INDEX idx_demandados_nombre ON public.demandados (lower(nombre));
CREATE INDEX idx_actuaciones_caso ON public.actuaciones (caso_id, fecha DESC);
CREATE INDEX idx_documentos_caso ON public.documentos (caso_id);
CREATE INDEX idx_auditoria_registro ON public.auditoria (tabla, registro_id);
CREATE INDEX idx_actuaciones_demandado ON public.actuaciones (demandado_id);
CREATE INDEX idx_documentos_demandado ON public.documentos (demandado_id);

CREATE UNIQUE INDEX uq_legacy_lote_archivo ON public.legacy_lote (propietario_id, fuente, sha256) WHERE fuente <> 'CARTERA';
CREATE UNIQUE INDEX uq_legacy_lote_cartera ON public.legacy_lote (sucursal_id, fuente, sha256) WHERE fuente = 'CARTERA';
CREATE INDEX idx_legacy_lote_propietario_fecha ON public.legacy_lote (propietario_id, creado_en DESC);
CREATE INDEX idx_legacy_lote_retencion ON public.legacy_lote (estado, retener_hasta)
    WHERE retener_hasta IS NOT NULL;
CREATE INDEX idx_legacy_operacion_validacion ON public.legacy_operacion_origen (analisis_id, validacion, fila_excel);
CREATE INDEX idx_legacy_incidencia_fila ON public.legacy_incidencia (analisis_id, fila_excel);
CREATE INDEX idx_legacy_revision_estado ON public.legacy_revision (analisis_id, estado, fila_excel);
CREATE INDEX idx_legacy_evento_lote_fecha ON public.legacy_evento (lote_id, fecha DESC, id DESC);
CREATE INDEX idx_legacy_evento_fila ON public.legacy_evento (analisis_id, fila_excel)
    WHERE analisis_id IS NOT NULL;
CREATE INDEX idx_legacy_suspension_activa ON public.legacy_suspension (disposicion_id)
    WHERE estado = 'APROBADA';
CREATE INDEX idx_legacy_disposicion_evento_fecha ON public.legacy_disposicion_evento (disposicion_id, fecha);
CREATE UNIQUE INDEX uq_legacy_disposicion_incidencia ON public.legacy_disposicion_evento (disposicion_id)
    WHERE accion = 'VENCIDA_SIN_REVISION';

CREATE FUNCTION public.legacy_disposicion_evento_inmutable() RETURNS trigger
LANGUAGE plpgsql AS '
BEGIN
    RAISE EXCEPTION ''El historial de disposición es inmutable'' USING ERRCODE = ''55000'';
END;
';

CREATE TRIGGER legacy_disposicion_evento_inmutable
    BEFORE UPDATE OR DELETE OR TRUNCATE ON public.legacy_disposicion_evento
    FOR EACH STATEMENT EXECUTE FUNCTION public.legacy_disposicion_evento_inmutable();

COMMIT;
