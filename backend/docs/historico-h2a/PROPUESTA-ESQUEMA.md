# Propuesta para revisión: persistencia futura de lotes

**No aplicada.** H2A no contiene entidades JPA ni un ejecutor de esta propuesta.
No colocar este documento en el mecanismo de inicialización o migraciones.

Objetivo: reservar identidades de origen en la misma transacción que los registros
judiciales, conservar trazabilidad e impedir duplicaciones entre procesos concurrentes.
Es una ampliación aditiva; conserva tablas, restricciones e índices actuales.

```sql
CREATE TABLE historico_lotes (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  namespace_ref char(64) NOT NULL,
  archivo_sha256 char(64) NOT NULL,
  plan_sha256 char(64) NOT NULL,
  reglas varchar(30) NOT NULL,
  usuario_id integer NOT NULL REFERENCES usuarios(id),
  fecha_importacion timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  estado varchar(20) NOT NULL CHECK (estado IN ('CONFIRMADO','REVERTIDO')),
  UNIQUE(namespace_ref,archivo_sha256,reglas)
);
CREATE TABLE historico_origenes (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  lote_id bigint NOT NULL REFERENCES historico_lotes(id),
  namespace_ref char(64) NOT NULL,
  tipo varchar(20) NOT NULL CHECK (tipo IN ('CASO','DEMANDADO','ACTUACION')),
  origen_sha256 char(64) NOT NULL,
  contenido_sha256 char(64) NOT NULL,
  hoja integer NOT NULL CHECK(hoja > 0),
  fila integer NOT NULL CHECK(fila > 0),
  caso_id integer REFERENCES casos(id),
  demandado_id integer REFERENCES demandados(id),
  actuacion_id integer REFERENCES actuaciones(id),
  version_creada bigint NOT NULL CHECK(version_creada >= 0),
  estado_creado_sha256 char(64) NOT NULL,
  UNIQUE(namespace_ref,tipo,origen_sha256),
  UNIQUE(caso_id), UNIQUE(demandado_id), UNIQUE(actuacion_id),
  CHECK (
    (tipo='CASO' AND caso_id IS NOT NULL AND demandado_id IS NULL AND actuacion_id IS NULL) OR
    (tipo='DEMANDADO' AND caso_id IS NULL AND demandado_id IS NOT NULL AND actuacion_id IS NULL) OR
    (tipo='ACTUACION' AND caso_id IS NULL AND demandado_id IS NULL AND actuacion_id IS NOT NULL)
  )
);
CREATE TABLE historico_incidencias (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  lote_id bigint NOT NULL REFERENCES historico_lotes(id),
  origen_sha256 char(64) NOT NULL,
  hoja integer NOT NULL CHECK(hoja >= 0),
  fila integer NOT NULL CHECK(fila >= 0),
  gravedad varchar(15) NOT NULL CHECK(gravedad IN ('ERROR','ADVERTENCIA','OMISION')),
  causa varchar(100) NOT NULL
);
CREATE INDEX ix_historico_origenes_lote ON historico_origenes(lote_id);
CREATE INDEX ix_historico_incidencias_lote ON historico_incidencias(lote_id);
```

Antes de aprobar: confirmar nombres, permisos exclusivos de Admin, retención,
dominio de hashes, índices, tamaño del lote y transacción. Una fila de propuesta
`DEMANDADOS` en H2A es un conjunto de cardinalidad desconocida: **no insertarla**
en este esquema. Los futuros demandados individuales necesitarán una identidad
de origen verificada o ID estable de corrección manual; nunca solo su nombre.

No guardar rutas personales, nombres de archivo con identidades, datos judiciales
o mensajes libres en incidencias. El hash del archivo identifica la fuente; una
ubicación protegida fuera del repositorio puede custodiar el original.

## Confirmación futura, aún sin implementar

1. Autenticar al Admin real desde el servidor; rechazar contexto de vista previa.
   Recalcular plan con bytes, correspondencias y catálogos aprobados. Verificar
   huellas e inventarios actuales; rechazar registros REVIEW/BLOCKED.
2. Abrir una transacción por lote. Reservar lote y orígenes con UNIQUE, sin
   `ON CONFLICT DO UPDATE` sobre datos judiciales. Si ya está confirmado y la
   evidencia coincide, devolver sus IDs sin crear registros. Un cambio de archivo,
   regla, origen o contenido exige revisión; no actualizar automáticamente.
3. Coordinar con `CorrelativoService`, **sin crear otro asignador**. Inicializar
   contadores faltantes y bloquear sus filas en orden de ID de sucursal. Todos
   los escritores deben usar la misma coordinación. Revalidar bajo bloqueo
   inventario y UNIQUE(sucursal_id,correlativo). Conservar históricos válidos;
   confirmar propuestas desde 1 solamente si siguen libres; cualquier conflicto
   revierte el lote completo. No renumerar silenciosamente.
4. Crear casos, demandados y actuaciones únicamente con campos aprobados; resolver
   primero la incompatibilidad de recálculo de `DemandadoService`. No reemplazar
   importes ausentes por valores por defecto. Registrar versiones y huellas del
   estado creado. No crear grupos o catálogos por coincidencia de nombres.
5. Continuidad: siguiente = MAX(casos.correlativo)+1 por sucursal, con el mismo
   bloqueo hasta COMMIT. El cálculo debe incluir casos existentes y recién creados.
   `2147483648` representa agotamiento del Integer y no se asigna a un caso.
   La configuración actual inicializa en 351: necesita revisión específica antes
   de permitir la migración. No cambiar el contador durante H2A.
6. Auditoría mediante `AuditoriaService` existente, con propagación MANDATORY y
   usuario del contexto efectivo, en la misma transacción. No duplicar eventos que
   ya generen los servicios. El ledger complementa procedencia/relaciones; no
   sustituye la auditoría. Guardar errores/omisiones controlados y conteos reales.
   Un rollback no puede dejar un lote marcado como confirmado.

Las restricciones UNIQUE son necesarias para la idempotencia durable; las pruebas
en memoria de H2A no demuestran concurrencia en PostgreSQL. Quedan pendientes
pruebas aisladas de dos importadores simultáneos, alta concurrente, atomicidad de
auditoría y rollback del contador antes de autorizar escrituras.

## Reversión futura del lote

No hay DELETE habilitado. La política actual prohíbe borrado físico de entidades
judiciales y todavía no hay baja lógica. Por ello **la ejecución de reversión queda
bloqueada hasta aprobar un mecanismo compatible**, aunque el plan de comprobación
ya existe en `HistoricalBatchSafety`.

Bajo una sola transacción y los mismos bloqueos, cargar el grafo completo del
lote desde el servidor; bloquear entidades y contadores. Comparar propietario,
@Version y huella canónica de todos los campos/relaciones. Cualquier cambio
posterior, dependencia externa (incluidos documentos, demandados o actuaciones
añadidos después), entidad ausente o inventario incompleto bloquea todo el lote.
No basta comprobar solo la versión del caso: un hijo nuevo podría no incrementarla.
Mantener auditoría y ledger como evidencia; no liberar orígenes para reimportar
automáticamente un lote revertido. La futura baja/compensación deberá definir
explícitamente el comportamiento del contador; no retrocederlo si hubo altas
posteriores ni reutilizar números sin una política aprobada.

Recuperación del esquema futuro: respaldar y verificar antes de aplicarlo; validar
FK/UNIQUE en PostgreSQL aislado. Si se aplicara pero siguiera vacío, retirar únicamente
estas tres tablas en orden incidencias, orígenes, lotes tras aprobación. Con datos,
conservarlas y usar una corrección incremental: no eliminar trazabilidad ni tocar
tablas operativas para revertir el esquema.
