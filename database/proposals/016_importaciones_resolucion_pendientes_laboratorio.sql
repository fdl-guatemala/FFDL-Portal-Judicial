-- Instalar después de 015 únicamente en PostgreSQL 17 desechable.
-- La evidencia la carga el responsable del laboratorio, con una cuenta distinta
-- de la aplicación. Su retirada invalida nuevas resoluciones sin borrar eventos.
-- Validación y recuperación: ejecutar la integración 7E y descartar la instancia.
BEGIN;
DO $$ BEGIN
    IF current_database() !~ '^importaciones7a_[a-f0-9]{12}$'
       OR current_setting('server_version_num')::integer / 10000 <> 17
       OR to_regclass('historico7b.actuacion_pendiente_evento') IS NULL THEN
        RAISE EXCEPTION 'Se requiere el laboratorio desechable H2B';
    END IF;
END $$;

CREATE TABLE historico7b.actuacion_acreditacion (
    origen char(64) PRIMARY KEY REFERENCES historico7b.actuacion_pendiente(origen),
    referencia uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    generacion uuid NOT NULL,
    caso_id int NOT NULL REFERENCES public.casos(id),
    caso_version bigint NOT NULL CHECK (caso_version >= 0),
    sucursal_id int NOT NULL REFERENCES public.sucursales(id),
    codigo_sucursal varchar(10) NOT NULL,
    autor_id int NOT NULL REFERENCES public.usuarios(id),
    autor_version bigint NOT NULL CHECK (autor_version >= 0),
    prueba_vinculo char(64) NOT NULL CHECK (prueba_vinculo ~ '^[0-9a-f]{64}$'),
    prueba_autoria char(64) NOT NULL CHECK (prueba_autoria ~ '^[0-9a-f]{64}$'),
    alcance text NOT NULL CHECK (alcance = 'EXPEDIENTE'),
    fecha timestamptz NOT NULL DEFAULT clock_timestamp()
);

ALTER TABLE historico7b.actuacion_pendiente_evento
    DROP CONSTRAINT actuacion_pendiente_evento_accion_check,
    ADD COLUMN solicitud uuid,
    ADD COLUMN acreditacion uuid,
    ADD COLUMN generacion uuid,
    ADD COLUMN autor_id int REFERENCES public.usuarios(id),
    ADD COLUMN prueba_vinculo char(64) CHECK (prueba_vinculo ~ '^[0-9a-f]{64}$'),
    ADD COLUMN prueba_autoria char(64) CHECK (prueba_autoria ~ '^[0-9a-f]{64}$'),
    ADD COLUMN motivo text,
    ADD CHECK (accion IN ('CORREGIR_EVIDENCIA','VINCULAR','MIGRAR','DESCARTAR','RECHAZAR')),
    ADD CHECK (accion NOT IN ('MIGRAR','RECHAZAR') OR
        (solicitud IS NOT NULL AND generacion IS NOT NULL AND
         ((accion = 'MIGRAR' AND acreditacion IS NOT NULL AND autor_id IS NOT NULL AND
           prueba_vinculo IS NOT NULL AND prueba_autoria IS NOT NULL AND motivo IS NULL) OR
          (accion = 'RECHAZAR' AND autor_id IS NULL AND caso_id IS NULL AND actuacion_id IS NULL AND
           ((acreditacion IS NULL AND prueba_vinculo IS NULL AND prueba_autoria IS NULL) OR
            (acreditacion IS NOT NULL AND prueba_vinculo IS NOT NULL AND prueba_autoria IS NOT NULL)) AND
           motivo IS NOT NULL AND motivo IN ('AUTORIA_INSUFICIENTE','VINCULO_INSUFICIENTE','EVIDENCIA_CONTRADICTORIA')))));
CREATE UNIQUE INDEX pendiente_migracion_unica ON historico7b.actuacion_pendiente_evento(origen) WHERE accion = 'MIGRAR';
CREATE UNIQUE INDEX pendiente_solicitud_unica ON historico7b.actuacion_pendiente_evento(actor_id,solicitud)
    WHERE solicitud IS NOT NULL;
CREATE UNIQUE INDEX pendiente_actuacion_unica ON historico7b.actuacion_pendiente_evento(actuacion_id)
    WHERE accion = 'MIGRAR';
CREATE INDEX pendiente_historial_idx ON historico7b.actuacion_pendiente_evento(origen,id DESC);

GRANT MAINTAIN ON historico7b.actuacion_acreditacion, public.actuaciones TO historico7b_guardia;
CREATE FUNCTION historico7b.cercar_actuacion(actor int) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp SET lock_timeout = '250ms'
AS $$
DECLARE vigente uuid;
BEGIN
    vigente := historico7b.cercar(actor);
    IF vigente IS NOT NULL THEN
        LOCK TABLE historico7b.actuacion_acreditacion IN SHARE MODE;
        LOCK TABLE public.actuaciones IN SHARE ROW EXCLUSIVE MODE;
    END IF;
    RETURN vigente;
END $$;
ALTER FUNCTION historico7b.cercar_actuacion(int) OWNER TO historico7b_guardia;
GRANT EXECUTE ON FUNCTION historico7b.cercar(int) TO historico7b_guardia;
REVOKE ALL ON FUNCTION historico7b.cercar_actuacion(int) FROM PUBLIC;
COMMIT;
