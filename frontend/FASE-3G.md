# Fase 3G — Gestión de actuaciones judiciales

Implementación del 04/11/2026 autorizada después de inspección. **Pendiente de
revisión del usuario y comprobaciones manuales; la fase no se declara cerrada.**

## Funcionalidad entregada

Las fichas reales de expediente y demandado incorporan Registrar actuación y
Editar en su cronología. Comparten un formulario integrado, reactivo y tipado.
Se reutilizan FormField, ConfirmDialog, Message, Loading, Session, interceptores
HTTP y pendingEditGuard. El formulario respeta Inter y colores institucionales;
no utiliza MockStore ni JudicialView.

- Desde expediente: general o individual para un único demandado de ese caso.
  Si falla el listado de demandados solo se ofrece alcance general.
- Desde ficha individual: caso y demandado fijados al contexto validado.
- Edición: GET individual previo; solo fecha y descripción editables. El payload
  conserva casoId, demandadoId y version originales. No hay reasignación.
- Editar una general desde ficha individual muestra aviso en el formulario y
  en la confirmación: afecta al historial general y a todas las fichas donde aparece.
- Fecha obligatoria y válida de calendario, sin conversión de zona horaria;
  descripción obligatoria y distinta de espacios. No se inventa fecha inicial,
  título, tipo de actuación ni asociación documental.
- Confirmación previa, bloqueo de doble envío, preservación del borrador,
  protección de abandono y beforeunload. No hay persistencia del borrador.
- Después del éxito se reconsulta exclusivamente el historial de actuaciones.
  No se concatena una entrada local. Se conserva fecha DESC, id DESC y se
  actualizan los conteos individuales. Los otros paneles no se vuelven a pedir.
- Si guardar funciona pero falla la consulta posterior, el mensaje informa
  guardado confirmado e historial pendiente de actualización.

Rutas reales existentes, sin nuevas pantallas:

- /casos/:id
- /casos/registrados/:id
- /demandados/:id?casoId=N

## Contratos y seguridad

| Operación | Contrato existente |
| --- | --- |
| GET /api/actuaciones/{id} | ActuacionDto con ID, asociaciones, fecha, descripción, autor y versión |
| POST /api/actuaciones | casoId, demandadoId opcional/null, fecha y descripcion; respuesta 201 |
| PUT /api/actuaciones/{id} | Los mismos campos, más version original; respuesta 200 |
| GET /api/actuaciones?casoId=C | Historial general e individual completo del caso |
| GET /api/actuaciones?casoId=C&demandadoId=D | Generales del caso más individuales de D |

POST omite id, usuarioId y version. PUT omite id y usuarioId. El transporte usa
listas explícitas de campos para impedir que se incorporen campos adicionales.
Spring Boot obtiene al actor autenticado y conserva auditoría transaccional.
No se modificaron estos contratos ni sus verificaciones.

Admin: escritura global. Asistente, Asesor legal, Gerente de sucursal y Jefe de
operaciones: escritura en su sucursal. Gerencia general y Auditoria: consulta.
Se comprueban contexto, IDs, sucursal, pertenencia y respuesta recibida, además
de las verificaciones definitivas del backend. La versión no se incrementa
localmente; se exige entero seguro de JavaScript para evitar pérdida de precisión.

Las solicitudes y confirmaciones quedan vinculadas al contexto y la identidad.
Cambiar ruta, contexto o sesión invalida las respuestas anteriores. Se cancelan
suscripciones y se limpian formularios/instantáneas al destruir el editor.
Una cancelación HTTP no garantiza deshacer una transacción recibida por el servidor.

## Errores y recuperación

| Situación | Comportamiento |
| --- | --- |
| 400 | Mensaje seguro y borrador/versión conservados |
| 401 | Interceptores reales invalidan sesión y descartan borrador conforme a 3B |
| 403 / 404 | Mensaje seguro; no se reintenta automáticamente |
| 409 | Conflicto de versión, bloqueo o integridad; borrador conservado y envío bloqueado |
| Desconexión, 5xx o respuesta no verificable | Resultado incierto; borrador conservado, envío bloqueado y revisión del historial disponible |

No se clasifica todo 409 como versión obsoleta. En edición, Consultar datos actuales
realiza GET y muestra una instantánea separada. No reemplaza borrador ni versión.
Descartar y cargar exige confirmación y no fusiona cambios. Si la asociación cambió,
no se carga esa instantánea en el editor. Un fallo de consulta conserva el borrador.

En creación incierta no hay reenvío disponible dentro del mismo intento. Revisar
historial ejecuta GET manteniendo el borrador. Coincidir fecha y descripción no
demuestra identidad de operación. El backend no ofrece idempotencia: abandonar
el intento y realizar otro registro deliberado tampoco garantiza evitar duplicados.
Cancelar un intento incierto advierte que salir no revierte una operación recibida.

## Rutas simuladas expuestas

Se confirmó que el menú lateral enlaza a /actuaciones y que Panel de control
enlaza a /actuaciones/nuevo. Las rutas generales siguen usando EntityList,
EntityForm y EntityDetail con MockStore y su identificación de simulación actual.
Se informó durante la implementación. **No se cambió su comportamiento** y no
se usan en los nuevos flujos. Su adaptación requiere una decisión independiente.

## Archivos incorporados o ampliados

Rutas relativas a frontend/:

Nuevos:

- src/app/core/models/actuaciones-api.ts
- src/app/core/services/actuaciones-api.ts
- src/app/features/actuaciones/actuacion-form.ts
- src/app/features/actuaciones/actuacion-editor.ts, .html y .scss
- src/app/features/actuaciones/actuacion-editor.spec.ts
- src/app/features/actuaciones/actuacion-routes.spec.ts
- FASE-3G.md
- docs/3g-visual/: scripts de revisión, capturas y review.json

Ampliados:

- src/app/core/services/ficha-api.ts: tipo de lectura compartido; conserva transporte previo.
- src/app/features/casos/case-detail.ts y .html: editor integrado, acciones,
  mensaje de éxito, reconsulta, limpieza por contexto y delegación del abandono.
  Se retira el texto Solo lectura del encabezado porque la ficha ahora permite actuar.
- src/app/features/casos/case-detail.spec.ts: integración y refresco de cronologías.
- src/app/features/casos/casos.routes.ts: protección de ambas rutas de ficha.
- src/app/features/demandados/demandados.routes.ts: protección de ficha individual.

Los botones reutilizan edit-link. No se modifica la matriz de permisos, los
formularios financieros ni el editor 3F. Se conservan cambios locales anteriores.

## Verificación automatizada

| Verificación | Resultado |
| --- | --- |
| pnpm test --watch=false | 364 pruebas en 17 archivos; 64 adicionales a las 300 previas |
| TypeScript app y spec, --noEmit | Sin errores |
| pnpm build | Producción correcta, sin advertencias de presupuesto |
| pnpm build --configuration development | Desarrollo correcto |
| backend/mvnw.cmd verify | BUILD SUCCESS; 339 pruebas; 0 fallos, errores u omitidas |
| git diff --check | Sin errores de espacios |

Las pruebas de backend usan PostgreSQL aislado de Testcontainers. No se probaron
escrituras sobre registros reales. Registro de ejecución: backend/target/fase3g-verify.log.
Maven/JVM emitió avisos de instrumentación dinámica y CDS; la verificación terminó bien.

Cobertura nueva: creación general, individual seleccionada y fija; edición y versión
original; asociaciones conservadas; alcance general; matriz de roles y sucursal;
contextos incompatibles; fechas y descripción; confirmaciones obsoletas; duplicados;
400/403/404/409/5xx y conexión incierta; 401 con interceptores y Session reales;
instantáneas separadas; abandono rechazado/aceptado; POST pendiente y logout;
contexto/identidad y respuestas tardías; limpieza; refresco exclusivo del historial,
orden, borrador durante revisión y guardado confirmado con fallo del refresco.

## Diseño y revisión visual

Se siguió figma-design-to-code y las referencias 1:107 y 1:195 inspeccionadas
durante la planificación. No se modificó Figma. Se conserva estructura de 3E y
estética institucional; los marcos no especificaban un editor de actuaciones.

Chrome con transporte interceptado: 14 estados a 1440, 768 y 390 px, creación,
confirmación, general desde ficha individual, conflicto, consulta separada, guardado,
individual y POST incierto con revisión. Se inspeccionan capturas en docs/3g-visual/.
review.cjs reproduce el recorrido con Chrome en 9230 y server.cjs en 4302.
Requiere Axe local de la revisión 3B; no instala paquetes.

Axe 4.10.3: 0 infracciones en los 14 estados; sin desbordamiento horizontal ni
IDs duplicados. Inter local y logotipo se conservan. El foco entra en el título
del formulario y vuelve a una acción de la cronología al cerrar.

Limitación: Axe deja comprobaciones de contraste incompletas en campos de
descripción y párrafos de diálogos, en 7 de los 14 estados. review.json conserva
esos resultados y los colores efectivos como comprobación adicional: descripción
#00234B sobre blanco, 15,65:1; párrafo de diálogo #172B47 sobre blanco, 14,26:1,
ambos superiores a 4,5:1. No se afirma una certificación completa
de accesibilidad ni se ocultan reglas incompletas. No se hizo revisión completa
con lector de pantalla.

## Pendientes para revisión manual

1. Validar con cuentas autorizadas de cada rol y registros de prueba aprobados.
2. Revisar alcance individual/general y advertencia al editar generales.
3. Comprobar error, conflicto y resultado incierto sin repetir la escritura.
4. Revisar navegación, móvil y retorno del foco en el entorno habitual.
5. Decidir por separado el futuro de los accesos simulados de actuaciones.
6. Aprobar o solicitar ajustes antes de cerrar 3G. No se inicia 3H.

No hubo cambios de código backend, esquema, migraciones, infraestructura,
dependencias, secretos ni reglas financieras. No hubo eliminación, commits,
push ni despliegue. No se comprobó ni modificó el esquema de una base activa.
