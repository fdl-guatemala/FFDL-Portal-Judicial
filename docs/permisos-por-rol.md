# Permisos por rol — corrección aprobada del 2026-11-06

Estado: implementación y verificación automatizada; pendiente de validación manual
del usuario. No implica autorización de commit, push, despliegue ni cambios en datos reales.

## Matriz vigente

| Rol | Lectura de expedientes | Creación/modificación |
| --- | --- | --- |
| Admin | Global | Permisos administrativos existentes |
| Asistente | Su sucursal | Su sucursal |
| Asesor legal | Su sucursal | Su sucursal, equivalente a Asistente |
| Gerente de sucursal | Su sucursal | No |
| Gerencia general | Global | No |
| Auditoria | Global | No |
| Jefe de operaciones | Global | No |

Ningún rol puede eliminar físicamente casos, demandados, grupos, actuaciones o
documentos. La baja lógica queda para una fase posterior. Usuarios, la escritura
de roles y sucursales y la lectura de auditoría se reservan a Admin.
Los grupos sin caso solo son visibles para Admin. No se habilitan traslados
de sucursal, reasignación de demandados ni otras operaciones especiales a los editores.

Asistente y Asesor legal crean grupos mediante el registro completo o la vinculación
de un grupo nuevo a un caso accesible de su sucursal. La sucursal procede del caso;
no se añade sucursal_id ni se permite POST /api/grupos independiente para estos roles.
Se conservan versión, unicidad, bloqueo, auditoría y atomicidad del mecanismo existente.

## Causa y corrección

El enlace real de ficha usa /demandados/:id?casoId=.... La lista de rutas de vista
previa de Session.canVisit omitía esa ruta. permissionGuard redirigía a acceso-denegado
antes de crear el componente o solicitar su GET. Se permite únicamente la ruta de
consulta individual conectada; la API conserva las validaciones por sucursal y caso.

Angular y Spring separan ahora editores de sucursal, lectores de sucursal y lectores
globales. Jefe de operaciones no necesita sucursal y su selector usa alcance global.
La cabecera indica alcance global incluso si ese usuario conserva una sucursal asignada.
Los guards siguen esperando /api/auth/me y emplean el rol efectivo.

La vista previa mantiene al Admin original autenticado, su caducidad original y un
contexto temporal de lectura para cualquier rol, incluido Admin. No cambia asignaciones
de usuarios. Cambiar contexto cancela peticiones y descarta respuestas anteriores;
BroadcastChannel y X-FFDL-Context coordinan pestañas. Recargar conserva la vista y
Volver a Admin restaura los permisos originales. Se conservan CSRF, bloqueo de escritura
en filtros/servicios/transacciones y rechazo 409 de revisiones antiguas.

Roles y sucursales exigen `escrituraAdministrativa()`, al igual que las escrituras
de usuarios. La Entrega 3 permite a Asistente y Asesor legal con sucursal crear y
editar Tipos de juicio, Tipos de garantía, Oficiales y Juzgados. Estados queda
limitado a consulta, incluido para Admin. La revisión de AT1 recoge la autorización
efectiva y la decisión pendiente sobre Categorías de documentos.
[Matriz de catálogos verificada en AT1](at1-documentos-permisos.md)

Revisión de las entradas de escritura de negocio (además de login, logout y el selector,
que conservan sus protecciones específicas de sesión y CSRF):

| Entrada HTTP | Autorización normal y comprobación del servicio |
| --- | --- |
| POST/PUT de casos, demandados, actuaciones y documentos | Admin o los dos editores; acceso.escritura() y pertenencia a sucursal/caso |
| PUT de grupos | Admin o los dos editores; acceso.escritura() y grupo visible de su sucursal |
| POST /api/grupos | Solo Admin; el servicio exige también Admin |
| POST /api/casos/registro-completo y /api/casos/{id}/grupo | Admin o los dos editores; escritura/creacionGrupo, caso autorizado y validaciones existentes |
| DELETE de casos, demandados, actuaciones, documentos y grupos | Denegado en HTTP y servicios, incluido Admin |
| Escrituras de usuarios, roles y sucursales | Solo Admin con `escrituraAdministrativa()` en los servicios |
| POST/PUT de tipos de juicio, tipos de garantía, oficiales, juzgados y categorías de documentos | Admin o los dos editores con sucursal y `escrituraCatalogo()`; ratificación pendiente para categorías |
| DELETE de tipos de juicio, tipos de garantía, oficiales, juzgados y categorías de documentos | Solo Admin, sin referencias, con `eliminacionCatalogo()` |
| Escrituras de estados | Denegadas en HTTP y el servicio, incluido Admin |
| Escrituras HTTP de auditoría | Denegadas; creación interna solo por editor autenticado, con actor validado y transacción obligatoria |

Durante la vista previa todas estas escrituras se rechazan para los siete roles.
Los métodos no habilitados siguen denegados; las excepciones de selector/logout
no conceden escritura sobre los módulos de negocio.

## Verificación

Las pruebas de backend usan PostgreSQL 17 temporal de Testcontainers, sin fallback
a la base local, con bootstrap, seeds, Flyway e inicialización automática desactivados.
Las pruebas específicas de esquema existentes se limitan también a contenedores.

Comandos de la fase:

```powershell
cd backend
.\mvnw.cmd verify
cd ../frontend
pnpm build
pnpm test --watch=false
pnpm test --watch=false --runner-config=.angular/vitest-preview.config.mjs
```

La configuración temporal en .angular/vitest-preview.config.mjs ya existía y contiene:

```js
export default { test: { maxWorkers: 1, fileParallelism: false } };
```

La ejecución paralela inicial detectó expectativas antiguas y timeouts; se corrigieron
las expectativas y una prueba nueva que intentaba cambiar modo grupal durante la revisión.
La suite completa final de Angular pasó en serie: **502 pruebas en 21 archivos**,
incluida la regresión de Jefe de operaciones con sucursal asignada.
La compilación de producción pasó, sin cambios de dependencias ni diseño.

La primera verificación Java detectó un código de sucursal demasiado largo en una fixture
nueva y una prueba antigua de renombrado de Admin sin autenticación. Se corrigieron ambas
pruebas. La verificación final `mvnw.cmd verify` terminó con **421 pruebas, cero fallos,
errores u omisiones y BUILD SUCCESS**, incluido el empaquetado. Se comprobaron las
llamadas directas de escritura y el aislamiento entre sucursales, además del acceso HTTP.

Cobertura ampliada: siete roles, lectura en dos sucursales, fichas, actuaciones y
documentos; creación y modificación local; denegación de escrituras de lectores por
HTTP y servicios; bloqueo de eliminación; grupos por Asesor legal; autoridad Admin
obsoleta; escritura administrativa; vista previa de los siete roles, transacciones ya
abiertas, recarga con /me retrasado, URL directa y conservación de 401/403/404/409,
cancelación de solicitudes antiguas, coordinación entre pestañas y retorno a Admin.
Se ejecuta también la suite existente de integridad, auditoría y concurrencia 3A–3G.

## Validación manual pendiente

1. Con el selector local ya habilitado, probar cada rol; Jefe de operaciones debe mostrar
   alcance global sin exigir sucursal. Los tres roles de sucursal sí deben requerirla.
2. Abrir un caso autorizado y su ficha individual; consultar actuaciones y documentos.
   Probar también la URL directa y la recarga manteniendo la selección temporal.
3. Para roles de sucursal, intentar un ID de otra sucursal: no debe mostrar datos. Para
   lectores globales, comprobar casos de dos sucursales. Conservar grupos huérfanos y
   auditoría como restricciones especiales de Admin.
4. Durante cualquier vista previa, comprobar ausencia de acciones de escritura; cambiar
   sucursal/rol con peticiones pendientes y entre dos pestañas debe retirar los datos
   anteriores. Volver a Admin debe restaurar la sesión original.
5. En un entorno de pruebas aislado, usando sesiones normales de los roles existentes,
   comprobar equivalencia Asistente/Asesor legal para registro, edición y grupos mediante
   caso. Gerente y lectores globales no deben escribir. No cambiar usuarios ni datos reales
   para efectuar esta comprobación. La eliminación física permanece bloqueada para todos.

No se han modificado estilos, recursos, estructura de pantallas ni diseño de Figma.
La carga/descarga de archivos y los módulos independientes pendientes no se activan;
la lectura de documentos disponible sigue siendo la de metadatos en fichas.

## Archivos de esta fase

Se conservan los cambios locales anteriores. Esta lista identifica únicamente los
archivos intervenidos en la corrección aprobada, aunque algunos ya estaban modificados.

Instrucciones: AGENTS.md y frontend/AGENTS.md.

Backend, relativos a backend/src/main/java/com/ffdl/webjudicial/:

- auth/security/AccesoExpedientes.java
- auth/service/VistaPreviaService.java
- config/SecurityConfig.java
- roles/service/RolService.java
- sucursales/service/SucursalService.java
- estados/service/EstadoService.java
- oficiales/service/OficialService.java
- tiposjuicio/service/TipoJuicioService.java
- tiposgarantia/service/TipoGarantiaService.java
- usuarios/service/UsuarioService.java

Pruebas backend, relativas a backend/src/test/java/com/ffdl/webjudicial/auth/:

- AutorizacionSucursalTests.java
- VistaPreviaTests.java
- ProteccionServiciosTests.java
- CatalogosAutorizacionTests.java (nuevo)
- UltimoAdminTests.java

Frontend, relativos a frontend/src/app/:

- core/services/permissions.ts
- core/services/session.ts
- components/navbar/navbar.ts
- features/casos/registro/registro.ts
- core/guards/access.spec.ts
- core/services/session.spec.ts
- core/services/preview.spec.ts
- features/casos/case-summary.spec.ts
- features/casos/edicion/record-editor.spec.ts
- features/casos/registro/registro.spec.ts
- features/actuaciones/actuacion-editor.spec.ts
- features/auxiliary/integration-routes.spec.ts

Documentación: docs/ESTADO_PROYECTO.md, docs/proteccion-servicios.md,
docs/registro-completo.md, docs/vista-previa-permisos.md y este documento nuevo.
