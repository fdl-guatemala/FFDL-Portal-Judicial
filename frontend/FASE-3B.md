# Fase 3B — Autenticación, sesión y permisos

Implementación frontend del 04/11/2026. Se preservan los cambios locales de 3A;
no se han realizado commits, push, despliegues, cambios backend, migraciones,
operaciones de base de datos ni cambios de dependencias.

## Comportamiento implementado

El login usa formulario reactivo, valida correo y campos obligatorios, bloquea
envíos duplicados y muestra carga y mensajes de error sin detalles internos.
Al finalizar descarta la contraseña del formulario. No se registran credenciales
ni tokens. La secuencia es POST login → JWT provisional en memoria → GET me →
identidad confirmada. La identidad del login no sustituye la confirmación de me.

Session conserva usuario, rol, sucursal y plazo de expiración mediante signals.
Expira en el menor plazo entre el exp del JWT y expiresIn contado desde el inicio
de la solicitud. Leer exp es una ayuda de interfaz: Angular no verifica la firma
ni obtiene permisos de claims; Spring Boot sigue validando cada petición.
Un temporizador limpia la sesión y vuelve al login; guards e interceptor también
comprueban el reloj para contemplar pestañas suspendidas.

JWT únicamente en memoria. No hay localStorage, sessionStorage, cookies de sesión,
persistencia, refresh tokens ni nuevos endpoints. Recargar o cerrar la pestaña
pierde la sesión. «Mantener sesión iniciada» permanece deshabilitado y explicado.
Cerrar sesión limpia token, identidad, nombre de sucursal y temporizador, y cancela
la confirmación de identidad y consulta de sucursal pendientes. Una respuesta
tardía no puede restaurar la sesión cerrada. El cierre es local: no revoca un JWT
ya emitido en el servidor, pues no existe un contrato de revocación individual.

Las rutas privadas exigen autenticación. La autorización se verifica además para
listados, detalle y rutas de creación/edición, incluso al navegar entre hijos.
Login redirige cuando ya existe sesión válida. Los destinos de retorno se limitan
a rutas internas existentes y permitidas: se rechazan URLs externas, protocolos,
doble barra, barras invertidas, controles, rutas codificadas ambiguas, outlets,
parámetros de matriz y rutas no reconocidas. Panel y Resumen siguen separados en
`/panel-control` y `/dashboard`. Las rutas y sus componentes continúan diferidos.

El JWT conserva la limitación al origen y límite de ruta de la API, excluyendo
login. El nuevo interceptor de sesión actúa después del JWT: un 401 invalida solo
si la petición llevaba el token que todavía está vigente en memoria. Un 401 de
otra API, sin token o de un token anterior no cierra una sesión posterior.
Un 403 se propaga sin invalidar la sesión. No se añaden reintentos de escritura,
recarga automática ni resolución automática de conflictos 409.

## Endpoints y sucursal

| Endpoint | Uso |
| --- | --- |
| POST `/api/auth/login` | Recibe correo/contrasena; respuesta accessToken/tokenType/expiresIn/usuario |
| GET `/api/auth/me` | Confirma usuario y permisos vigentes con Bearer JWT |
| GET `/api/sucursales/{id}` | Obtiene el nombre de la sucursal del usuario confirmado |

Antes de utilizar sucursales se revisaron SecurityConfig, SucursalController,
SucursalService y las pruebas existentes de catálogos. La regla GET de
`/api/sucursales/**` exige autenticación, sin restricción de rol; el servicio no
añade otra restricción. Por tanto los siete roles autenticados pueden consultar
el catálogo. Esto es evidencia del código; no una prueba autenticada contra el
servidor en ejecución. No se cambiaron permisos para habilitar esta consulta.

La cabecera consulta solo sucursalId recibido de me. Si falla o el ID no coincide,
mantiene «Sucursal N»; nunca toma nombres del MockStore. Para un usuario sin
sucursal solo muestra alcance global si su rol es Admin, Gerencia general o
Auditoria; los demás muestran «Sin sucursal asignada» y no acceden a expedientes.

## Matriz implementada

| Operación/ruta | Admin | Asistente | Asesor legal / Gerente de sucursal / Jefe de operaciones | Gerencia general / Auditoria |
| --- | --- | --- | --- | --- |
| Panel, Resumen y consulta de expedientes | Global | Su sucursal | Su sucursal | Global |
| Crear/editar casos, demandados, actuaciones, documentos | Permitido | Su sucursal | Su sucursal | Denegado |
| Consultar grupos | Visibles según backend | Su sucursal | Su sucursal | Visibles según backend |
| Editar grupos vinculados | Permitido | Su sucursal | Su sucursal | Denegado |
| Crear grupo independiente (`/grupos/nuevo`) | Permitido | Denegado | Denegado | Denegado |
| Usuarios | Administración | Denegado | Denegado | Denegado |
| Catálogos: consulta | Permitido | Permitido | Permitido | Permitido |
| Catálogos: creación/edición | Permitido | Denegado | Denegado | Denegado |
| Auditoría: consulta | Permitido | Denegado | Denegado | Denegado |

Los operativos necesitan sucursal para expedientes. La visibilidad global de
grupos conserva las restricciones del backend sobre grupos huérfanos.
El rol técnico es `Auditoria`, sin tilde. No se deduce autoridad de rolId ni de
los nombres o ejemplos de Figma. Un rol no reconocido solo conserva consulta de
catálogos autenticada, conforme al contrato, y carece de permisos de expedientes.

Admin y Asistente pueden crear/vincular grupos mediante las operaciones del caso
expresamente autorizadas por el backend. Esta fase documenta ese permiso pero no
añade el flujo: `/grupos/nuevo` representa creación independiente y sigue reservado
a Admin. Ningún rol puede eliminar casos, demandados, grupos, actuaciones o
documentos. El frontend no introduce botones ni flujos de eliminación.

Los módulos aún no conectados conservan datos y operaciones simulados; ahora usan
la identidad real para sus permisos visuales. No se habilitó ningún CRUD real.
Existe un aviso visible sobre esos datos ficticios. El selector de perfiles se
retiró de producción; las identidades simuladas quedan en una utilidad exclusiva
de pruebas. Ocultar una opción no sustituye la autorización de Spring Boot.

## Comparación con Figma

Referencia: [FFDL Portal Judicial](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL-%7C-Portal-Judicial-%E2%80%94-Propuesta-de-interfaz).
Se revisaron 24:2 (login), 24:29 (panel), 25:187 (usuarios) y 1:2 (resumen).
El contexto del panel agotó el tiempo de espera; su captura sí pudo consultarse.
Se implementó desde el contexto del login y de la navegación, adaptándolo a
Angular/SCSS, sin React, Tailwind ni nuevas bibliotecas de interfaz.

El login conserva el reparto 598/842 sobre 1440px, colores #00234B/#FFDE6A/#FFFFFF,
textos institucionales, logotipo, puntos amarillos, pie y formulario de 470px.
El logo ocupa la caja de 290×110 del diseño con object-fit:contain. Se usa Inter
variable local con su licencia. Los dos recursos de logo se descargaron de sus
respectivos nodos Figma; ninguna URL temporal es una dependencia de ejecución.
La cabecera utiliza la caja de logotipo de 182×58; el menú blanco tiene selección
amarilla y las secciones Espacio de trabajo y Administración.

Cambios deliberados frente al prototipo: controles reales vacíos, campos y estados
accesibles, explicación de sesión no persistente, botón de salida e identidad real.
Se elimina «Sin autenticación real» del login y «Admin · Demo» de la cabecera.
Los catálogos siguen consultables por autenticados, aunque el diseño los agrupe
en Administración. No se rediseñaron tablas, indicadores ni las otras vistas.

La revisión con Chrome headless incluye escritorio 1440×930 y móvil 390×844:
fuente y logotipo cargados, sin desbordamiento horizontal; en móvil las columnas
se apilan y el formulario se alcanza mediante desplazamiento vertical.
Capturas y resultados locales (generados, ignorados por Git):

- `.angular/review-3b/login-desktop.png` y `login-mobile.png`.
- `.angular/review-3b/navigation-Admin.png`, `navigation-Asistente.png` y `navigation-Auditoria.png`.
- `.angular/review-3b/review.json` y `navigation.json`.

Las verificaciones del menú en navegador usan respuestas interceptadas de prueba,
no cuentas ni credenciales reales. No constituyen login real contra Spring Boot.

## Archivos de 3B

Modificados (rutas bajo frontend):

- `src/app/app.config.ts`, `app.html`, `app.routes.ts`, `app.ts`, `app.spec.ts`.
- `src/app/components/form-field/form-field.ts`.
- `src/app/components/navbar/navbar.ts`, `components/sidebar/sidebar.ts`.
- `src/app/core/guards/access.ts`.
- `src/app/core/services/session.ts`, `mock-store.ts`, `mock-store.spec.ts`, `judicial-view.spec.ts`.
- `src/app/features/auth/login.ts` y `src/styles.scss`.

Creados:

- `src/app/core/http/session-interceptor.ts`.
- `src/app/core/services/permissions.ts`, `sucursal-api.ts`, `session.spec.ts`, `session.testing.ts`.
- `src/app/features/auth/login.html`, `login.scss`, `login.spec.ts`.
- `src/app/components/navbar/navbar.scss`, `components/sidebar/sidebar.scss`.
- `public/brand/ffdl-logo.png`, `ffdl-logo-header.png`.
- `public/fonts/InterVariable.woff2`, `Inter-LICENSE.txt`.
- `FASE-3B.md`.

Los archivos ya modificados o sin seguimiento de 3A se conservaron. angular.json,
proxy, entornos, AuthApi, ApiToken, tipos API e interceptores de JWT/error no se
reemplazaron. La documentación histórica no se reescribió.

## Validación y pendientes

La referencia previa volvió a pasar: 37 pruebas y compilación correcta.
La nueva suite conserva esas pruebas (adapta los fixtures de los módulos mock)
y añade login, carga, mensajes, sesión, limpieza, expiración, permisos de siete
roles, rutas hijas, menús, destinos de retorno, 401/403 y carreras de autenticación.
Resultados finales ejecutados:

| Comprobación | Resultado |
| --- | --- |
| `pnpm exec tsc --noEmit -p tsconfig.spec.json` | Sin errores |
| `pnpm test --watch=false` | 89 aprobadas en 7 archivos: 37 previas y 52 nuevas |
| `pnpm build` (producción) | Correcto; sin errores de presupuesto |
| Servidor Angular de desarrollo | Compiló y permitió revisar en Chrome |
| `git diff --check` | Sin errores |
| Bundle de producción | Sin TestSession, selector de perfiles ni fixtures de credenciales de pruebas |
| Axe 4.10.3, login escritorio/móvil | 0 infracciones y 0 comprobaciones incompletas; 38 reglas aprobadas por tamaño |
| Axe, cabecera/menú con Admin, Asistente y Auditoria | 0 infracciones y 0 incompletas; 17 reglas aprobadas por rol |

La auditoría se ejecutó con etiquetas WCAG 2 A/AA, WCAG 2.1 AA y best-practice.
No equivale a certificar todo el producto ni las vistas fuera de alcance.
Se corrigió la etiqueta aria-label del asterisco del FormField existente:
el marcador es ahora decorativo y el input comunica aria-required.
Un error inicial de tipado al distinguir auditoría de Entity se corrigió antes
de la ejecución final completa. Axe y los scripts temporales de revisión se usan
solo bajo .angular; no se instalaron dependencias nuevas ni se añadieron al bundle.
La revisión del logo detectó una advertencia de proporción en NgOptimizedImage:
se conserva su caja Figma mediante un contenedor y fill/object-fit:contain.
Las pruebas detectaron que Angular 22 rechaza sizes en píxeles en ese modo;
se retiró ese atributo y se desactivó la generación de srcset para el PNG local
sin servicio de transformación. La geometría y la carga se volvieron a verificar.

Spring Boot no estaba accesible en localhost:8080 durante esta implementación.
Se respeta la confirmación previa del usuario sobre el proxy, pero el login real
y GET me/sucursal autenticados siguen pendientes de ejecución. No se crearon
usuarios ni se consultaron secretos para suplir esta ausencia. Maven no se ejecutó;
las 339 pruebas backend corresponden al resultado informado por el usuario.

Para 3C, primero verificar login/me/sucursal con una cuenta autorizada en el entorno
local, sin publicar credenciales; luego revisar el contrato de registro completo,
versiones y conflicto 409 antes de conectar los formularios existentes.
La identidad de interfaz se confirma al autenticar; cambios posteriores de rol o
sucursal siguen siendo aplicados inmediatamente por Spring Boot en cada solicitud.
Esta fase no añade sondeo periódico de me ni renovación de tokens.

No se inicia 3C. Persistencia y revocación de sesión requieren decisiones futuras;
no son promesas de la opción deshabilitada del login.
