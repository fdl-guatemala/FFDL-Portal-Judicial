BEGIN;
DO $$ BEGIN
  IF current_database() !~ '^importaciones7a_[a-f0-9]{12}$'
     OR current_setting('server_version_num')::integer / 10000 <> 17
     OR to_regclass('historico7a.propuesta') IS NULL THEN
    RAISE EXCEPTION 'Se requiere PostgreSQL 17 desechable con el registro 7A instalado';
  END IF;
END $$;
CREATE SCHEMA historico7b;
REVOKE ALL ON SCHEMA historico7b FROM PUBLIC;

CREATE TABLE historico7b.permiso (
    actor_id int PRIMARY KEY REFERENCES public.usuarios(id),
    generacion uuid NOT NULL,
    vigente boolean NOT NULL DEFAULT false
);
CREATE TABLE historico7b.generacion (
    unica boolean PRIMARY KEY DEFAULT true CHECK (unica),
    valor uuid NOT NULL,
    abierta boolean NOT NULL DEFAULT false
);
CREATE ROLE historico7b_guardia NOLOGIN;
GRANT USAGE ON SCHEMA historico7b TO historico7b_guardia;
GRANT SELECT, MAINTAIN ON historico7b.permiso, historico7b.generacion TO historico7b_guardia;
GRANT MAINTAIN ON public.casos, public.correlativos_sucursal TO historico7b_guardia;
-- Solo el responsable de la evidencia sintética puede conceder autoría.
CREATE TABLE historico7b.autoria (
    origen char(64) PRIMARY KEY CHECK (origen ~ '^[a-f0-9]{64}$'),
    autor_id int NOT NULL REFERENCES public.usuarios(id),
    evidencia char(64) NOT NULL CHECK (evidencia ~ '^[a-f0-9]{64}$')
);
GRANT MAINTAIN ON historico7b.autoria TO historico7b_guardia;
CREATE TABLE historico7b.ejecucion (
    id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    archivo char(64) NOT NULL,
    plan char(64) NOT NULL,
    regla text NOT NULL,
    solicitud uuid NOT NULL,
    actor_id int NOT NULL REFERENCES public.usuarios(id),
    generacion uuid NOT NULL,
    fecha timestamptz NOT NULL DEFAULT clock_timestamp(),
    estado text NOT NULL CHECK (estado IN ('COMPLETED','FAILED')),
    excluidos jsonb NOT NULL,
    UNIQUE (actor_id, solicitud)
);
CREATE TABLE historico7b.caso_importado (
    origen char(64) PRIMARY KEY,
    ejecucion_id int NOT NULL REFERENCES historico7b.ejecucion(id),
    caso_id int NOT NULL UNIQUE REFERENCES public.casos(id),
    hoja int NOT NULL CHECK (hoja > 0),
    fila int NOT NULL CHECK (fila > 0)
);
CREATE TABLE historico7b.demandado_importado (
    origen char(64) PRIMARY KEY,
    caso_origen char(64) NOT NULL REFERENCES historico7b.caso_importado(origen),
    demandado_id int NOT NULL UNIQUE REFERENCES public.demandados(id)
);
CREATE TABLE historico7b.actuacion_importada (
    origen char(64) PRIMARY KEY,
    caso_origen char(64) NOT NULL REFERENCES historico7b.caso_importado(origen),
    actuacion_id int NOT NULL UNIQUE REFERENCES public.actuaciones(id),
    evidencia_autoria char(64) NOT NULL,
    hoja int NOT NULL CHECK (hoja > 0),
    fila int NOT NULL CHECK (fila > 0)
);
CREATE FUNCTION historico7b.cercar(actor int) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp SET lock_timeout = '250ms'
AS $$
DECLARE vigente uuid;
BEGIN
    LOCK TABLE historico7b.generacion, historico7b.permiso, historico7b.autoria IN SHARE MODE;
    SELECT g.valor INTO vigente FROM historico7b.generacion g JOIN historico7b.permiso p
      ON p.generacion=g.valor WHERE g.abierta AND p.vigente AND p.actor_id=actor;
    IF vigente IS NOT NULL THEN
        LOCK TABLE public.correlativos_sucursal IN SHARE MODE;
        LOCK TABLE public.casos IN SHARE ROW EXCLUSIVE MODE;
    END IF;
    RETURN vigente;
END $$;
ALTER FUNCTION historico7b.cercar(int) OWNER TO historico7b_guardia;
REVOKE ALL ON FUNCTION historico7b.cercar(int) FROM PUBLIC;
COMMIT;
