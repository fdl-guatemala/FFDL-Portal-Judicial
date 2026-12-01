# AT1 · Documentos y permisos de catálogos

## A01 · Vínculo entre documento y archivo

El alta multipart obtiene el identificador físico, el tipo y el tamaño en el
servidor. Se eliminó la segunda vía de alta de metadatos que solo invocaban
pruebas. El PUT acepta caso, demandado opcional, nombre, categoría y versión.
Si un cliente anterior envía también `ruta`, `tipo`, `tamanoBytes` o datos de
autoría, el servidor ignora esos campos. JPA excluye los tres metadatos de
almacenamiento de las actualizaciones. Se conserva la respuesta de lectura y
las ediciones de relaciones siguen sujetas a autorización, bloqueos, validación
de pertenencia y control de versión.

La lectura del archivo comprueba primero el alcance del documento y resuelve
su UUID con el servicio de almacenamiento existente. Ese servicio usa la
misma comprobación de firmas para carga y lectura. La vista en línea admite
PDF, JPEG y PNG reconocidos por su firma. Un formato histórico desconocido
se sirve como adjunto binario. Un identificador no válido sigue sin acceso
al almacenamiento, aunque el registro histórico se puede consultar o editar
por los cauces autorizados. La entrega no reescribe archivos ni metadatos
existentes, por lo que una vinculación histórica errónea requeriría evidencia
de su procedencia para poder corregirse.

## A02 · Matriz efectiva de catálogos

| Catálogo | Lectura HTTP | Crear y editar | Eliminar |
| --- | --- | --- | --- |
| Tipos de juicio, Tipos de garantía, Oficiales | Usuario autenticado activo | Admin o editores con sucursal | Solo Admin, sin referencias |
| Juzgados | Roles con alcance de expedientes válido | Admin o editores con sucursal | Solo Admin, con revisión de referencias actuales e históricas |
| Estados | Usuario autenticado activo | Denegado para todos | Denegado para todos |
| Roles y Sucursales | Usuario autenticado activo | Solo Admin | Solo Admin, sujeto a las referencias de base de datos |
| Categorías de documentos, con sus dos rutas HTTP | Usuario autenticado activo | Admin o editores con sucursal | Solo Admin, sin documentos que la referencien |

Los editores son Asistente y Asesor legal. La Entrega 3 aprobó expresamente
los cuatro catálogos operativos y dejó
Estados limitado a lectura. El catálogo de categorías tiene permisos efectivos
equivalentes, pero la revisión del repositorio no encontró una aprobación
funcional expresa que confirme esa equivalencia. Queda pendiente ratificar si
Asistente y Asesor legal pueden crear y editar categorías de uso global.
[Decisión de Entrega 3](entrega3-administracion-catalogos.md#permisos-y-contratos)

Los registros de esos catálogos son compartidos. El requisito de sucursal
actúa sobre el perfil que escribe, y una edición afecta al catálogo común.
Angular muestra acciones de edición de esos catálogos por rol, incluso si
falta la sucursal del editor. El servicio rechaza la solicitud en ese caso.
Juzgados también aplica el alcance de lectura en el servicio. Todas las
escrituras se bloquean durante la vista previa, incluido al simular Admin.
AT1 corrige las descripciones de la matriz y conserva los permisos en código.
[Reglas vigentes por rol](permisos-por-rol.md)

## A06 · Reversión de archivos

La carga registra una sincronización de Spring inmediatamente después de
escribir su archivo y antes de guardar la fila y la auditoría. El callback de
fin de transacción elimina ese UUID ante un rollback confirmado, incluso si
el método de alta ya devolvió el resultado. El almacenamiento crea el archivo
en modo exclusivo y, ante un fallo de E/S, elimina únicamente la copia que
alcanzó a crear. Un commit correcto conserva el archivo. Si Spring informa
un resultado desconocido, se conserva y se registra el UUID para revisión.
Un corte del proceso antes del callback todavía puede dejar un archivo
huérfano. La entrega no añade procesos automáticos de conciliación.

## Verificación

Las pruebas se ejecutan con PostgreSQL 17 desechable mediante Testcontainers.
El perfil de pruebas impide heredar la conexión habitual y separa las cargas
de concurrencia en directorios temporales. La prueba de fallo de commit usa
una clave foránea diferida sobre dos tablas temporales y comprueba archivo,
fila y evento de auditoría. Las pruebas HTTP cubren la integridad del vínculo
físico, aislamiento entre sucursales, metadatos históricos y formato de
descarga. Los cambios en pruebas y datos sintéticos se limitan a documentos.

| Ejecución del 30 de noviembre de 2026 | Resultado |
| --- | --- |
| Maven dirigido a documentos, aislamiento, versiones, concurrencia y permisos | **333 aprobadas**, sin fallos ni omisiones. Incluye los fixtures corregidos de la migración 002, autoría, aislamiento entre sucursales, rollback al fallar el commit y descarga de históricos. |
| Maven de compatibilidad | **58 aprobadas**, sin fallos, **5 omitidas**. Incluye cobranza fija y conservación de históricos de M1, actuaciones de M2, laboratorios H2B 7A/7B/7E/7F, 27 pruebas de importación y vista previa Legacy, consultas y exportación consolidada de Reportes y dos pruebas de planes PostgreSQL. Cuatro pruebas de purga Legacy y una de rendimiento de Reportes requieren habilitación explícita. La ejecución incluye cuatro pruebas de almacenamiento, entre ellas la limpieza de una escritura parcial. Los casos M3 de correlativos, traslados y alta concurrente se ejecutaron en la primera tanda. |
| Angular dirigido a detalle del expediente y catálogos | **113 aprobadas** en cinco archivos, sin omisiones. |
| `git diff --check` | Correcto. |

Logs locales en `backend/target/at1-dirigidas.log`,
`backend/target/at1-compatibilidad.log` y `backend/target/at1-frontend.log`.
Las pruebas fueron dirigidas. La discrepancia preexistente de costas
procesales de A03 queda fuera de esta entrega.
[Línea base de la auditoría](auditoria-tecnica.md#a03--alta--la-vista-previa-de-costas-difiere-del-valor-persistido)

Los cambios de producción se concentran en el controlador, DTO, entidad y
servicios de documentos. Se corrigieron las matrices en `AGENTS.md`,
`docs/permisos-por-rol.md` y `docs/ESTADO_PROYECTO.md`. Las migraciones
empleadas por las pruebas se ejecutaron únicamente en PostgreSQL
desechable. La base habitual y la configuración de Legacy quedaron intactas.
