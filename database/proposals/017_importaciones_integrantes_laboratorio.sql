BEGIN;
DO $$ BEGIN
    IF current_database() !~ '^importaciones7a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::integer / 10000 <> 17
       OR to_regclass('historico7b.actuacion_pendiente') IS NULL THEN
        RAISE EXCEPTION 'Se requiere el laboratorio desechable H2B';
    END IF;
END $$;

-- Las acreditaciones son entradas de la autoridad del laboratorio. El motor solo las lee.
CREATE TABLE historico7b.unidad_acreditada (
    origen char(64) PRIMARY KEY CHECK (origen ~ '^[0-9a-f]{64}$'),
    generacion uuid NOT NULL,
    sucursal_id int NOT NULL REFERENCES public.sucursales(id),
    lista char(64) NOT NULL CHECK (lista ~ '^[0-9a-f]{64}$'),
    evidencia char(64) NOT NULL CHECK (evidencia ~ '^[0-9a-f]{64}$'),
    decision text NOT NULL CHECK (decision IN ('SIN_GRUPO','GRUPO_NUEVO','GRUPO_EXISTENTE','GRUPO_PENDIENTE')),
    grupo_codigo varchar(30) CHECK (grupo_codigo <> '' AND grupo_codigo = btrim(grupo_codigo)),
    grupo_id int REFERENCES public.grupos(id),
    prueba_grupo char(64) CHECK (prueba_grupo ~ '^[0-9a-f]{64}$'),
    CHECK ((decision IN ('SIN_GRUPO','GRUPO_PENDIENTE') AND grupo_codigo IS NULL AND grupo_id IS NULL AND prueba_grupo IS NULL)
        OR (decision = 'GRUPO_NUEVO' AND grupo_codigo IS NOT NULL AND grupo_id IS NULL AND prueba_grupo IS NOT NULL)
        OR (decision = 'GRUPO_EXISTENTE' AND grupo_codigo IS NOT NULL AND grupo_id IS NOT NULL AND prueba_grupo IS NOT NULL))
);

CREATE TABLE historico7b.integrante_acreditado (
    caso_origen char(64) NOT NULL REFERENCES historico7b.unidad_acreditada(origen),
    orden int NOT NULL CHECK (orden > 0),
    identidad char(64) NOT NULL CHECK (identidad ~ '^[0-9a-f]{64}$'),
    evidencia char(64) NOT NULL CHECK (evidencia ~ '^[0-9a-f]{64}$'),
    capital numeric NOT NULL,
    administrativos numeric NOT NULL,
    mora numeric NOT NULL,
    cobranza numeric NOT NULL,
    costas numeric NOT NULL,
    edictos numeric NOT NULL,
    monto_demanda numeric,
    PRIMARY KEY (caso_origen, orden),
    CHECK (greatest(capital, administrativos, mora, cobranza, costas, edictos, monto_demanda) < 'Infinity'::numeric
        AND least(capital, administrativos, mora, cobranza, costas, edictos, monto_demanda) > '-Infinity'::numeric)
);

-- Huellas y referencias contables originales separadas de las bases individuales.
CREATE TABLE historico7b.unidad_importada (
    caso_origen char(64) PRIMARY KEY REFERENCES historico7b.caso_importado(origen),
    evidencia char(64) NOT NULL,
    decision text NOT NULL,
    grupo_id int REFERENCES public.grupos(id),
    prueba_grupo char(64),
    monto_demanda_original numeric,
    total_original numeric
);
ALTER TABLE historico7b.demandado_importado ADD COLUMN evidencia char(64);

GRANT MAINTAIN ON historico7b.unidad_acreditada, historico7b.integrante_acreditado,
    public.demandados, public.grupos TO historico7b_guardia;

-- El escritor ya tiene el cerco de autorización, correlativos y casos de 7B.
CREATE FUNCTION historico7b.cercar_integrantes() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp SET lock_timeout = '250ms'
AS $$
BEGIN
    LOCK TABLE historico7b.unidad_acreditada, historico7b.integrante_acreditado IN SHARE MODE;
    LOCK TABLE public.demandados, public.grupos IN SHARE ROW EXCLUSIVE MODE;
END $$;
ALTER FUNCTION historico7b.cercar_integrantes() OWNER TO historico7b_guardia;
REVOKE ALL ON FUNCTION historico7b.cercar_integrantes() FROM PUBLIC;
COMMIT;
