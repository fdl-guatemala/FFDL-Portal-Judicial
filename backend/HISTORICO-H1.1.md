# Migración histórica H1.1 — conciliación DRY-RUN

Validación del 17 de noviembre de 2026 contra el mismo archivo de H1. Se conserva
su resultado original y se añade una conciliación independiente, sin modificar
EnEjecucion, PostgreSQL, frontend, Excel original ni las opciones de DRY-RUN.

## Resultados reproducidos y explicación de la diferencia

| Concepto | Conteo |
|---|---:|
| Expedientes reconocidos en resumen | 41 |
| Fichas contrastadas | 49 |
| Fichas correctamente asociadas dentro del libro | 37 |
| Fichas pendientes | 12 |
| Filas de actuación no vacías en tablas | 376 |
| Filas con fecha interpretable (todas nativas Excel en esta muestra) | 368 |
| Actuaciones válidas vinculadas | 255 |
| Pendientes con fecha válida por falta de asociación | 112 |
| Descartada de la evaluación por descripción ausente, con fecha válida | 1 |
| Pendientes por fecha inválida/incompleta | 8 |

**368 = 255 + 112 + 1.** La cifra inicial contaba celdas con fecha, incluso sin
descripción o vínculo. No eran 368 actuaciones listas para migrar.
**376 = 255 válidas + 120 pendientes + 1 descartada** es la partición completa.
No se perdió ninguna fila de actuación en esta conciliación. Las ocho fechas
inválidas/incompletas están fuera del grupo de 368: seis pertenecen a fichas
vinculadas y dos a fichas pendientes de asociación.

"Descartada" significa excluida del conjunto válido en este DRY-RUN por falta de
descripción; no se eliminó ningún dato y puede subsanarse en una revisión futura.
Las 255 válidas tienen asociación interna y datos de actuación suficientes; no
son autorización de importación: identidad judicial, autor y alcance siguen pendientes.
No se duplicó la última gestión del resumen ni de la cabecera de ficha.

## Contraste de todas las fichas

H1.1 conserva las 37 asociaciones por referencia de H1 y contrasta los identificadores
de todas las fichas con los 41 registros reconocidos del resumen. Para una nueva
asociación verificable exige sucursal explícita coincidente y un identificador
del mismo tipo (correlativo, expediente o proceso); los otros identificadores no
deben contradecirse. Debe existir unicidad en ambos sentidos, sin destino ya
asignado ni errores H1 que bloqueen la propuesta. No compara proceso con expediente.
No usa nombres de persona, nombres de hoja ni números extraídos de esos nombres.
Solo se leen identificadores de las filas de metadatos, no del texto libre de gestiones.

En esta copia, ninguna de las 12 fichas restantes tiene sucursal verificable en
su cabecera. No se completó por el nombre ni por cercanía de filas. Tampoco se
dedujo la sucursal a partir de un proceso sin correspondencia confirmada.
Resultado: **cero asociaciones adicionales automáticas**, 12 pendientes por
`FICHA_SCOPE_MISSING`. Esto no demuestra que no tengan correspondencia en el
archivo real; la anonimización y los campos disponibles impiden verificarla aquí.

| Hoja ordinal | Fila de encabezado de gestiones |
|---|---:|
| 2 | 5 |
| 3 | 5 |
| 4 | 5 |
| 5 | 5 |
| 6 | 5 |
| 7 | 5 |
| 9 | 11 |
| 11 | 5 |
| 14 | 5 |
| 26 | 5 |
| 49 | 5 |
| 50 | 6 |

Los cuatro registros de resumen sin ficha siguen en hoja 1, filas 2, 5, 8 y 42.
No se asignan arbitrariamente las 12 fichas a esos cuatro registros. Sus hashes
y coordenadas están en el CSV para revisar el original localmente sin divulgar identidades.

## Clasificación de las 223 advertencias

Se conserva la gravedad técnica WARNING de H1 y se añade un impacto operativo.
Un WARNING puede bloquear una migración futura aunque no invalide la lectura.

| Causa H1 | Cantidad | Impacto | Causa y tratamiento |
|---|---:|---|---|
| AUTHOR_AND_ACTION_SCOPE_UNRESOLVED | 49 | Bloqueante | Falta confirmar autor/alcance; no atribuir automáticamente al dueño del archivo |
| DATABASE_IDENTITY_UNRESOLVED | 41 | Bloqueante | Falta identidad sucursal/correlativo utilizable en PostgreSQL; no crear IDs |
| ACTION_ASSOCIATION_UNRESOLVED | 114 | Revisión | Filas de fichas sin vínculo; 112 con fecha válida y dos con fecha no interpretable |
| CASE_WITHOUT_VERIFIED_SHEET | 4 | Revisión | Filas de resumen sin ficha verificable |
| ORPHAN_OR_UNRESOLVED_SHEET | 12 | Revisión | Fichas sin propietario verificable en el resumen |
| SUMMARY_ROW_WITHOUT_CASE_EVIDENCE | 2 | Informativo | Filas sin evidencia de expediente; no convertirlas en casos |
| MACROS_NOT_EXECUTED | 1 | Informativo | Archivo macro leído como datos inertes, sin ejecutar VBA |
| **Total** | **223** | **90 bloqueantes, 130 de revisión, 3 informativas** | |

Los nueve ERROR de H1 también se conservan como bloqueantes: ocho `DATE_INVALID`
y uno `DESCRIPTION_MISSING_OR_INVALID`. Los 114 avisos de asociación no significan
114 actuaciones adicionales válidas: dos coinciden con errores de fecha. Los
conteos de incidencias se superponen; la partición de 376 filas no.

## Reporte detallado, privacidad y trazabilidad

[conciliacion.csv](docs/historico-h1.1/conciliacion.csv) contiene 698 registros más
encabezado: 41 expedientes, 49 fichas, 376 filas de actuación y 232 incidencias
(223 advertencias + nueve errores). Cada registro incluye tipo, hoja y fila desde
1, identificador de origen, estado, causa, referencia de caso cuando corresponde
y snapshot. Coordenadas 0/0 representan una incidencia de archivo.

El origen se calcula con el mismo namespace estable y localizador OOXML de H1;
para la incidencia de archivo se usa el hash del snapshot. El namespace utilizado
para reproducir H1 fue `abogado-ejemplo-h1`. Los IDs de origen y de caso son hashes,
no IDs de PostgreSQL ni números de expediente/proceso. `snapshot` es SHA-256:

`35c1268e7c65acad18243fe3de7d81bc8d1ce9d5ab0aa66b4522cb57f83c78e6`

El CSV y `ReconciliationReport` no contienen nombres, nombres de hojas, números
judiciales, fechas, importes ni descripciones. El servicio no emite logs. Los
metadatos originales solo se comparan temporalmente en memoria; no se exportan.
Las coordenadas y hashes permiten revisar el original bajo acceso autorizado.
No se copió el Excel al repositorio. Comparación Java de bytes antes/después:
**original idéntico**. No se inició Spring Boot para analizar la muestra.

## Correspondencias manuales preparadas, sin aplicar

[correspondencias-plantilla.csv](docs/historico-h1.1/correspondencias-plantilla.csv)
incluye los 12 hashes de ficha pendiente y su snapshot, con `case_source_id` vacío.
La plantilla es deliberadamente incompleta y **no se puede cargar hasta completarla**.
El responsable debe revisar los identificadores en el original y elegir un hash de
caso de los registros CASE del CSV; no escribir nombres o números judiciales en ella.
No se preseleccionó ni inventó ninguna correspondencia.

```text
snapshot,sheet_source_id,case_source_id
```

API interna (no hay endpoint ni carga automática):

```java
var plan = HistoricalReconciliation.parseManualCsv(csvCompletado);
var report = reconciliation.reconcile(bytesOriginales, namespaceEstable, plan);
```

El parser exige tres hashes SHA-256 por fila y limita el plan a 10.000 filas.
La conciliación comprueba snapshot vigente, existencia de ambos orígenes,
duplicados de ficha/caso, destinos ya asignados y conflictos de identificadores.
No permite sustituir una asociación H1 existente. Su resultado `structurallyValid`
solo significa que el plan es estructuralmente admisible para revisión humana,
no que sus datos hayan sido confirmados. La correspondencia es conservadoramente
uno a uno; un caso con varias fichas requiere una decisión explícita posterior.

**Incluso un plan admisible no se aplica a H1, a las asociaciones efectivas del
reporte ni a sus actuaciones válidas, y nunca a PostgreSQL.** No hay método de
confirmación/escritura. No se adjunta texto libre al plan para evitar datos personales.
Un cambio del archivo invalida el snapshot del plan; otro namespace produce
orígenes desconocidos y obliga a revisar de nuevo.

## Implementación, pruebas y reversión

Nuevos archivos:

- `src/main/java/com/ffdl/webjudicial/historico/dto/ReconciliationReport.java`.
- `src/main/java/com/ffdl/webjudicial/historico/service/HistoricalReconciliation.java`.
- `src/test/java/com/ffdl/webjudicial/historico/HistoricalReconciliationTests.java`.
- Este documento y los dos CSV anteriores.

Modificados:

- `HistoricalWorkbookReader.java`: visibilidad de helpers a nivel paquete para
  reutilizar los mismos encabezados, fechas, identificadores y orígenes; no cambia
  las reglas o resultados públicos de H1.
- `HistoricalMigrationConfig.java`: bean de conciliación bajo la misma condición
  desactivada por defecto y bloqueo de modo escritura de H1. Sin nuevas propiedades.

Se mantuvieron los cambios locales previos y no se modificaron EnEjecucion,
frontend, entidades, configuración de base de datos, secretos o migraciones.

Comando ejecutado con JDK 25 y Maven local 3.10.0:

```text
-Dtest=HistoricalMigrationTests,HistoricalReconciliationTests verify
```

Pruebas: 10 regresiones H1 y nueve nuevas de H1.1. Cubren partición exacta de
filas, ausencia de datos personales, correspondencia por identificador con ámbito,
rechazo de proceso=expediente, candidatos ambiguos, planes sin efectos sobre
acciones/original, snapshot obsoleto, duplicados, orígenes desconocidos, destinos
asignados, conflictos, fórmulas y archivos corruptos. También se ejecutó el lector
final contra la muestra para generar los CSV reales. Las pruebas automatizadas
usan solo datos sintéticos y no necesitan la muestra privada.

Resultado final ejecutado: **19 pruebas aprobadas, 0 fallos, 0 errores y 0
omitidas**; compilación y empaquetado JAR correctos, `BUILD SUCCESS`. Maven mostró
advertencias HTTP 401 en consultas de metadatos Flyway/Redgate; no impidieron
completar la verificación ni motivaron cambios de credenciales/configuración.

No se ejecutaron pruebas de EnEjecucion en esta entrega ni la suite global, que
inicializa PostgreSQL y scripts SQL aislados. No hubo conexiones a PostgreSQL,
migraciones, macros, commits, push, despliegues ni implementación H2.

La desactivación sigue siendo `historical.migration.enabled=false` y reinicio.
Para revertir solo H1.1, retirar los nuevos archivos listados, el bean de conciliación
y restaurar la visibilidad privada de los helpers expuestos en H1, revisando antes
cambios posteriores. No retirar H1, sus propiedades o sus pruebas, ni restaurar
globalmente el repositorio. No requiere recuperar datos ni ejecutar SQL.

Pendiente: responsable autorizado que revise las 12 fichas y cuatro filas de
resumen, aporte evidencia de ámbito/identificador, complete planes y subsane las
ocho fechas y la descripción ausente. Autoría, alcance y correspondencia con
entidades siguen sin resolver. No habilitar escritura basándose solo en 255
actuaciones internamente válidas ni en un plan estructuralmente admisible.
