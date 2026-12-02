# Protección de auditoría y servicios (Fase 2B.1)

Los contratos y permisos HTTP existentes se conservan. La lectura de auditoría
continúa reservada a Admin; el rol Auditoria no recibe acceso a esos eventos.
POST, PUT y DELETE de auditoría permanecen denegados por SecurityConfig.

AccesoExpedientes centraliza también la comprobación administrativa. Se consulta
el usuario autenticado y su rol actual persistido, no una autoridad antigua ni
datos de usuario enviados en una solicitud. UsuarioService exige Admin antes de
listar, obtener, crear, actualizar o eliminar usuarios.

AuditoriaService exige Admin para listar y obtener eventos. Actualizar y eliminar
siempre producen AccessDeniedException, incluido Admin, sin buscar ni alterar el
evento. Sus firmas se conservan; los controladores y respuestas HTTP no cambian.

La creación interna de eventos conserva la firma crear(AuditoriaDto). Exige una
transacción activa (Propagation.MANDATORY) y un actor con permiso de escritura
según AccesoExpedientes. El usuarioId recibido debe coincidir con el autenticado;
si no coincide, se rechaza la operación. El usuario persistido en el evento se
obtiene del alcance autenticado. Los servicios de negocio siguen siendo
responsables de autorizar la operación y la entidad/sucursal afectada.
Los fallos de auditoría revierten la transacción de negocio; no se abre una
transacción independiente para conservar eventos de operaciones fallidas.

AdminBootstrap y DevSeed usan UsuarioRepository directamente, con sus propias
condiciones de habilitación y validaciones. No necesitan un usuario autenticado
ni se añade una excepción que permita eludir UsuarioService. Se conservan sus
pruebas y su ejecución desactivada en los contextos de integración habituales.

Actualización de permisos aprobada (2026-11-06): solo Admin, Asistente y
Asesor legal son editores de expedientes; los dos últimos operan en su
sucursal. Gerente de sucursal solo consulta su sucursal. Gerencia general,
Auditoria y Jefe de operaciones solo consultan globalmente.

Usuarios, roles y sucursales conservan escritura administrativa exclusiva de
Admin. Oficiales, tipos de juicio/garantía y juzgados utilizan
`escrituraCatalogo()` para Admin, Asistente y Asesor legal con alcance operativo;
eliminación solo por Admin sin referencias. Estados es de consulta, incluso
para Admin. Categorías de documentos conserva su permiso efectivo y su
ratificación pendiente. La [matriz vigente](permisos-por-rol.md) y
[AT1](at1-documentos-permisos.md) detallan esas excepciones. Toda vista previa,
incluido Admin simulado, continúa sin escritura; no se confía en el rol antiguo
ni en identificadores de actor suministrados por el cliente.

Esta protección corresponde a los servicios: no establece inmutabilidad frente
a SQL externo o escrituras directas mediante repositorios/EntityManager.
No cambia esquema, permisos de base de datos, eventos auditados ni reglas
judiciales o financieras. No registra contraseñas ni hashes en auditoría.

## Eventos y trazabilidad de las operaciones

| Entidad | Eventos y valores conservados |
| --- | --- |
| Demandados | CREAR, MODIFICAR y CAMBIO_CASO; el cambio de caso no duplica MODIFICAR. Nombre, caso, bases, derivados y procedencia. En altas CARTERA se añade la instantánea y diferencias de [M4.6](m4.6-resultados.md). |
| Grupos | CREAR y MODIFICAR de código/nombre; creación vinculada y enlace al caso conservan los eventos transaccionales existentes sin duplicarlos. |
| Documentos | CREAR y MODIFICAR de metadatos y relaciones autorizadas; se conserva subidoPor original y el evento identifica al editor. Sin contenido binario. |
| Usuarios | CREAR, MODIFICAR y ELIMINAR con nombre, correo, rol, sucursal y activo. Una contraseña cambiada solo añade credencialActualizada=true, nunca el secreto, hash o token. |

Los cambios sin diferencias efectivas no generan eventos. La comparación monetaria
ignora diferencias de escala. Los snapshots emplean listas explícitas de campos,
no serialización de entidades. El cambio propio de rol/activación se audita dentro
de la misma transacción antes de alterar al actor. Los fallos revierten ambos.

La autoeliminación se rechaza con 403. La eliminación autorizada de otro usuario
conserva las FK: se fuerza el DELETE antes del evento, y las referencias devuelven
409 con rollback. El evento conserva al Admin responsable y los valores previos;
el identificador auditado del objetivo es lógico, sin FK a la cuenta eliminada.
No se borran ni modifican los eventos anteriores mediante esa operación.

La limitación inicial que permitía quitar al último Admin activo fue sustituida
por la [protección concurrente del último Admin](ultimo-admin-activo.md). Ese
antecedente no es un permiso actual. Bootstrap y DevSeed mantienen sus condiciones
explícitas, sin crear una vía de escritura administrativa para usuarios de negocio.
