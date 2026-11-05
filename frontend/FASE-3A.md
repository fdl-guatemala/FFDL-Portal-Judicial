# Fase 3A: infraestructura HTTP

No se conectan pantallas: Login, Session, guards, MockStore y JudicialView siguen
siendo de demostración. No se han cambiado diseño, rutas, backend ni base de datos.

## Configuración

`app.config.ts` registra HttpClient una sola vez, con interceptores funcionales.
`API_BASE_URL` obtiene la base central de `src/environments/environment.ts`.
El build de desarrollo sustituye ese archivo por `environment.development.ts`.
Ambos usan `/api`; las bases se cambian en esos archivos, nunca en cada servicio.
También puede sustituirse el token de inyección en pruebas.

`pnpm start` utiliza exclusivamente en su configuración development el proxy
`proxy.conf.json`: `/api/**` hacia `http://localhost:8080`. No reescribe rutas.
El proxy no se incluye en el build ni se activa con serve de producción.
La URL base puede incluir una URL absoluta autorizada si se necesita otro origen.
En producción `/api` requiere enrutamiento del mismo origen; una URL absoluta
requiere CORS autorizado en el servidor. Ninguna de esas configuraciones de
despliegue está implementada ni modificada en esta fase.

## Servicios y seguridad

`AuthApi.login({ correo, contrasena })`: POST `/api/auth/login`, respuesta
`{ accessToken, tokenType, expiresIn, usuario }`. expiresIn se expresa en segundos.
`AuthApi.me()`: GET `/api/auth/me`, devuelve UsuarioAutenticadoDto.
No se implementan CRUD adicionales ni se almacenan respuestas automáticamente.

`ApiToken` ofrece set/clear y lectura readonly en memoria, inicialmente null.
No hay localStorage, sessionStorage, cookies ni persistencia. Un reload pierde
el token. La decisión de sesión definitiva queda para 3B: almacenamiento accesible
a JavaScript implica exposición ante XSS; cookies HttpOnly requerirían evaluar
contrato de servidor y CSRF. Esta preparación no adopta esos mecanismos.

El JWT se adjunta solo al origen y ruta de la API configurada, excluyendo login
(también con query o barra final). No se reemplaza Authorization explícito.
No hay refresh, renovación, redirecciones, decodificación de roles ni login automático.

`ApiError` mantiene status y HttpErrorResponse original (cuerpo y cabeceras).
Los mensajes centralizados cubren 0, 400, 401, 403, 404, 409, 500 y otros errores.
Status 0 indica fallo de transporte, que también puede incluir bloqueo CORS.
No se muestran mensajes arbitrarios del servidor automáticamente.
No hay reintentos, recargas de registros ni descartes de formularios ante 409.
Las futuras pantallas deben conservar cambios y permitir revisión explícita.

## Contratos

Los tipos de expedientes son de **respuesta**, no payloads de escritura.
Incluyen version numérica; los payloads futuros deberán distinguir creación y
actualización, campos read-only y versión esperada. Grupo no tiene sucursalId.
Fechas y timestamps se mantienen como strings ISO, sin conversión de zona.
Los campos nullable se distinguen de propiedades omitidas.

El backend serializa BigDecimal como números JSON; ImporteJson refleja ese
contrato, sin convertir importes a strings ni calcular con coma flotante.
No constituye un tipo decimal exacto para aritmética. Antes de introducir cálculos
monetarios debe definirse una representación decimal apropiada. Saldo, costas y
total históricos pueden ser null: desconocido no significa cero.

## Verificación

Ejecutar desde frontend: `pnpm build` y `pnpm test --watch=false`.
Las pruebas nuevas usan HttpTestingController: son HTTP **simulado**, no conexión
real. Cubren contratos, URLs, Bearer, exclusión de destinos/login y errores sin reintento.
Se conservan las 14 pruebas originales del prototipo.

Resultados ejecutados el 04/11/2026: `pnpm build` correcto;
`pnpm test --watch=false`: 37 pruebas aprobadas en 5 archivos (14 previas + 23 nuevas).
`pnpm exec tsc --noEmit -p tsconfig.spec.json` finalizó sin errores de tipos.
Un fallo inicial de una prueba nueva se corrigió: TestBed debe recibir el override
del proveedor antes de instanciar sus servicios. La ejecución final pasó completa.

Con Spring Boot iniciado por el procedimiento habitual (sin seeds ni migraciones),
iniciar `pnpm start` y consultar `http://localhost:4200/api/auth/me` sin token.
Una respuesta 401 JSON con `WWW-Authenticate: Bearer` permite verificar transporte
por el proxy sin credenciales ni escrituras. No acredita una sesión autenticada.
Si devuelve HTML, revisar que la ruta llegó al proxy y no al fallback Angular.
En esta sesión localhost:8080 no estaba disponible; conexión real pendiente.

## Discrepancias documentales

Se conserva la documentación histórica: ESTADO_PROYECTO describe en su sección
antigua ausencia de frontend/Git, pero ambos existen. Su actualización 2C dice que
002 no se aplicó; el usuario confirma aplicación y 339 pruebas backend aprobadas.
Ese resultado no se volvió a ejecutar en 3A.
JUDICIAL-PENDIENTES dice que no existe totalCobrar; DemandadoDto ya lo expone.
Versiones instaladas observadas: Angular 22.2.4, CLI 22.2.5, TypeScript 6.0.3,
Vitest 5.0.5. No se actualizaron dependencias.

Pendiente 3B: integrar login y sesión reales, acordar almacenamiento/expiración,
conectar permisos y guards con identidad real, tratar 401/403 en presentación y
verificar login/me autenticados en un entorno autorizado.
