# Actuaciones

## M2 · Registro por expediente

Las nuevas actuaciones pertenecen al expediente y se guardan con
`demandadoId: null`. `casoId`, `fecha` y una `descripcion` no vacía son
obligatorios. Angular conserva el expediente y la fecha como datos de registro.
La descripción es el único control de contenido en las páginas y en el editor
de la ficha. Seleccionar un expediente para el alta consulta sus datos y sus
permisos de sucursal sin cargar la lista de demandados.

`demandadoId` sigue presente en las respuestas como dato de solo lectura
para los vínculos históricos. Un cliente anterior puede enviarlo y el servidor
ignora ese valor. En edición, el expediente y el vínculo guardados son
inmutables. Un intento de cambiar el expediente autorizado devuelve `409`.
La fecha y la descripción siguen editables con el control de versión vigente.

- `POST /api/actuaciones`: crea una actuación.
- `PUT /api/actuaciones/{id}`: modifica una actuación existente.
- `GET /api/actuaciones?casoId={id}`: historial completo del caso.
- `GET /api/actuaciones?demandadoId={id}` combina las actuaciones del
  expediente con las vinculadas históricamente a ese demandado.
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

## Consultas, reportes y esquema

El listado distingue «Expediente» e «Individual histórico». Conserva los
parámetros de filtros guardados `alcance=general|individual` y `demandadoId`.
Este último selecciona los vínculos históricos directos en el listado.
El reporte conserva el campo técnico `alcance` y sus valores `EXPEDIENTE`
y `DEMANDADO`, con la etiqueta «Vínculo de la actuación». La relación opcional
del reporte consolidado conserva el nombre histórico cuando corresponde.

`actuaciones.caso_id` es obligatorio. `actuaciones.demandado_id` es anulable
y mantiene su clave foránea y su índice. Las consultas los usan para validar
pertenencia y limitar el historial individual. El vínculo histórico también
participa en la comprobación de referencias al reasignar un demandado.
H2B y la resolución de actuaciones pendientes insertan con `caso_id`,
`fecha`, `descripcion` y `usuario_id`. Su trazabilidad conserva las claves
foráneas hacia `actuaciones.id` en las propuestas 014 y 015. M2 funciona con
ambos flujos de inserción y no requiere cambios de esquema ni recalcular
registros existentes.

El formulario conserva la cuadrícula y adapta la tarjeta de ayuda a M2.
El listado conserva el filtro para consultar vínculos históricos. Las fichas
reutilizan el editor compartido y muestran el vínculo histórico como texto.
[Registro de actuación](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=26-242) ·
[Listado](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=24-212) ·
[Detalle de expediente](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=1-107) ·
[Ficha individual](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=1-195).

## Verificación de M2

- Backend dirigido con PostgreSQL desechable. 88 pruebas aprobadas y una
  omitida. Se cubrieron alta con y sin un demandado enviado por el cliente,
  edición de vínculos históricos, autoría, reversión de auditoría, concurrencia,
  filtros y reportes consolidados, y ejecución de H2B (7B–7E).
- Angular compiló y las 185 pruebas dirigidas pasaron. La suite general
  aprobó 819 pruebas y conservó el fallo conocido del enlace de roles.
- `mvnw.cmd verify` ejecutó 887 pruebas, con siete fallos, 17 errores y 35
  omitidas. Las 24 incidencias coinciden con la línea base documentada de
  documentos y la expectativa de costas. [Cierre técnico H2B](../docs/importaciones-h2b-cierre.md#suite-general-y-defectos-corregidos).
- Chrome verificó el alta, la edición histórica y el listado a 1440, 768 y
  390 px con una API sintética. Se comprobó el foco y la etiqueta del editor,
  la ausencia de controles de alcance y la legibilidad de los vínculos.
