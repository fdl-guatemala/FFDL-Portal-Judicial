# Fase 3D — Consulta y listado real de expedientes

Implementación del 04/11/2026, limitada a la opción A aprobada: filtros, ordenamiento
y paginación locales sobre listas autorizadas completas. Se conservan los cambios
locales de 3A/3B/3C, incluidos archivos sin seguimiento. No se modifican backend,
contratos, permisos, dependencias, esquema ni datos; no hay migraciones, commits,
push ni despliegues. No se inicia 3E.

## Funcionamiento

Resumen (`/dashboard`) y Casos (`/casos`) reutilizan CaseSummary y consultan
CasosConsultaApi mediante HttpClient e infraestructura HTTP de 3A/3B. Panel de
control sigue separado en `/panel-control` y conserva su implementación.

Una fila por ID de caso, aunque haya varios demandados o correlativos repetidos
entre sucursales. Sucursal y correlativo se muestran por defecto. El enlace de
consulta identifica ID, sucursal y correlativo en su nombre accesible, y abre
exclusivamente `/casos/registrados/:id`. No ofrece edición ni eliminación.

CaseSummary y ExpedientesTable no importan MockStore ni JudicialView. Los nombres
de relaciones proceden de catálogos y grupos reales. Una relación opcional null
se muestra como «Sin dato»; un ID sin etiqueta conserva «ID N». Las fechas de
traslado/presentación se presentan dd/mm/aaaa sin convertir zona horaria.

No se conectan fichas de demandados, actuaciones ni documentos. El detalle de 3C
conserva sus consultas y presentación. Solo se corrige allí el enlace de retorno
a «Volver a expedientes». El aviso general distingue los listados reales de los
módulos que siguen siendo simulados. Los documentos históricos 3A/3B/3C no se
reescriben: sus descripciones de resúmenes simulados corresponden a aquellas fases.

## Contratos comprobados y peticiones

| GET                                                  | Contrato / uso                                                                                                   |
| ---------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------- |
| /api/casos                                           | CasoDto[] completo autorizado, orden fijo por ID ascendente. Sin filtros, búsqueda, orden dinámico ni paginación |
| /api/casos/{id}                                      | CasoDto autorizado; lo utiliza el detalle existente                                                              |
| /api/demandados                                      | DemandadoDto[] autorizado; solo admite casoId opcional. El listado hace una consulta conjunta sin casoId         |
| /api/grupos                                          | GrupoDto[] visible, sin filtros/páginas. Solo se consulta si hay casos con grupoId                               |
| /api/sucursales                                      | Catálogo completo para roles globales                                                                            |
| /api/sucursales/{id}                                 | Solo sucursal autenticada para operativos                                                                        |
| /api/estados                                         | ID, nombre y esFinal                                                                                             |
| /api/tiposGarantia, /api/tiposJuicio, /api/oficiales | ID y nombre                                                                                                      |

Se reutilizan RegistroCatalogos y SucursalApi sin modificar su comportamiento de
3C. El parámetro que el servicio existente denomina admin recibe aquí el alcance
de lectura global, también para Gerencia general y Auditoria; no es permiso de
escritura.

Primero se obtienen casos. Luego se cargan catálogos y, si corresponden, demandados
y grupos. Cada conjunto se consulta una vez por carga de la vista. Si no hay
casos, no se descargan demandados ni grupos. Los nombres se indexan por casoId y
las etiquetas por ID. Cambiar filtros, orden, página o columnas reutiliza el
resultado; no vuelve a consultar HTTP.

No se llama RegistroApi.get por fila: sus lecturas por expediente quedan
reservadas a la consulta explícita del detalle. Navegar de nuevo al listado crea
una carga nueva. No existe caché persistente ni compartido entre usuarios.

La carga es conjunta: si falla cualquier relación no se presenta una tabla parcial
ni se sustituye por mocks. El reintento de lectura es explícito.

## Filtros y columnas

- Búsqueda local insensible a mayúsculas, con espacios externos eliminados, por
  correlativo, número de expediente, asistencia financiera y nombre de demandado.
- Filtros combinados por sucursal, estado y juicio.
- Rango inclusivo de traslado jurídico; un rango invertido muestra error.
- Orden local ascendente/descendente por campos disponibles, usando etiquetas de
  catálogos, comparación numérica natural y desempate por ID ascendente.
- Paginación local de 10/25/50 filas. Los filtros, orden y tamaño reinician página.
- Selector con Aplicar, Cancelar y Restablecer; las modificaciones provisionales
  no afectan a la tabla hasta aplicar. No admite aplicar cero columnas.
- Las preferencias solo viven en la instancia de la vista.

Se mantienen los 25 campos del selector anterior y se agrega ID (26 opciones).
Última gestión y total agregado son columnas informativas y no opciones de orden.

## Finanzas y última gestión

CasoDto expone el total financiero por caso y la fecha de la última actuación.

- Total a cobrar: suma backend de capital, gastos administrativos, mora,
  gastos de cobranza, edictos y costas procesales, redondeada a dos decimales.
- Última gestión: fecha de la actuación más reciente por caso, con desempate
  determinista por ID descendente; sin actuaciones se muestra «Sin dato».
- actualizadoEn conserva su columna propia y nunca representa una actuación.

No se suman demandados, no se recalculan saldos/costas/totales, no se reparte deuda
ni se transforma null en cero. Los importes individuales recibidos siguen en el
detalle de 3C con su formato de Guatemala y tratamiento de desconocidos.

El endpoint existente /api/actuaciones admite casoId/demandadoId y ordena por fecha
e ID descendentes, pero no ofrece un resumen de última actuación por caso.
No se consulta en esta fase ni se descarga todo el historial para derivarlo.

## Permisos, sesión y errores

La autorización definitiva permanece en SecurityConfig, AccesoExpedientes,
servicios y consultas del backend.

| Roles                                                             | Alcance                  |
| ----------------------------------------------------------------- | ------------------------ |
| Admin, Gerencia general, Auditoria                                | Lectura global           |
| Asistente, Asesor legal, Gerente de sucursal, Jefe de operaciones | Su sucursal              |
| Operativo sin sucursal o rol no reconocido                        | Sin acceso a expedientes |

El selector de sucursal operativo queda bloqueado y utiliza únicamente su
catálogo autorizado. La presentación también excluye casos de otra sucursal,
como defensa adicional, sin sustituir Spring Boot ni confiar en filtros cliente.

Las solicitudes se cancelan al destruir la vista o cambiar la identidad/alcance.
Los datos de la identidad anterior se ocultan de forma inmediata, antes de que
se procese la cancelación observable. Al recargar se descarta el resultado anterior.

Se conservan ApiError e interceptores de 3B: 401 del token vigente invalida la
sesión y redirige al login; 403 muestra el error sin cerrar sesión. No se agregan
reintentos automáticos. Los estados de carga, lista vacía, filtros sin resultados
y error se representan por separado, con status/alert apropiados.

## Figma y revisión visual

Referencia: [Resumen avanzado, nodo 97:2](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL?node-id=97-2).
Se revisaron su contexto y captura; se adapta a Angular/SCSS, sin React/Tailwind.

Se mantienen navegación, Inter local, logo y colores #00234B/#FFDE6A/#FFFFFF.
Tarjeta de filtros, selector desplegable amarillo, columnas configurables y tabla
con filas alternadas siguen la referencia. Se agregan estados reales, avisos de
limitaciones y limpieza de filtros. El selector incluye ID y no replica las
cantidades ni registros ilustrativos del diseño. No se rediseñan login, panel ni
registro.

En móvil se apilan filtros y opciones de columnas; en tableta se distribuyen en
dos columnas. La tabla conserva desplazamiento horizontal dentro de su contenedor,
con foco por teclado, sin desbordamiento de la página.

Evidencia local ignorada por Git: `.angular/review-3d/`, con script CDP,
`review.json` y capturas de resumen de escritorio/tableta/móvil, selector de
escritorio/móvil, ausencia de coincidencias, detalle real y error de API.

Chrome usó respuestas interceptadas, no credenciales reales. Verificó búsqueda
por demandado sin peticiones adicionales, aplicación/cancelación de columnas,
navegación al detalle real y error posterior sin tabla. Se comprobaron Inter,
carga y caja del logo (182×58 escritorio/tableta, 145×47 móvil), IDs únicos y
ausencia de desbordamiento en 1440×1100, 820×1180 y 390×844.

Axe 4.10.3 (WCAG 2 A/AA, 2.1 AA y best-practice) finalizó las ocho capturas sin
infracciones ni comprobaciones incompletas (40–49 reglas aprobadas según estado).
La primera revisión detectó una comprobación incompleta en la etiqueta del
paginador existente; se corrigió añadiendo role=navigation y se volvió a verificar.
Esta evidencia se limita a los estados revisados, no certifica todo el producto.

## Pruebas y comprobación real

Referencia previa ejecutada: 140 pruebas aprobadas en 9 archivos.
La suite 3D agrega 37 pruebas: listado/relaciones, búsquedas, filtros/rango, orden,
páginas, columnas, enlaces reales, null, ausencia de totales calculados, errores,
reintento, cancelación/cambio de identidad y roles/sucursal ausente.
Las pruebas específicas de 401/403 utilizan Session e interceptores reales con
transporte simulado. Se adaptaron fixtures de navegación de app y login porque
ahora Resumen dispara lecturas HTTP; se conserva su cobertura anterior.

Resultados finales: ver tabla de validación al final.

Spring Boot respondió **401** al GET real sin credenciales a
http://localhost:8080/api/casos durante esta fase. Demuestra disponibilidad y
protección HTTP; no demuestra una consulta autenticada ni lectura de PostgreSQL.
No se introdujeron cuentas, se leyeron secretos ni se probaron contraseñas.
La consulta autenticada real queda pendiente de una sesión autorizada/comprobación
manual del usuario; las pruebas con HttpTestingController y CDP no la sustituyen.
Se conserva como antecedente la comprobación manual de escritura de 3C informada
por el usuario. No se ejecutó Maven: backend y base permanecen sin modificaciones.

## Límites de rendimiento y ampliaciones futuras

**La paginación local es provisional para desarrollo. No reduce la cantidad de
registros descargados ni procesados.** Los endpoints devuelven todos los casos y
demandados autorizados, incluso para roles globales. No existe límite contratado
ni conteo paginado. No se truncan resultados ni se presentan como una página de
servidor. No se ha medido aquí el volumen real de expedientes.

Antes del despliegue productivo se debe evaluar volumen, tamaño de respuestas,
latencia y memoria con cuentas/entorno autorizados. Si resultan excesivos, detener
la ampliación y solicitar autorización para:

1. Paginación y filtros de servidor, con orden permitido, desempate estable y
   metadatos de total/página, manteniendo autorización en servicio/repositorio.
2. Respuesta de listado con etiquetas de grupo y demandados sin descargar sus
   conjuntos completos, evitando consultas por fila.
3. Búsquedas por nombre/expediente/asistencia en servidor y evaluación de índices
   solo mediante propuesta independiente autorizada.
4. Última gestión resumida, con criterio de desempate documentado.
5. Total agregado por caso calculado en backend tras acordar su semántica y
   tratamiento de importes históricos desconocidos.

Ninguna de estas ampliaciones se implementó o autorizó en 3D. La carga de conjuntos
se hace mediante endpoints separados, por lo que no constituye una instantánea
transaccional conjunta del servidor.

## Archivos de 3D

Creados:

- src/app/core/services/casos-consulta-api.ts.
- src/app/features/casos/case-summary.scss y case-summary.spec.ts.
- src/app/features/casos/components/expedientes-table.ts.
- FASE-3D.md.

Modificados:

- src/app/features/casos/case-summary.ts y case-summary.html.
- src/app/components/column-selector/column-selector.ts: modo provisional opcional,
  conservando la selección inmediata predeterminada para consumidores anteriores.
- src/app/components/search-bar/search-bar.ts: estilo institucional opcional.
- src/app/components/pagination/pagination.ts: rol accesible de navegación.
- src/app/app.html: aviso actualizado; app.spec.ts: fixtures de consulta.
- src/app/features/auth/login.spec.ts: fixture de consulta para pruebas de navegación.
- src/app/features/casos/registro/registrado.ts: únicamente texto del enlace de retorno.

Siguiente paso: revisar 3D, verificar manualmente la lectura autenticada real y
evaluar volumen antes de producción. No iniciar automáticamente 3E.

## Validación final ejecutada

| Comprobación | Resultado |
| --- | --- |
| pnpm exec tsc --noEmit -p tsconfig.app.json | Sin errores |
| pnpm exec tsc --noEmit -p tsconfig.spec.json | Sin errores |
| pnpm test --watch=false | 177 aprobadas en 10 archivos (140 anteriores + 37 nuevas) |
| pnpm build --configuration development | Correcto |
| pnpm build | Correcto; sin errores de presupuesto |
| git diff --check | Sin errores |
| Chrome y Axe, ocho estados | Sin infracciones, incompletas, IDs duplicados ni desbordamiento de página |
| GET real sin autenticación a Spring Boot | 401 esperado |
| Consulta autenticada real | Pendiente de sesión autorizada/verificación manual |

El primer intento de la suite completa falló en las pruebas de login porque la
nueva navegación al resumen dejó GET /api/casos sin respuesta de prueba. Se agregó
un fixture de consulta específico a esas pruebas; no se debilitó http.verify ni
se cambió la autenticación. Las ejecuciones completas posteriores pasan.

## Ajuste visual y navegación por fila de 3D

Se mantiene la estructura institucional, Inter y la paleta FFDL. El botón se
identifica como «+ Nuevo expediente». Los filtros principales (búsqueda, sucursal
 y estado) permanecen en tarjeta blanca; «Más filtros» despliega juicio, fechas
 y orden sin descartar valores al plegarlo. Indica cuántos filtros adicionales
están activos y se abre ante un rango de fechas inválido.

La tabla conserva una fila por ID y columnas configurables. Se compacta el
espaciado, se eliminan separadores verticales fuertes, se usan encabezados gris
claro y filas alternadas, y se añade fondo suave al pasar el cursor o enfocar.
Los estados se presentan mediante etiquetas redondeadas: azul suave por defecto,
verde para estados cuyo catálogo devuelve esFinal=true y gris si falta el dato.
No se deduce el estado por nombre ni se modifican los valores recibidos.

La fila se puede abrir por clic/toque o Enter/Espacio. Conserva semántica de tabla,
tabindex, nombre accesible con ID/sucursal/correlativo y contorno de foco visible.
La navegación siempre usa /casos/registrados/:id con el ID del registro. El enlace
nativo de consulta se conserva para nueva pestaña y no duplica la navegación.
Seleccionar texto no dispara la apertura de la fila. Se respeta movimiento reducido.

La ficha existente ya recorre todos los demandados y los identifica por nombre e
ID; no requirió cambios. Se agrega una prueba explícita de dos demandados con
importes distintos/desconocidos. No se agregan filas por demandado, importes
calculados ni fechas de última gestión. No se cambian servicios HTTP, backend,
base de datos, contratos, permisos, registro de 3C ni límites de paginación local.

Archivos de este ajuste:
- src/app/features/casos/case-summary.ts, case-summary.html y case-summary.scss.
- src/app/features/casos/components/expedientes-table.ts.
- src/app/features/casos/case-summary.spec.ts.
- Nuevo src/app/features/casos/components/expedientes-table.spec.ts.
- FASE-3D.md.

Validación: 186 pruebas aprobadas en 11 archivos (177 anteriores más 9 nuevas).
TypeScript de aplicación y pruebas sin errores. Compilaciones de desarrollo y
producción correctas; git diff --check sin errores. El primer intento detectó
el tipado Event de Angular para keydown.enter/space: se ajustó el manejador para
estrechar Event con instanceof antes de consultar propiedades de teclado/ratón.

Chrome verificó escritorio 1440×1100, tableta 820×1180 y móvil 390×844, navegación
con Enter, foco visible y toque emulado mediante CDP, además de ambos demandados
en la ficha real. Diez estados revisados con Axe: cero infracciones e incompletas;
sin desbordamiento de página ni IDs duplicados. La evidencia de este ajuste está
en .angular/review-3d-visual/ (review.json, scripts y capturas). Son respuestas HTTP
interceptadas: no acreditan una consulta autenticada a PostgreSQL.

Limitación visual pendiente: el mensaje de solicitud no incluyó una imagen
adjunta accesible. Se implementaron los criterios escritos y se conservaron los
componentes de 3D; no se afirma coincidencia con una captura que no pudo verse.
El siguiente paso es recibir esa captura para contrastar distribución y detalles.
No se inicia 3E.

## Corrección de distribución basada en la referencia adjunta

La referencia se recibió y se inspeccionó en esta revisión. Este apartado resuelve
el pendiente de comparación con imagen de la revisión anterior; no inicia otra fase.

### Cambios finales de presentación

- Breadcrumb «Portal judicial / Resumen», título «Resumen de expedientes»,
  subtítulo y botón «+ Nuevo expediente» alineado con el título.
- Tarjeta blanca compacta con búsqueda, sucursal, estado y «Más filtros +» en
  una línea en escritorio. El panel adicional conserva juicio, fechas, orden,
  dirección y limpieza; plegarlo no elimina valores ni repite solicitudes HTTP.
- Barra «Expedientes registrados», contador y selector «Columnas». En este modo
  el selector es un control discreto con panel desplegable, sin tarjeta separada.
  Los demás consumidores del componente conservan su modo anterior.
- Exactamente siete columnas iniciales, en este orden: Caso, Asistencia
  financiera, Demandados, Sucursal, Expediente, Estado, Última gestión.
  Caso representa correlativo; ID sigue determinando la navegación.
- Datos a 14 px, encabezados a 12 px, Inter, encabezado gris azulado, separadores
  horizontales suaves y cinco filas por página inicialmente. Se conservan
  opciones de 10/25/50 registros. Las siete columnas caben a 1440 y 1920 px.
- El pie blanco se integra en el contenedor de tabla, con rango real «Mostrando
  1–5 de X expedientes», tamaño de página y botones consistentes. Pagination
  incorpora este modo opcional sin alterar el modo anterior de otros módulos.
- Etiquetas para los nombres reales: En proceso amarillo claro, Presentada
  verde claro, Cancelado gris claro; otros nombres usan azul suave. La
  comparación del nombre para elegir color no altera el texto recibido ni
  deduce un estado financiero/judicial. Un null conserva «Sin dato».
- Se elimina la columna Consultar. El enlace nativo queda dentro de la primera
  celda visible, incluso si se cambian columnas. La fila sigue abriendo el ID
  real por clic/toque, Enter o Espacio, con foco visible y sin doble navegación.
- Cuando hay varias personas, se presenta el primer nombre y «N más», como
  en la referencia. Se conservan todos los nombres para buscar, como título
  de celda y en las secciones identificadas del detalle real. No se separan
  nombres por comas: el resumen procede de la colección recibida por casoId.
- Última gestión muestra la fecha real recibida del backend; no se copian las
  fechas ilustrativas de la referencia ni se usa actualizadoEn para sustituirlas.
- El aviso general de módulos simulados no se muestra en /dashboard y /casos;
  se conserva en las otras rutas. La autenticación, permisos y guards no cambian.
  El límite de paginación local se conserva en esta documentación y deja de
  dominar visualmente el listado.

Se conservan servicio HTTP, endpoints, permisos y fórmulas. El listado de casos
incorpora una proyección agregada única para evitar N+1; no se modifica el
esquema ni los datos. No hay commits, push ni despliegues.

### Comparación visual y evidencia

Se ejecutaron dos pasadas en Chrome y se inspeccionaron sus capturas frente a la
referencia. La primera ya tenía siete columnas y filtro en línea, pero reveló
bordes/relleno de navegación globales en breadcrumb/pie, botón desalineado y
selector con flecha antes del texto. Se corrigieron con estilos locales y se
repitió la comparación. La segunda muestra la misma jerarquía y distribución
del área de contenido que la referencia; conserva la navegación institucional
existente fuera de esa área.

Diferencias intencionales: datos autorizados en ejecución, «No disponible» en vez
de fechas ficticias de gestión, estado de errores real, enlace accesible, botón
Anterior/tamaño de página para conservar funcionalidad. No se reproducen los
números, nombres ni fechas de la imagen como datos de la aplicación.

Las capturas finales se entregan en [docs/3d-visual/](docs/3d-visual/):
[1440 px](docs/3d-visual/resumen-1440.png),
[1920 px](docs/3d-visual/resumen-1920.png),
[768 px](docs/3d-visual/resumen-768.png),
[390 px](docs/3d-visual/resumen-390.png) y
[referencia](docs/3d-visual/referencia.png).

Las imágenes del navegador usan respuestas HTTP interceptadas de prueba. No
demuestran una lectura autenticada de PostgreSQL ni introducen mocks en el
código de aplicación. Los artefactos técnicos están en
`.angular/review-3d-reference/review.json` y su script CDP, ignorados por Git.

Medidas comprobadas:
- Cero desplazamiento horizontal de tabla con las siete columnas a 1440/1920.
- Los cuatro controles principales comparten exactamente la misma coordenada
  vertical en escritorio.
- A 768/390 los filtros se redistribuyen y el desplazamiento queda dentro de la
  tabla. Ninguna de las cuatro resoluciones desborda horizontalmente la página.
- Al habilitar trece columnas a 1440, solo el contenedor de tabla desplaza.
- Datos a 14 px y encabezados a 12 px; fuente y logotipo cargados.
- Paginación 1–5 → 6–10 y vuelta; búsqueda sin nuevas solicitudes HTTP.
- Apertura por Enter y toque emulado en la celda de asistencia, con ID real de
  respuesta. Ambos demandados aparecen en el detalle. Foco visible comprobado.

Axe 4.10.3: sin infracciones ni comprobaciones incompletas en la pasada final
(once estados). Con Columnas desplegado se revisa el panel visible de forma
aislada, ya que se superpone a la tabla; el documento completo se audita con
el panel cerrado. La primera pasada detectó esa limitación de contraste por
superposición y un carácter decorativo del botón; este último pasa a CSS.
No se atribuye una auditoría completa de la página al análisis aislado del panel.

### Validación final de esta corrección

| Comprobación | Resultado |
| --- | --- |
| TypeScript aplicación | Sin errores |
| TypeScript pruebas | Sin errores |
| pnpm test --watch=false | 194 aprobadas en 12 archivos: 186 previas y 8 nuevas |
| pnpm build | Producción correcta, sin errores de presupuesto |
| git diff --check | Sin errores |
| Chrome 1440/1920/768/390, clic/Enter/toque | Correcto |
| Axe, estados revisados | Sin infracciones ni incompletas en el alcance descrito |

Las pruebas nuevas cubren columnas exactas, posición de controles de listado,
estados por nombre real, enlace con selección alternativa de columnas y rangos,
cambio de tamaño, conjunto vacío y compatibilidad del paginador. Se adaptan las
expectativas de presentación anteriores sin eliminar cobertura de seguridad,
errores, integridad del listado ni navegación.

Archivos de esta corrección:
- src/app/features/casos/case-summary.ts, case-summary.html, case-summary.scss,
  case-summary.spec.ts.
- src/app/features/casos/components/expedientes-table.ts y expedientes-table.spec.ts.
- src/app/components/column-selector/column-selector.ts.
- src/app/components/pagination/pagination.ts y nuevo pagination.spec.ts.
- src/app/app.ts, app.html y app.spec.ts (solo aviso y expectativas de presentación).
- FASE-3D.md y las cinco imágenes bajo docs/3d-visual/.

Pendientes: revisión del usuario de las capturas y límites ya documentados de
volumen/paginación local antes de producción. La comprobación autenticada real
pendiente de la fase anterior no se sustituye por esta revisión visual. No se inicia 3E.
