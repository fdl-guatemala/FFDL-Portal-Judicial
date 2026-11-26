# H2A.3 — actuaciones por expediente y fuentes individuales

18 de noviembre de 2026. Implementación exclusivamente DRY-RUN, desactivada por
defecto. No se importaron registros, se aplicaron migraciones o se modificaron
Excel, MySQL, saldos existentes, frontend o cálculos habituales. No se inició H2B.
Se leyeron AGENTS.md y estado Git y se conservaron los cambios locales anteriores.

## Relación actual: no necesita migración para el alcance caso

La entidad Actuacion ya tiene casoId obligatorio y demandadoId opcional. Su DTO
exige casoId y permite demandadoId=null; el servicio existente valida el caso
y permite el alcance general. El historial de demandado puede consultar actos
generales del caso sin duplicar filas físicas. No se cambió este comportamiento
para actuaciones ordinarias: la decisión nueva se aplica al planificador histórico.

La comprobación `BEGIN READ ONLY` en webjudicial local confirmó:

| Columna actuaciones | NULL | FK |
|---|---|---|
| caso_id | No | casos(id) |
| demandado_id | Sí | demandados(id) |
| usuario_id | No | usuarios(id) |

No se requiere adaptación del esquema para asociar directamente una actuación
histórica al caso. La autoría necesita una distinción de procedencia, no un
demandado ficticio ni un usuario inventado.

## Plan de actuaciones

`HistoricalActionPlanner` reutiliza el libro, las validaciones/evidencia y los
vínculos verificados H1.2. Emite una sola decisión por sourceId de hoja/fila,
siempre scope=CASE y demandadoId=null. No itera por nombres ni crea una copia de
la actuación por cada demandado. Los identificadores de origen permanecen estables
entre ejecuciones; el contenido y versión del plan permiten detectar cambios.

La vista H2A.3 admite varias fichas del mismo caso cuando sucursal e identificadores
originales del mismo tipo (expediente o proceso) permiten un único propietario,
sin contradicciones. Reutiliza HistoricalEvidence; no usa nombres, correlativos
propuestos, coincidencias entre proceso/expediente o campos copiados de una ficha
como prueba circular. Un caso duplicado o conflicto mantiene la ficha pendiente.
H1/H1.1/H1.2 conservan su comportamiento y evidencia; la cardinalidad nueva se
aplica solo en la vista H2A.3 y fue probada con datos sintéticos.

`HistoricalActionReport.histories()` reúne las actuaciones válidas en un historial
por caso, ordenado por fecha/origen. Orígenes distintos con igual fecha/descripción
se conservan y se señalan para revisión, sin fusionar silenciosamente eventos.
En el original no se detectaron esas coincidencias de contenido dentro de un caso.

Se conservan la fecha interpretada, el literal de fecha y la descripción original
sin recortar espacios o saltos de línea en la vista de memoria. Los reportes
compartibles solo contienen coordenadas, referencias, hashes y causas. No incluyen
fechas, descripciones, nombres de fichas o números judiciales reales.

La revisión de autores queda separada del alcance:

- historicalAuthorRef=null / UNKNOWN: no se identificó un autor verificable.
- importResponsibleRef: referencia del responsable de ejecución; el CLI offline
  declara expresamente que no es un usuario autenticado de importación.
- origin=HISTORICAL_WORKBOOK_ROW, snapshot y sourceId: procedencia del registro.

No se utiliza creator de Office, nombre de ficha/archivo, operador de un cliente
MySQL o importador como autor histórico. Las 250 actuaciones asociadas conservan
autor histórico desconocido: asociadas no significa autorizadas para persistir.
El modelo actual usuario_id guarda al usuario de creación autenticado mediante el
servicio; no hay un campo separado de autor histórico. Una futura escritura deberá
preservar esa semántica y almacenar autoría histórica desconocida/conocida y fuente
en la procedencia/ledger revisado, sin presentar al importador como autor original.
Esta adaptación de procedencia sigue pendiente para persistencia; no se cambió el
esquema ni se escogió un usuario ficticio para satisfacer la FK.

## Siete importes pendientes

`HistoricalComponentNormalizer` examina solo capital y gastos administrativos
numéricos nativos. Acepta residuos compatibles con representación binaria según
el diagnóstico anterior: diferencia menor a medio centavo y dentro de 2 ULP, con
signo/rango válidos. BigDecimal conserva el literal original, normalizado y delta;
el uso de double se limita al umbral ULP de clasificación, nunca a reconstruir el
importe o calcular su valor normalizado. No es aprobación para redondear cualquier
fracción financiera significativa.

En la muestra se aceptaron 3 capitales y 4 administrativos. Se conserva su
procedencia en HistoricalFinancialReport.components y en el CSV privado externo.
Las diferencias reales significativas, negativos y otros componentes conservan
sus validaciones y bloqueos. No se distribuye el saldo entre personas.

Se volvió a calcular el diagnóstico de totales considerando los componentes
aceptados y la mora normalizada de H2A.2. Una revisión previa de total no desaparece
por una normalización adicional: se retiene con causa específica si fuese necesario.
En el original se mantienen exactamente los cuatro casos de hoja 1, filas
6, 23, 24 y 30. No aparecieron casos adicionales ni se compensó el total reclamado.
No se sobrescribieron costas, montos de demanda o totales del origen.

## Identidad y saldos de demandados

Se revisó la estructura de un volcado local candidato MySQL/InnoDB de `cli_tbl_clientes`,
sin ejecutarlo ni extraer/exportar valores personales. Puede ofrecer candidatos de identidad
(codigo_cliente PK, campos de migración/alternativos), pero la copia no contiene
tablas de créditos, participantes o saldos individuales ni una FK crédito-cliente.
No se detectó una conexión MySQL local disponible. Su pertenencia, vigencia y el
esquema completo de la base intermedia deben verificarse antes de usar sus datos.

El Excel proporciona 41 identificadores candidatos No. Asistencia Financiera,
distintos y sintácticamente interpretables, pero eso no prueba su equivalencia
con ultima_operacion, ultimo_credito_migrado o cod_opera. Campos de último crédito
no reconstruyen todo el historial. No se enlazan personas solo por nombres ni se
divide el saldo grupal en partes iguales.

[Matriz detallada de fuentes y procedimiento de contraste](docs/historico-h2a.3/MATRIZ-FUENTES.md).
Faltan, para los 41 expedientes, correspondencias individuales verificadas y saldos
por crédito/cliente al corte correcto. DemandadoService sigue recalculando al crear;
su compatibilidad con importes históricos continúa pendiente y no se modificó aquí.

## Resultado del original

| Indicador | Cantidad |
|---|---:|
| Expedientes detectados | 41 |
| Expedientes READY | 0 |
| Expedientes REVIEW | 41 |
| Expedientes con estado BLOCKED | 0 |
| Fichas vinculadas / sin asociación | 36 / 13 |
| Historiales de caso con actuaciones válidas | 36 |
| Actuaciones válidas asociadas al caso | 250 |
| Actuaciones pendientes | 125 |
| Actuaciones omitidas | 1 |
| Actuaciones asociadas con autor desconocido | 250 |
| Capitales / administrativos aceptados por representación | 3 / 4 |
| Expedientes con totales en revisión manual | 4 |

Las 125 pendientes incluyen 117 filas con fecha válida sin asociación y 8 con fecha
no válida. En las 13 fichas pendientes hay 119 actuaciones pendientes (incluye dos
con problemas de fecha); seis problemas de fecha pertenecen a fichas ya vinculadas.
Una fila sin descripción se conserva como OMITTED. No se generaron actuaciones
desde última gestión del resumen.

La ausencia de casos en estado BLOCKED significa que se resolvió la precisión
financiera antes inválida, **no que se habilitó la importación**: los 41 siguen
REVIEW por identidad/saldos y otros pendientes. Persisten incidencias de fechas,
una identidad de expediente almacenada como fórmula, catálogos, condiciones y autoría.
El alcance de actos se resolvió en H2A.3; el aviso antiguo de H1 autor/alcance se
conserva solo como evidencia y se distingue en el resumen de la decisión actual.

Informes:

- [Resumen](docs/historico-h2a.3/resultado-original/resumen.txt).
- [Actuaciones por caso y fichas pendientes](docs/historico-h2a.3/resultado-original/actuaciones-por-caso.csv).
- [Estado e identidad/saldos pendientes por expediente](docs/historico-h2a.3/resultado-original/estado-por-expediente.csv).
- [Procedencia financiera compartible](docs/historico-h2a.3/resultado-original/normalizacion-financiera.csv).
- [Previsualización y causas](docs/historico-h2a.3/resultado-original/previsualizacion.csv).

La procedencia con valores financieros completos está solo en
`C:\Users\Practicante2026\Documents\FFDL-backups\historico-h2a3-20261118\h2a3-procedencia-financiera.csv`.
La columna común normalizada se llama normalized_amount para mora y componentes.
No copiar ese archivo a logs o repositorio. Los hashes compartidos son seudónimos,
no anonimización irreversible. Fechas y descripciones originales solo permanecen
en memoria y en el libro original; no se exportaron a un reporte compartible.

## Pruebas y comprobaciones ejecutadas

```text
mvn -o -Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests verify
```

Maven 3.10.0 instalado y Java 25: **138 pruebas, 0 fallos, 0 errores, 0 omitidas;
BUILD SUCCESS**. Nueve pruebas nuevas: seis de alcance/historial de actuaciones
y tres de normalización restringida. Cubren varias fichas de un caso, conservación
de fechas/texto, ausencia de vínculos por nombre o identificador de otro tipo,
sucursal contradictoria, expediente duplicado, origen repetible, contenido repetido,
autor desconocido independiente del ejecutor, privacidad, aceptación de residuos,
rechazo de diferencias significativas/negativos y retención de revisión de totales.

La prueba XLSM previa se adapta al alcance aprobado: exige CASE y demandadoId=null,
conservando su comprobación de macros inertes, autor desconocido y bytes intactos.
El primer intento falló en esa expectativa antigua; tras ajustarla a la nueva
regla pasó la suite indicada. No se alteraron permisos o pruebas globales ajenas.

También se ejecutó dos veces el original: informes de actuaciones, financieros y
previsualización con hashes idénticos, sin duplicar decisiones. Se comprobaron los
mismos 13 sourceId pendientes, los mismos cuatro totales y 41 estados REVIEW.
El libro conserva SHA-256
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.

Log: backend/target/h2a3-verify.log. Las pruebas seleccionadas no se conectaron a
PostgreSQL; la inspección del modelo real usó solo metadatos READ ONLY. No se
ejecutaron suite global, frontend, persistencia o conexión MySQL. No se afirma
que se hayan resuelto los fallos globales previos o verificado saldos individuales.

## Archivos y reversión exclusiva

Nuevos: dto/HistoricalActionReport.java; service/HistoricalActionPlanner.java;
service/HistoricalComponentNormalizer.java; HistoricalCaseActionTests.java;
HistoricalComponentNormalizationTests.java; este informe y docs/historico-h2a.3/.

Modificados: HistoricalBatchPlanner.java (versión H2A.3-1), HistoricalBatchReport.java,
HistoricalFinancialReport.java, HistoricalMoraTotalReview.java,
HistoricalBatchPlannerTests.java y tools/HistoricalH2aPreview.java.
Se preservan constructores de los reportes anteriores. No se modificó el lector
EnEjecucion, entidades/servicios de actuaciones o demandados, configuración o esquema.

Desactivar: mantener historical.migration.enabled=false e historical.migration.h2a.enabled=false;
dry-run=true y writes-enabled=false continúan. El guard existente impide escrituras.
El CLI offline sigue siendo explícito y no importa; produce los nuevos informes
al ejecutarse sobre una carpeta de salida nueva con catálogo/inventario y destino
privado opcional, como se documentó en H2A.2.

Para revertir solo H2A.3, retirar los archivos nuevos y deshacer puntualmente las
integraciones de alcance caso/componentes y la versión en los archivos modificados,
revisando cambios posteriores. Conservar H2A.1/H2A.2 y sus normalizaciones aprobadas,
fecha opcional y migración 007. No restaurar archivos completos con trabajo local,
no usar reset/stash ni aplicar SQL inverso: no hubo cambios en bases o Excel.
Descartar/regenerar planes según su versión; conservar evidencias según custodia.

Pendientes: fuente completa y autorizada de créditos/participantes/saldos, vínculo
individual verificable, cuatro totales, autores históricos/semántica de procedencia,
13 fichas y actuaciones inválidas. No avanzar a H2B ni persistencia por tener el
alcance de actuaciones definido.
