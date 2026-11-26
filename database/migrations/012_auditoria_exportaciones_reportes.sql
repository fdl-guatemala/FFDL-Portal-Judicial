-- Objetivo: registrar exportaciones sin vincularlas a un registro judicial.
-- Cambio aditivo para PostgreSQL 17. No altera auditoria ni sus eventos.
-- Aplicacion manual previa a habilitar R3. Validar insercion, consulta y rechazo
-- de resultados invalidos en PostgreSQL aislado. La suite usa Testcontainers.
-- Riesgo operativo: la API de exportacion exige poder guardar el evento.
-- Recuperacion: revertir el binario de R3 y conservar la tabla y su historial.
-- actor_id conserva el identificador historico sin bloquear bajas posteriores.
BEGIN;
SET LOCAL lock_timeout = '5s';

CREATE TABLE auditoria_exportaciones_reportes (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id int NOT NULL CHECK (actor_id > 0),
    rol varchar(50) NOT NULL,
    sucursal_id int CHECK (sucursal_id > 0),
    fecha timestamptz NOT NULL DEFAULT current_timestamp,
    hojas jsonb NOT NULL CHECK (jsonb_typeof(hojas) = 'array'),
    filas int CHECK (filas >= 0),
    bytes int CHECK (bytes > 0),
    resultado varchar(15) NOT NULL CHECK (resultado IN ('GENERADO', 'RECHAZADO', 'ERROR')),
    CHECK (resultado <> 'GENERADO' OR (filas IS NOT NULL AND bytes IS NOT NULL))
);

COMMIT;
