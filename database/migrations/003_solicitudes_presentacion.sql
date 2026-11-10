-- MANUAL. Ver docs/solicitudes-presentacion.md antes de aplicar.
-- Incremental desde DB_judicial.sql + 001/002. No cambia importes ni correlativos históricos.
BEGIN;
SET LOCAL lock_timeout = '5s';
CREATE TABLE juzgados (
    id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(150) NOT NULL UNIQUE CHECK (btrim(nombre) <> '')
);
ALTER TABLE casos ADD COLUMN juzgado_id int REFERENCES juzgados(id);
ALTER TABLE casos ADD COLUMN no_proceso varchar(50);
ALTER TABLE casos ADD COLUMN transaccion boolean NOT NULL DEFAULT false;
-- Solo cambia el valor para INSERT futuros; conserva todos los booleanos existentes.
ALTER TABLE casos ALTER COLUMN demanda_presentada SET DEFAULT true;
ALTER TABLE demandados ALTER COLUMN costas_procesales SET DEFAULT 500.00;
-- Coincidencia EXACTA: no se unen variantes por tildes, espacios, mayúsculas ni abreviaturas.
INSERT INTO juzgados(nombre)
SELECT DISTINCT juzgado FROM casos WHERE juzgado IS NOT NULL AND btrim(juzgado) <> '';
UPDATE casos c SET juzgado_id = j.id FROM juzgados j WHERE c.juzgado = j.nombre;
CREATE TABLE correlativos_sucursal (
    sucursal_id int PRIMARY KEY REFERENCES sucursales(id),
    siguiente bigint NOT NULL DEFAULT 351 CHECK (siguiente BETWEEN 1 AND 2147483648)
);
-- No se inicializan contadores existentes sin revisión. El servicio inicia bajo bloqueo
-- desde 351 y comprueba cada número ocupado; nunca utiliza MAX(correlativo).
COMMIT;
-- Revisión manual antes de configurar: SELECT sucursal_id, correlativo FROM casos
-- ORDER BY sucursal_id, correlativo; verificar por separado los registros QA.
