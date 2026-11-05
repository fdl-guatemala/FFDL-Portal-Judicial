# Autenticacion HttpSession ? implementacion pendiente de validacion manual

Fecha: 05/11/2026. Arquitectura vigente: una instancia Spring Boot y sesiones
exclusivamente en memoria mediante HttpSession y Spring Security. Este documento
sustituye la propuesta SQL anterior. No se inicia el bloque 2 de integracion.

## Comprobacion previa de la base local

Se identifico el contenedor existente webjudicial-dev-db-1, PostgreSQL 17,
publicado exclusivamente en 127.0.0.1:5433. Se ejecuto psql -X con ON_ERROR_STOP=1
usando el usuario y base configurados dentro del contenedor, sin leer ni imprimir
contrasenas y sin modificar .env. La transaccion fue explicitamente READ ONLY:

    BEGIN READ ONLY;
    SELECT current_database(), current_user;
    SELECT n.nspname AS esquema,c.relname AS objeto,c.relkind
      FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace
      WHERE c.relname='sesiones_autenticacion';
    SELECT count(*) FROM information_schema.tables
      WHERE table_schema='public' AND table_type='BASE TABLE';
    COMMIT;

Resultado: base webjudicial, usuario webjudicial, cero objetos llamados
sesiones_autenticacion en cualquier esquema, trece tablas publicas. No se encontro
la tabla de 003; se retiraron solo los archivos autorizados, sin rollback ni DROP.
Esto comprueba el estado actual, no reconstruye operaciones historicas externas.
No se ejecuto ninguna migracion ni escritura en la base local. 001, 002 y
DB_judicial.sql permanecen intactos. Las suites historicas de migracion solo
trabajan con esquemas temporales dentro de Testcontainers.

## Contratos HTTP definitivos

| Metodo y ruta | Entrada | Resultado |
| --- | --- | --- |
| GET /api/auth/csrf | Sin autenticacion | 204; inicializa cookie CSRF si falta |
| POST /api/auth/login | JSON correo, contrasena, mantenerSesion (opcional, false por defecto); cookie/cabecera CSRF | 200; sesion nueva, cookie segun modalidad y token CSRF nuevo |
| GET /api/auth/me | Cookie de sesion | 200 con identidad actual, expiresAt y persistente |
| POST /api/auth/logout | Cookie de sesion, cookie/cabecera CSRF | 204; invalida sesion, borra cookie y renueva CSRF |

Login y me devuelven:

    {"usuario":{"id":11,"nombre":"Usuario","correo":"usuario@example.test","rolId":2,"rol":"Asistente","sucursalId":7},"expiresAt":"2026-11-05T13:00:00Z","persistente":false}

No hay accessToken, refresh token ni identificador de sesion en JSON. Las
respuestas auth usan Cache-Control: no-store. Credenciales/sesion invalidas: 401;
permisos insuficientes o CSRF: 403; entrada invalida: 400; fallo de acceso a usuarios
persistidos: 503 generico. Logout es idempotente y no necesita PostgreSQL.

## Almacenamiento y vencimiento

El contenedor genera el identificador criptografico; HttpSession almacena el
SecurityContext y metadatos privados (usuario, huella de seguridad, expiresAt y
modalidad). HttpSessionSecurityContextRepository guarda el contexto al autenticar.
SessionRegistryImpl identifica y revoca sesiones; HttpSessionEventPublisher
retira entradas cuando el contenedor destruye sesiones. No hay otro almacen de
tokens, nuevas dependencias, tabla, Redis ni sesiones serializadas en disco.

Se configura persistent=false y tracking-modes=cookie. Arrancar con persistencia
habilitada se rechaza. La huella utiliza ademas una clave efimera del arranque:
una sesion no puede validarse con otra instancia. Reiniciar invalida todas las
sesiones, incluso si la cookie persistente sigue en el navegador.

Un Clock UTC inyectable fija el vencimiento al login: 3600 o 604800 segundos.
Nunca se actualiza expiresAt por actividad. El filtro rechaza exactamente cuando
ahora >= expiresAt. El intervalo de inactividad nativo se ajusta al tiempo absoluto
restante para evitar el timeout predeterminado de treinta minutos; no se usa como
sustituto del limite absoluto. El contenedor elimina sesiones abandonadas mediante
su limpieza habitual; la autorizacion siempre aplica la comprobacion estricta.

Cada login invalida la sesion anterior y crea otra mediante la estrategia de
fijacion de Spring Security. Las respuestas normales no reemiten la cookie ni
prolongan Max-Age. Los JWT anteriores no son una via alternativa.

## Cookies, CSRF y despliegue

| Entorno | Cookie de sesion | Cookie CSRF |
| --- | --- | --- |
| Produccion HTTPS | __Host-FFDL-SESSION | __Host-XSRF-TOKEN |
| Dev HTTP local | FFDL-SESSION | XSRF-TOKEN |

Sesion: HttpOnly, Path=/, sin Domain, SameSite=Lax y Secure en produccion.
Sin marcar: sin Max-Age/Expires. Marcada: Max-Age=604800; el servidor conserva
su limite original aunque el navegador guarde la cookie mas tiempo.

Se reemplaza la cookie emitida por el contenedor, evitando dos cabeceras de la
misma cookie y preservando la cookie CSRF. No se cambia configuracion global de
cookies segun cada usuario. La excepcion HTTP solo arranca con dev como unico
perfil. No ejecutar dev en produccion.

CSRF usa CookieCsrfTokenRepository: cookie legible por Angular y cabecera
X-XSRF-TOKEN. El token no es la credencial de autenticacion. GET csrf se completa
antes del primer login; login y logout cambian el token. No se aceptan tokens
CSRF en URL/formulario. Angular selecciona el nombre por entorno y deja que el
navegador envie la cookie HttpOnly. Se conserva /api bajo el mismo origen con
proxy en desarrollo; no se amplia CORS. El proxy empresarial HTTPS debe preservar
Set-Cookie, Cookie y cabeceras CSRF y evitar cache de respuestas autenticadas.

## Usuarios, transacciones y revocacion

Cada peticion comprueba usuario existente/activo, registro de sesion, vencimiento
y huella de los campos de seguridad actuales. Se reconstruyen las autoridades;
AccesoExpedientes conserva la autorizacion por rol y sucursal en servicios.

La huella HMAC vive solo en RAM y deriva de ID, correo, hash BCrypt, rol y sucursal.
Nunca se guarda una contrasena/hash BCrypt en el principal ni en el navegador.
El nombre y la version generica de usuario no forman parte de la huella.

UsuarioService distingue cambios reales: desactivacion/reactivacion, contrasena,
correo, rol y sucursal. Revoca despues del commit; tambien revoca al eliminar un
usuario. Corregir un nombre mantiene la sesion y conserva el hash BCrypt si la
contrasena no cambio. No se necesitan columnas ni cambios del contrato de usuario.
Se conservan @Version y las verificaciones optimistas existentes.

Hay 64 bloqueos locales reutilizables para coordinar login y cambios de seguridad
por usuario hasta afterCompletion. Son coordinacion transaccional, no otro gestor
de sesiones. Se respetan el bloqueo Admin y el bloqueo de fila ya existentes.
Antes de esperar, login obtiene solo el ID mediante proyeccion escalar, para no
reutilizar credenciales antiguas de la cache JPA. Las sesiones se registran dentro
de la transaccion; un rollback las invalida. La revocacion afterCommit se ejecuta
antes de liberar la coordinacion. Una desactivacion seguida de reactivacion no
revive sesiones anteriores. Un rollback administrativo conserva las sesiones.

No se amplia AuditoriaService. La auditoria de usuario sigue compartiendo su
transaccion. No se agregan logs de tokens/cookies/cuerpos ni una bitacora persistente
de login/logout. La memoria se pierde al reiniciar, conforme a la decision aprobada.

## Angular

El checkbox es funcional y se conserva el diseno. Session recupera me una sola
vez para consumidores simultaneos; guards esperan esa comprobacion. La identidad
y permisos permanecen en signals. El temporizador usa expiresAt y vuelve a
comprobar el reloj al validar; no renueva sesiones.

401 limpia estado; 403 conserva identidad y muestra acceso denegado. Errores de
conexion durante recuperacion permiten reintento. Logout limpia la interfaz de
inmediato y confirma invalidacion en servidor; si falla, bloquea otro login y
ofrece reintentar. Un unico marcador no sensible ffdl-logout-pending en sessionStorage
permite recordar ese cierre pendiente tras recargar; nunca contiene identidad,
contrasena ni token y no concede acceso.

BroadcastChannel comunica logout, confirmacion y cambio de identidad entre
pestanas. Un contador de generacion y cancelacion de solicitudes impide restaurar
identidades con respuestas antiguas. Web Locks serializa login/logout entre
pestanas cuando esta disponible, incluyendo peticiones que terminan tras cancelar
una suscripcion; sin esa API se conserva la proteccion de identidad por generacion.
Los campos financieros y modulos judiciales no cambian.

## Inventario de esta etapa

Eliminados exclusivamente de la propuesta SQL:

- database/migrations/003_sesiones_autenticacion.sql
- backend/src/main/java/com/ffdl/webjudicial/auth/entity/Sesion.java
- backend/src/main/java/com/ffdl/webjudicial/auth/repository/SesionRepository.java
- backend/src/test/java/com/ffdl/webjudicial/auth/MigracionSesionesTests.java

Eliminados al retirar Bearer del cliente:

- frontend/src/app/core/http/api-token.ts
- frontend/src/app/core/http/jwt-interceptor.ts

Creados:

- frontend/src/app/core/http/credentials-interceptor.ts
- backend/src/test/java/com/ffdl/webjudicial/support/SesionFixtures.java

Modificados en backend (rutas relativas a backend/):

- pom.xml: retirar recurso 003; sin cambio de dependencias.
- SESIONES-SEGURAS.md: este informe sustituye la propuesta SQL.
- src/main/java/com/ffdl/webjudicial/auth/config/SesionConfig.java
- src/main/java/com/ffdl/webjudicial/auth/controller/AuthController.java
- src/main/java/com/ffdl/webjudicial/auth/service/AuthService.java
- src/main/java/com/ffdl/webjudicial/auth/service/SesionService.java
- src/main/java/com/ffdl/webjudicial/auth/security/SesionCookies.java
- src/main/java/com/ffdl/webjudicial/auth/security/SesionFilter.java
- src/main/java/com/ffdl/webjudicial/config/SecurityConfig.java
- src/main/java/com/ffdl/webjudicial/usuarios/repository/UsuarioRepository.java
- src/main/java/com/ffdl/webjudicial/usuarios/service/UsuarioService.java
- src/main/resources/application.properties
- src/main/resources/application-dev.properties
- src/test/java/com/ffdl/webjudicial/auth/AuthSecurityTests.java
- src/test/java/com/ffdl/webjudicial/auth/AutorizacionSucursalTests.java
- src/test/java/com/ffdl/webjudicial/auth/SesionConcurrenciaTests.java
- src/test/java/com/ffdl/webjudicial/auth/SesionCookiesTests.java
- src/test/java/com/ffdl/webjudicial/auth/SesionReinicioTests.java
- src/test/java/com/ffdl/webjudicial/auth/SesionesSegurasTests.java
- src/test/java/com/ffdl/webjudicial/concurrencia/VersionesModulosTests.java
- src/test/java/com/ffdl/webjudicial/support/IsolatedPostgresInitializer.java

Modificados en frontend (rutas relativas a frontend/):

- src/app/app.config.ts
- src/app/core/guards/access.ts
- src/app/core/http/session-interceptor.ts
- src/app/core/http/api.spec.ts
- src/app/core/models/auth-api.ts
- src/app/core/services/auth-api.ts
- src/app/core/services/session.ts
- src/app/core/services/session.spec.ts
- src/app/core/services/session.testing.ts
- src/app/features/auth/login.ts, login.html y login.spec.ts
- src/environments/environment.ts y environment.development.ts
- Fixtures de transporte de src/app/features/casos/case-summary.spec.ts,
  src/app/features/casos/edicion/edicion-routes.spec.ts y
  src/app/features/actuaciones/actuacion-routes.spec.ts.

Se conservan cambios previos, respaldos, SCSS, componentes judiciales, reglas
financieras, permisos, migraciones 001/002, DB_judicial.sql, Compose, .env y
backend/.gitignore. Las clases JWT retiradas en la etapa previa no se restauran.

## Pruebas y compilaciones ejecutadas

- Backend: mvnw.cmd -o verify: BUILD SUCCESS, 366 pruebas, cero fallos, cero
  errores y cero omitidas. JAR compilado y empaquetado.
- Frontend: pnpm test --watch=false: 416 pruebas, 18 archivos, todas aprobadas.
  Se uso VITEST_MAX_WORKERS=1 y NG_BUILD_MAX_WORKERS=2 para limitar recursos.
- pnpm build: produccion correcta; pnpm build --configuration development:
  desarrollo correcto. Sin actualizar dependencias.
- git diff --check sobre backend, frontend/src y database: sin errores.

Backend incluye 50 pruebas HTTP de seguridad, 103 de sucursal, 16 de sesiones,
cinco de concurrencia de sesiones, dos de cookies/logout sin PostgreSQL y dos con
servidor HTTP real/reinicio. Se conservan las suites financieras, judiciales,
versionado, auditoria, ultimo Admin, bootstrap e aislamiento Testcontainers.

El servidor HTTP real usa un puerto aleatorio en Testcontainers y verifica una
unica cookie de sesion, atributos, ambas modalidades, recuperacion por cookie,
logout y rechazo de la cookie persistente tras cerrar/recrear el servidor. La
cookie Secure se reproduce explicitamente en loopback HTTP para probar el
protocolo: esto no sustituye una prueba de navegador sobre HTTPS. No se debilitan
cookies de produccion para ejecutar esa prueba.

Incidencias corregidas: fixtures anteriores de JWT/SQL y login sin opcion;
expectativa antigua de conservar sesion tras cambiar sucursal (ahora exige 401 y
una sesion nueva, conservando la comprobacion de aislamiento); cache JPA antes
del bloqueo, rotacion de sesiones y propiedades de cookie en el contexto HTTP de
pruebas. Los timeouts de frontend con workers paralelos desaparecieron al ejecutar
con un worker. No se eliminaron pruebas judiciales para ajustar cifras: los
conteos historicos 424 frontend / 339 backend describian otra cobertura de auth.

Logs locales ignorados por Git: backend/target/http-session-final-verify.log,
frontend/.angular/http-session-verified-tests.log, http-session-build.log y
http-session-build-dev.log (estos ultimos en frontend/.angular/).

## Validacion manual y limitaciones

Pendiente de validacion del usuario. Probar con cuentas reales y HTTPS empresarial:

1. Iniciar sin marcar; recargar; revisar cookie no persistente y usuario/sucursal.
2. Iniciar marcado; cerrar/reabrir navegador mientras Spring sigue ejecutandose.
3. Probar dos pestanas: logout, nuevo login, cierres pendientes y respuestas lentas.
4. Desconectar red durante recuperacion/logout: comprobar mensajes, bloqueo de
   login mientras el cierre esta pendiente y reintento.
5. Desde otra cuenta Admin, corregir nombre (mantiene sesion) y cambiar rol,
   sucursal, correo o contrasena (requiere login nuevo); desactivar/reactivar.
6. Reiniciar Spring: las cookies anteriores deben recibir 401, sin recuperacion.
7. Revisar los siete roles y aislamiento; acceso directo a URL de 3A?3G/bloque 1.
8. Verificar certificados, proxy, Secure/HttpOnly/SameSite, CSRF y ausencia de
   cache/logs de cabeceras sensibles. No habilitar logs detallados de credenciales.

El navegador puede restaurar cookies no persistentes; no existe deteccion fiable
al cerrarlo. Todas las pestanas del mismo perfil comparten identidad. Un fallo de
red impide prometer revocacion confirmada; una respuesta perdida tras el commit
puede reintentarse. Revocar no deshace operaciones ya terminadas. La instancia
unica pierde sesiones por reinicio/caida; no es una arquitectura multiinstancia.
Se debe vigilar consumo de memoria/capacidad del contenedor. La UI usa reloj del
cliente solo como ayuda; la seguridad y el limite absoluto los impone el servidor.

No se realizaron commits, push, despliegues ni trabajos del bloque 2.
