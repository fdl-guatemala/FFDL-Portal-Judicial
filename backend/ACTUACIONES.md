# Actuaciones

La estructura del API se conserva: una actuación es GENERAL cuando `demandadoId`
es `null`, e INDIVIDUAL cuando contiene un único ID. En ambos casos `casoId`,
`fecha` y una `descripcion` no vacía son obligatorios. El demandado individual
debe pertenecer al caso y ser visible para el usuario autenticado.

- `POST /api/actuaciones`: crea una actuación.
- `PUT /api/actuaciones/{id}`: modifica una actuación existente.
- `GET /api/actuaciones?casoId={id}`: historial completo del caso.
- `GET /api/actuaciones?demandadoId={id}`: historial individual junto con las
  actuaciones generales del caso actual del demandado.
- Ambos filtros pueden enviarse juntos; se valida que el demandado pertenezca
  al caso indicado.

Los historiales se ordenan por fecha descendente y, para fechas iguales, por ID
descendente. Sin filtros se conserva el listado de actuaciones visibles.
Se aplican los permisos por rol y sucursal existentes, también a las consultas.
Un demandado inexistente o de otra sucursal devuelve `404`; una combinación
visible de caso y demandado que no corresponde devuelve `403`.

`usuarioId` es de solo lectura: en creación se obtiene del contexto autenticado
por JWT. En edición se conserva el autor original. Cada creación y edición
registra al actor autenticado y los valores en auditoría, dentro de la misma
transacción. Si falla la auditoría, se revierte la operación. La eliminación
permanece prohibida.
