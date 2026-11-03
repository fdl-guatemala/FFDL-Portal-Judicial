# Auditoría de operaciones: Fase 2B.2

Se mantienen los contratos, permisos, bloqueos y versiones existentes, las
fórmulas financieras y la protección de históricos. Todos los eventos usan
AuditoriaService con actor autenticado, fecha automática y transacción obligatoria.
Un fallo revierte negocio y auditoría. No se modifica el esquema.

| Entidad | Eventos y valores |
| --- | --- |
| Demandados | CREAR; MODIFICAR; CAMBIO_CASO para reasignación, sin MODIFICAR duplicado. Incluye nombre, caso, montoDemanda, bases y derivados almacenados y procedencia anterior/nueva. |
| Grupos | CREAR independiente y MODIFICAR de código/nombre. La creación vinculada conserva el evento existente, sin duplicarlo. |
| Documentos | CREAR y MODIFICAR de metadatos y relaciones autorizadas. Conserva subidoPor original; el editor es el actor del evento. No incluye contenido binario. |
| Usuarios | CREAR, MODIFICAR y ELIMINAR. Valores explícitos: nombre, correo, rolId, sucursalId y activo. Un cambio efectivo de contraseña solo añade credencialActualizada=true; nunca se guardan contraseña, hash ni token. |

Las modificaciones sin cambios efectivos no generan eventos. Los importes se
comparan por valor numérico sin considerar su escala y sin recalcular históricos.
Los snapshots usan listas explícitas de campos, no serialización de entidades.

La actualización del propio administrador se audita antes de aplicar su cambio
de rol/activación dentro de la misma transacción. Esto conserva la posibilidad
de desactivarse, sin debilitar la verificación del actor en AuditoriaService.

La autoeliminación se rechaza con 403. Eliminar otro usuario conserva las FK
existentes: se fuerza el DELETE antes del evento; las referencias producen 409
y rollback. El evento exitoso conserva al Admin responsable, los valores del
usuario eliminado y valorNuevo null. No se elimina ni modifica historial ni se
usan cascadas. El ID del objetivo en auditoría es lógico, no FK al usuario borrado.

Riesgo pendiente, sin nuevas restricciones: no se comprueba que quede un Admin
activo. El último puede desactivarse o cambiar su rol. La autoeliminación queda
prohibida, pero no existe una política general que garantice un administrador
activo ante todas las operaciones o carreras concurrentes. Requiere aprobación.

Bootstrap y seeds conservan sus rutas explícitas de inicialización mediante
repositorios; esta fase audita operaciones de los servicios de negocio.
La inmutabilidad protege servicios, no SQL externo ni acceso directo al ORM.
