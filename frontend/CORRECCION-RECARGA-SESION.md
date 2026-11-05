# Corrección de recuperación de sesión al recargar

Fecha: 2026-11-05. Alcance: exclusivamente frontend. Pendiente de validación en Firefox.

## Cambios

- `src/app/core/guards/access.ts`: autenticación y autorización esperan la misma recuperación antes de decidir. Un arreglo de guards no ejecuta cada guard después de resolver el anterior. El guard del login muestra el error recuperable sin iniciar una segunda petición y respeta el retorno autorizado.
- `src/app/core/services/session.ts`: el reintento recibe el destino original y evita reintentos simultáneos. Conserva los mecanismos existentes de recuperación compartida, generación, cancelación y expiración.
- `src/app/features/auth/login.ts` y `login.html`: pasan `returnUrl` al reintento; el botón se deshabilita durante la recuperación.
- `src/app/core/guards/access.spec.ts`: cobertura de navegación inicial con sesión sin inicializar, guards combinados e independientes, 200 pendiente, 401, error de conexión, reintento y URLs completas.
- `src/app/core/services/session.spec.ts`: prueba adicional de cancelación de una recuperación pendiente cuando se autentica una identidad posterior.
- `docs/auth-recovery-review.cjs`: comprobación reproducible en Chrome con perfil temporal aislado; intercepta las peticiones autenticadas y verifica al final el 401 real anónimo de Spring Boot.

No se modificaron backend, reglas de permisos, PostgreSQL, dependencias ni configuración del proyecto. No se ejecutaron migraciones, commits, push ni despliegues. Se conservaron los cambios locales anteriores.

## Resultados

| Verificación | Resultado |
| --- | --- |
| `pnpm build` | Correcta, compilación de producción |
| Regresión completa con un worker | 428 pruebas aprobadas, 19 archivos, código de salida 0 |
| Dos ejecuciones con paralelismo predeterminado | Fallaron exclusivamente por timeout: 5 y 4 pruebas, respectivamente; variaron las pruebas afectadas |
| Chrome: Admin en `/dashboard` | Carga inicial y tres recargas correctas, una petición a `/me` por carga |
| Chrome: Admin en `/panel-control?origen=recarga#panel` | Carga y recarga conservan la URL completa |
| Chrome: ficha `/casos/registrados/80?origen=recarga#general` | Carga y recarga correctas para Admin y Asistente |
| Chrome: Asistente en `/dashboard` | Acceso autorizado |
| Chrome: Asistente en `/usuarios` | Acceso denegado, sesión conservada |
| Chrome: `/me` 401 | Login con `returnUrl` completo y sin segunda recuperación |
| Chrome: pérdida de conexión | Error recuperable en login, sin mensaje de expiración ni segunda petición automática |
| Chrome: reintento después de recuperar conexión | Una petición y vuelta al destino con parámetros y fragmento |
| Spring Boot real, sesión anónima | `/api/auth/me` responde 401 directamente y mediante el proxy; ruta protegida conduce al login |
| Spring Boot real, usuarios autenticados | Pendiente: se solicitaron cuentas de prueba; no se crearon ni modificaron usuarios |
| Firefox | Pendiente de validación del usuario |

Las comprobaciones autenticadas en Chrome usaron respuestas HTTP interceptadas, con `/me` retrasado 500 ms y datos ficticios. No prueban la autenticación real ni el aislamiento del backend. Las pruebas automatizadas también conservan la cobertura existente de 401/403, siete roles, expiración, logout, respuestas antiguas y recuperación compartida.

Para repetir la regresión sin contención, desde `frontend`, en PowerShell:

```powershell
$authReviewConfig = Join-Path ([System.IO.Path]::GetTempPath()) ('ffdl-auth-vitest-' + [guid]::NewGuid().ToString() + '.mjs')
Set-Content -LiteralPath $authReviewConfig -Value 'export default { test: { maxWorkers: 1, fileParallelism: false } };' -Encoding utf8
pnpm test --watch=false --runner-config=$authReviewConfig
```

La configuración es temporal; no cambia los timeouts ni los archivos de configuración del repositorio. El éxito de esta ejecución y los fallos variables por tiempo de las ejecuciones paralelas apuntan a contención del entorno, sin evidencias de una regresión funcional.

Para repetir la revisión de Chrome, con frontend en 4200 y Spring Boot en 8080, desde la raíz:

```powershell
node frontend/docs/auth-recovery-review.cjs
```

## Validación pendiente con Firefox y Spring Boot

Usar cuentas existentes autorizadas, sin crear ni editar usuarios ni datos judiciales.

1. Iniciar sesión como Admin. Recargar `/dashboard` tres veces. Comprobar que permanece la URL y que cada carga realiza una sola petición `/api/auth/me` con 200.
2. Abrir `/panel-control` y recargar. Repetir con parámetros y fragmento; verificar que se conservan.
3. Abrir directamente una ficha judicial existente y autorizada. Recargar y confirmar que siguen visibles el expediente correcto y la URL completa.
4. Repetir con un usuario de sucursal y una ficha de su sucursal. Acceder a `/usuarios` y comprobar «Acceso denegado» con la sesión todavía válida.
5. Usar la limitación de red de las herramientas de Firefox para retrasar `/me`. Comprobar que no aparece una denegación temporal y que el resultado 200 permite continuar en la ruta original.
6. Conservar una URL con parámetros y fragmento, cortar conexión y recargar. Confirmar el mensaje recuperable y que no se repite automáticamente `/me`. Restablecer conexión y usar el botón de reintento; comprobar regreso al destino original.
7. Tras cerrar sesión, abrir una ruta protegida: debe conducir al login. Verificar el comportamiento de una sesión realmente expirada cuando haya una disponible, sin cambiar tiempos ni configuración del backend.

La corrección no se considera validada en Firefox ni en sesiones autenticadas reales hasta completar estas comprobaciones. No avanzar al siguiente bloque de integración.
