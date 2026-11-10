# Vista previa local de permisos

Permite a un Admin consultar PostgreSQL con el alcance de cualquiera de los siete
roles y una sucursal existente. No inicia sesion como otra cuenta ni modifica
usuarios, contrasenas, roles, sucursales o expedientes. No requiere cuentas DEV.

## Recuperación al cambiar de equipo

El selector no fue eliminado: `Navbar` lo muestra cuando `/api/auth/me` devuelve
`vistaPrevia.disponible=true`. La configuración base mantiene la bandera apagada y
el perfil `dev` no la activa. Las opciones de ejecución locales del IDE no viajan
con Git; deben configurarse nuevamente en cada equipo.

Para iniciarlo explícitamente desde una terminal con las variables de conexión
ya configuradas, ejecutar desde la raíz del repositorio:

```bash
bash backend/vista-previa-local.sh
```

El script establece únicamente las opciones locales de seguridad indicadas abajo.
No carga `.env`, no cambia credenciales ni crea usuarios. Iniciar sesión normalmente
como **Admin** y abrir **Cambiar rol — Vista previa**. Si ya hay un backend escuchando
en el mismo puerto, detenerlo manualmente antes de usar este inicio alternativo.
No se ejecuta automáticamente ni se utiliza en producción.

## Activacion explicita

Esta entrega deja la herramienta **desactivada**. En la configuracion de ejecucion
local de IntelliJ, junto con la conexion PostgreSQL existente, establecer:

```text
SPRING_PROFILES_ACTIVE=dev
SERVER_ADDRESS=127.0.0.1
APP_DEV_PERMISSION_PREVIEW_ENABLED=true
DEV_SEED_ENABLED=false
BOOTSTRAP_ADMIN_ENABLED=false
SPRING_FLYWAY_ENABLED=false
SPRING_SQL_INIT_MODE=never
SPRING_JPA_HIBERNATE_DDL_AUTO=validate
```

No modificar `.env`, credenciales, base, esquema ni volumenes para activar el
selector. No ejecutar seeds ni migraciones. La configuracion rechaza activar la
herramienta con otro perfil, multiples perfiles, servidor abierto a la red,
bootstrap/seed, inicializacion SQL o cambios automaticos de esquema. Sin la
bandera los endpoints de vista previa no se registran. El acceso requiere origen
de red loopback y una sesion de Admin validada por el servidor.

Iniciar sesion normalmente como Admin. En la cabecera abrir **Cambiar rol**,
seleccionar un rol y, si es operativo, una sucursal obtenida de la API. No se
presuponen IDs ni se crean sucursales. Admin, Gerencia general, Auditoria y Jefe de operaciones usan
alcance global. Asistente, Asesor legal y Gerente de sucursal requieren una sucursal existente.

**Incluso seleccionar Admin en el selector mantiene el bloqueo de escritura.**
Solamente **Volver a Admin** abandona la vista previa y recupera los permisos
normales, incluida la escritura que corresponda al administrador original.
Cerrar sesion tambien elimina el contexto; recargar conserva la seleccion hasta
la caducidad original. Reiniciar el backend invalida la sesion como antes.

## Contrato y protecciones

- `GET /api/auth/me`: `usuario` sigue siendo el Admin autenticado. El objeto
  adicional `vistaPrevia` contiene `disponible`, `activa`, `rolId`, `rol`,
  `sucursalId` y `revision`. No interpretar sus campos como otra identidad.
- `GET /api/auth/preview/roles`: devuelve los siete roles del catalogo real,
  exclusivamente al Admin original local, incluso durante la vista previa.
- `POST /api/auth/preview/switch`: `{ "rolId": 2, "sucursalId": 160 }`.
  Es un ejemplo: los IDs efectivos se obtienen de los catalogos. Para un rol
  global `sucursalId` debe ser `null`.
- `POST /api/auth/preview/exit`: restaura el alcance original, sin ampliar la
  caducidad de la sesion ni iniciar una sesion nueva.
- Los POST requieren CSRF. Los cambios y las consultas de negocio requieren
  `X-FFDL-Context` con la revision obtenida de `/me` una vez cambiada la vista.
  Una revision ausente o antigua recibe 409 con `PREVIEW_CONTEXT_CHANGED`.
  `/me`, CSRF y logout permiten recuperar o cerrar una sesion desactualizada.

La sesion mantiene al Admin original para validar huella de seguridad, estado,
caducidad y revocacion. El contexto efectivo se reconstruye por peticion y se
utiliza tanto en las autoridades HTTP como en `AccesoExpedientes`. Los repositorios
conservan sus consultas actuales por sucursal. No se agregan permisos a otros roles:
por ejemplo, el modulo `/api/auditoria` sigue reservado a Admin.

Durante la vista previa se deniegan metodos HTTP distintos de GET, excepto los
POST concretos del selector y logout. No se permite volver a hacer login sobre la
sesion activa para saltarse el bloqueo. Las respuestas de vista previa no se
almacenan en cache. Las mutaciones de expedientes se rechazan tambien en los
servicios. El gestor transaccional rechaza transacciones de escritura cuando el
contexto es de vista previa y establece `SET TRANSACTION READ ONLY` para las
transacciones de consulta, incluidas las nuevas transacciones independientes.
No se altera el modo global de PostgreSQL ni las conexiones de otros usuarios.

El gestor conserva el dialecto de proteccion despues de su inicializacion: Spring
obtiene primero el dialecto del EntityManagerFactory. Se valida tambien la
compatibilidad de transacciones anidadas. Las pruebas comprueban el bloqueo SQL
con PostgreSQL, ademas de comprobar las respuestas HTTP.

Las peticiones de una misma sesion se serializan cuando se habilita la herramienta.
El cambio espera a las operaciones anteriores; no revierte escrituras que ya
hubieran terminado antes de activarse la vista. Los eventos del selector registran
fecha, accion, ID del Admin original, rol y sucursal en los logs del servidor,
sin insertar auditoria en PostgreSQL ni registrar contenidos de expedientes.

## Angular y referencia visual

Se reutilizan `Session`, los guards, el menu lateral y la cabecera. Las acciones de
edicion se ocultan en vista previa, pero la proteccion efectiva esta en Spring.
El cambio consulta `/me`, cancela respuestas anteriores y reconstruye el contenido
de las rutas. BroadcastChannel coordina las pestanas; si una pestana no recibe el
aviso, la revision del backend rechaza su siguiente consulta y exige recuperar
el contexto. Antes de cambiar voluntariamente se ejecuta la proteccion de
formularios con cambios pendientes. Un cambio recibido desde otra pestana retira
el contenido anterior para evitar mostrar datos de un alcance desactualizado.

Las rutas de vista previa habilitadas son resumen, consultas de casos y sus
fichas (incluida /demandados/:id con su casoId), y listado/detalle de actuaciones, que consultan la API. Los modulos
pendientes no muestran mocks como evidencia de permisos; sus APIs conservan la
autorizacion actual y se pueden verificar directamente. Integrarlos visualmente
queda fuera de este cambio.

Referencia: Figma oficial `elduU9d8AJ2YnjV0eVsBrA`, marco `1:2` (Resumen).
Se conservan logo local, Inter, azul `#00234B`, blanco y amarillo `#FFDE6A`.
El selector y la indicacion de solo lectura son una adaptacion de la cabecera,
ausentes en ese marco. El dialogo usa controles nativos, nombre accesible,
foco modal y cierre con Escape. La adaptacion a tableta/movil permite envolver
los elementos de la cabecera y limita el dialogo al ancho y alto disponibles.

## Verificacion y limites

```powershell
cd backend
.\mvnw.cmd verify
cd ../frontend
pnpm build
pnpm test --watch=false
```

Las pruebas usan PostgreSQL 17 temporal de Testcontainers con el inicializador
existente, que impide conectar a una base externa. Aunque la herramienta consulta
datos reales al utilizarse, sus pruebas automatizadas nunca escriben en la base
del usuario. Se verifican siete roles, dos sucursales, consultas por ID, rechazo
de escrituras, integridad, revision de contexto, CSRF, retorno, caducidad y logout.

`node frontend/docs/preview-review.cjs` comprueba la presentacion con Chrome
aislado y todas las peticiones API interceptadas, sin acceso a la base real.
Genera capturas en `frontend/.angular/preview-visual/`. Si existe una copia de
axe-core en `frontend/.angular/axe.min.js`, ejecuta WCAG A/AA en el dialogo.
Estas respuestas controladas solo verifican la interfaz; no son la evidencia
de autorizacion del backend, que proviene de las pruebas con PostgreSQL.

El modo no impide que otro cliente o una sesion normal modifiquen registros.
Consultar datos reales tiene implicaciones de confidencialidad y carga. No
exponer esta instancia local mediante tuneles/proxies publicos. Una credencial
PostgreSQL con privilegios minimos seria una defensa adicional; esta entrega no
crea cuentas, cambia privilegios ni modifica infraestructura.

## Resultados hist?ricos de la entrega inicial (2026-11-06)

- `mvnw.cmd verify`: 382 pruebas, sin fallos ni errores, con PostgreSQL temporal.
- `pnpm build`: compilacion de produccion correcta.
- `pnpm test --watch=false`: la ejecucion paralela paso inicialmente 487 pruebas;
  ejecuciones simultaneas con otras verificaciones presentaron timeouts. La
  verificacion final completa, incluyendo una regresion adicional, paso 488
  pruebas en serie con
  `pnpm test --watch=false --runner-config=.angular/vitest-preview.config.mjs`.
  Ese archivo temporal ignorado contiene:
  `export default { test: { maxWorkers: 1, fileParallelism: false } };`.
- Chrome: cambio a Asistente/sucursal 160, recarga y retorno; Escape devuelve el
  foco al selector; sin desbordamiento horizontal a 1440, 768 y 390 px.
- axe-core 4.10.3: cero infracciones WCAG A/AA en el dialogo en esos tres anchos.
  La herramienta de revision se carga desde un archivo temporal ignorado, sin
  agregar dependencias al proyecto.
- No se activaron la herramienta, seeds ni migraciones sobre la base actual.
  La comprobacion manual con sus registros reales queda pendiente de activacion.

## Archivos de la entrega

Backend (rutas relativas a `backend/src/main/java/com/ffdl/webjudicial/`):

- `auth/config/VistaPreviaConfig.java`
- `auth/config/VistaPreviaTransacciones.java`
- `auth/controller/VistaPreviaController.java`
- `auth/controller/AuthExceptionHandler.java`
- `auth/dto/VistaPreviaDto.java`
- `auth/dto/SesionResponse.java`
- `auth/security/AutorizacionEfectiva.java`
- `auth/security/AccesoExpedientes.java`
- `auth/security/SesionFilter.java`
- `auth/service/VistaPreviaService.java`
- `config/SecurityConfig.java`

Configuracion y pruebas:

- `backend/src/main/resources/application.properties`
- `backend/src/test/java/com/ffdl/webjudicial/auth/AuthSecurityTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/VistaPreviaConfigTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/VistaPreviaTests.java`

Frontend (rutas relativas a `frontend/src/app/`):

- `app.html`, `app.ts`
- `components/navbar/navbar.ts`, `components/navbar/navbar.scss`
- `core/http/session-interceptor.ts`
- `core/models/auth-api.ts`
- `core/services/auth-api.ts`
- `core/services/session.ts`, `core/services/session.testing.ts`
- `core/services/session.spec.ts`, `core/services/preview.spec.ts`

Documentacion y revision de interfaz:

- `frontend/docs/preview-review.cjs`
- `docs/vista-previa-permisos.md`

## Matriz vigente y validaci?n manual

La matriz aprobada y las comprobaciones de esta correcci?n se documentan en
[permisos-por-rol.md](permisos-por-rol.md). Asistente y Asesor legal crean,
consultan y modifican solo en su sucursal; ambos crean grupos mediante un caso.
Gerente de sucursal solo consulta su sucursal; Gerencia general, Auditoria y
Jefe de operaciones solo consultan globalmente. Admin conserva sus permisos.
Todas las vistas previas son exclusivamente de lectura. No se permite eliminar
f?sicamente casos, demandados, grupos, actuaciones ni documentos.

El acceso denegado a la ficha individual proced?a de la lista de rutas de
Session.canVisit: omit?a /demandados/:id y permissionGuard redirig?a antes del
GET. Se permite ?nicamente la consulta individual conectada, conservando el
bloqueo de rutas de edici?n y de m?dulos pendientes durante la vista previa.

## Catálogos conectados (Entrega 3)

La vista previa permite consultar Estados, Oficiales, Tipos de juicio y Tipos de
garantía; todas sus rutas de creación y edición permanecen bloqueadas. Los rótulos
de navegación ya no los presentan como pantallas pendientes. El distintivo de la
cabecera indica el rol simulado y solo lectura. Se conserva al Admin original, su
caducidad y su sesión; únicamente cambia el contexto temporal ya existente del
servidor. No se modifica la identidad, JWT, roles ni datos del usuario. Para probar
escrituras reales se requieren cuentas de prueba con sus roles reales.
