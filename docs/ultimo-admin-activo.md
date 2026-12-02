# Último administrador activo — Fase 2B.2

Un administrador activo tiene `activo=true` y un rol persistido llamado exactamente
`Admin`. UsuarioService devuelve HTTP 409 si desactivar, cambiar el rol o eliminar
un usuario quitara al último Admin activo. Los cambios propios o ajenos se permiten
cuando queda otro Admin activo. La autoeliminación sigue prohibida (403), incluso
con otros administradores. Los usuarios no Admin conservan su gestión habitual.
No se identifica Admin mediante un ID fijo.

## Protección concurrente

Todas las escrituras de UsuarioService adquieren `PESSIMISTIC_WRITE` sobre la fila
existente `roles.nombre='Admin'` antes de consultar actor y destino. Es un bloqueo
común entre conexiones e instancias del backend. Bloquear solo al usuario afectado
o contar sin bloqueo no protegería operaciones sobre distintos administradores.

En PostgreSQL con aislamiento predeterminado READ COMMITTED, el conteo posterior
al bloqueo ve el commit anterior. Se conserva el bloqueo hasta terminar negocio
y auditoría. La segunda operación que quitara al último Admin recibe 409 sin
evento. RolService comparte el bloqueo y rechaza renombrar Admin: ese cambio
quitaría su alcance a todos los usuarios asociados. La FK existente impide borrar
un rol con usuarios asociados. No se cambia el esquema ni se agregan dependencias.

El coste es serializar las escrituras administrativas de usuarios, incluidas las
de no Admin. No cambia el aislamiento global. Los endpoints existentes abren su
transacción en Service; no invocar estas escrituras desde transacciones externas
con aislamiento distinto o con entidades alteradas previamente fuera del servicio.

## Auditoría, sesiones y aprovisionamiento

Las validaciones preceden al evento. AuditoriaService conserva propagación
MANDATORY, actor autenticado y valores anteriores/nuevos sin claves ni hashes.
El cambio propio se audita antes de alterar al actor. Un fallo de auditoría o
commit revierte ambos. Los intentos rechazados no generan eventos.

La autenticación vigente utiliza `SesionService` y sesiones del servidor,
con consulta de identidad y revocación según
[sesiones seguras](../backend/SESIONES-SEGURAS.md) y [AT7](at7-seguridad.md).
Las referencias iniciales de esta fase a `UsuarioJwtConverter` pertenecían al
mecanismo anterior; no describen la autenticación actual. La garantía del bloqueo
del último Admin se conserva y no depende de aceptar tokens JWT antiguos.

Bootstrap y DevSeed conservan habilitación, validaciones y pruebas. Aprovisionan
sin autenticación administrativa y no quitan administradores existentes. Una base
nueva debe aprovisionar su primer Admin: esta regla conserva el mínimo existente,
no crea cuentas automáticamente. SQL externo y escrituras directas que eludan los
servicios quedan fuera de la garantía; no se añade un trigger.

## Verificación

`UltimoAdminTests` cubre último Admin, alternativa inactiva, cambios propios y
ajenos, autoeliminación, no Admin, renombrado de Admin, auditoría sin credenciales
y rollback por auditoría o error posterior. Las carreras estado/estado, rol/rol
y ambos órdenes mixtos usan dos conexiones y observan la espera de bloqueo en
`pg_stat_activity` antes de liberar el commit. Verifican un único éxito, un 409,
un Admin restante y un evento.

Se conservan regresiones de autorización, JWT, bootstrap y seed. Comando completo:
`cd backend` y `mvnw.cmd -o verify`. La integración utiliza exclusivamente
PostgreSQL 17 efímero de Testcontainers, sin fallback a bases externas.
Resultado final del 03/11/2026: **BUILD SUCCESS**, 305 pruebas, 0 fallos, 0 errores,
0 omitidas; duración 03:09. Incluye 19 casos nuevos de integración y 2 unitarios,
más las regresiones existentes. Registro: `backend/target/fase2b2-verify-final.log`.
La primera ejecución detectó un error nuevo en el montaje del spy de la prueba
de auditoría (propagación MANDATORY sin transacción); se corrigió usando el objeto
real detrás del proxy, conforme al patrón ya utilizado por ConcurrenciaTests.
La suite completa se repitió después de esa corrección y de agregar los casos
finales. No se detectaron fallos preexistentes en las regresiones ejecutadas.

Archivos de esta fase:

- `backend/src/main/java/com/ffdl/webjudicial/usuarios/service/UsuarioService.java`
- `backend/src/main/java/com/ffdl/webjudicial/usuarios/repository/UsuarioRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/roles/repository/RolRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/roles/service/RolService.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/UltimoAdminServiceTests.java` (nuevo)
- `backend/src/test/java/com/ffdl/webjudicial/auth/UltimoAdminTests.java` (nuevo)
- `backend/src/test/java/com/ffdl/webjudicial/auth/AuthSecurityTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/ProteccionServiciosTests.java`
- `docs/ultimo-admin-activo.md` (nuevo)
- `docs/ESTADO_PROYECTO.md`
- `docs/README.md`
