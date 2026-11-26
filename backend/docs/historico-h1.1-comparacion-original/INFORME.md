# Validación H1.1 — original frente al anonimizado

Fecha: 17 de noviembre de 2026. Solo DRY-RUN, sin cambios del lector.

## Archivos y alcance

Se encontró una única coincidencia en Descargas del usuario actual:
`Reporte de procesos judiciales.xlsm`, extensión **.xlsm**, 392.060 bytes.
El libro contiene 50 hojas: resumen y 49 fichas reconocidas. Se abrió como datos
OOXML, sin ejecutar macros, evaluar fórmulas ni iniciar Spring Boot o PostgreSQL.

El Excel `ejemploExcelAbogado.xlsm` ya no está disponible en Descargas y tampoco
se localizó en las ubicaciones revisadas de Documentos/adjuntos. Por tanto, la
comparación se realizó contra el CSV anterior de H1.1 conservado en
`../historico-h1.1/conciliacion.csv` y su informe. **No se volvió a ejecutar el
archivo anonimizado ni se verificaron sus bytes actuales.**

Snapshot original analizado:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Snapshot anonimizado registrado en el reporte previo:
`35c1268e7c65acad18243fe3de7d81bc8d1ce9d5ab0aa66b4522cb57f83c78e6`.
Se usó el mismo namespace estable de H1 (`abogado-ejemplo-h1`) para contrastar
localizadores de origen. Las 12 fichas pendientes previas se localizaron por su
hash de origen en el nuevo resultado; no por nombres de hoja o de personas.

## Comparación de resultados

| Métrica | Anonimizado (reporte previo) | Original (ejecutado ahora) |
|---|---:|---:|
| Expedientes reconocidos | 41 | 41 |
| Fichas reconocidas | 49 | 49 |
| Fichas vinculadas | 37 | 36 |
| Fichas sin asociación | 12 | 13 |
| Filas de actuación | 376 | 376 |
| Actuaciones con fecha válida | 368 | 368 |
| Actuaciones válidas vinculadas | 255 | 250 |
| Pendientes por asociación, con fecha válida | 112 | 117 |
| Pendientes por fecha | 8 | 8 |
| Actuaciones pendientes, total | 120 | 125 |
| Excluidas de evaluación por descripción ausente | 1 | 1 |
| Errores bloqueantes | 9 | 11 |
| Advertencias de impacto bloqueante | 90 | 50 |
| Advertencias de revisión | 130 | 137 |
| Advertencias informativas | 3 | 3 |
| Advertencias totales | 223 | 190 |

El original también concilia exactamente:
**368 = 250 válidas + 117 pendientes de asociación + 1 sin descripción**.
Las ocho filas con fecha no interpretable están fuera de esas 368:
**376 = 250 válidas + 125 pendientes + 1 excluida**.
La exclusión es solo de la evaluación; no se eliminó ningún dato.

## Inconsistencias nuevas, sin corregir ni proponer cambios de código

1. **Hoja 1, fila 5, columna de correlativo físico**: celda numérica con formato
   de fecha. El lector la rechaza como identificador ambiguo. No se convirtió su
   serial de fecha en correlativo, ni se adivinó qué número pretendía representar.
2. **Hoja 1, fila 19, columna de número de expediente**: valor almacenado como
   fórmula. No se evaluó ni se tomó su caché como identificador verificable.
   H1.1 reporta `IDENTIFIER_TYPE_AMBIGUOUS` y bloquea el vínculo de esa fila.

La segunda inconsistencia deja pendiente la **hoja 25, encabezado de gestiones
en fila 5**, que antes figuraba vinculada en el anonimizado. Sus cinco actuaciones
pasan de válidas a pendientes de asociación. Esto explica completamente el cambio
de 37 a 36 fichas vinculadas y de 255 a 250 actuaciones válidas.

La primera inconsistencia afecta una fila que ya estaba sin ficha en el reporte
previo; no explica una pérdida adicional de vínculo. No se concluye que el archivo
esté corrupto: se identificaron problemas concretos de representación/validación.

## ¿Se resolvieron las 12 fichas anteriores?

**No: cero de las 12** con las reglas actuales y los identificadores verificables
presentes. Todas siguen con `FICHA_SCOPE_MISSING`, pues sus cabeceras no aportan
sucursal explícita utilizable. En once aparece un número de proceso interpretable;
en la hoja 50 no se encontró uno bajo el contrato de metadatos actual. No hubo
coincidencias de identificadores del mismo tipo con el resumen para estas 12 fichas.

| Hoja ordinal | Fila de encabezado | Estado en original | Observación anonimizada |
|---|---:|---|---|
| 2 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 3 | 5 | Pendiente | Coincidencia exacta proceso↔expediente, de tipos distintos; no utilizada |
| 4 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 5 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 6 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 7 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 9 | 11 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 11 | 5 | Pendiente | Coincidencia exacta proceso↔expediente, de tipos distintos; no utilizada |
| 14 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 26 | 5 | Pendiente | Sin ámbito ni correspondencia del mismo tipo |
| 49 | 5 | Pendiente | Coincidencia exacta proceso↔expediente, de tipos distintos; no utilizada |
| 50 | 6 | Pendiente | Sin ámbito ni proceso verificable bajo el contrato actual |

Las tres coincidencias entre campos con etiquetas distintas son pistas para
revisión humana, no evidencia suficiente de equivalencia semántica ni asociaciones
confirmadas. No se usaron nombres, prefijos de hojas o cercanía de filas. No se
crearon ni aplicaron correspondencias manuales.

## Causas de errores y advertencias

| Causa | Impacto | Anonimizado previo | Original |
|---|---|---:|---:|
| DATE_INVALID | ERROR bloqueante | 8 | 8 |
| DESCRIPTION_MISSING_OR_INVALID | ERROR bloqueante | 1 | 1 |
| IDENTIFIER_TYPE_AMBIGUOUS | ERROR bloqueante | 0 | 2 |
| AUTHOR_AND_ACTION_SCOPE_UNRESOLVED | WARNING bloqueante | 49 | 49 |
| DATABASE_IDENTITY_UNRESOLVED | WARNING bloqueante | 41 | 1 |
| ACTION_ASSOCIATION_UNRESOLVED | WARNING revisión | 114 | 119 |
| CASE_WITHOUT_VERIFIED_SHEET | WARNING revisión | 4 | 5 |
| ORPHAN_OR_UNRESOLVED_SHEET | WARNING revisión | 12 | 13 |
| SUMMARY_ROW_WITHOUT_CASE_EVIDENCE | WARNING informativo | 2 | 2 |
| MACROS_NOT_EXECUTED | WARNING informativo | 1 | 1 |

La reducción de 41 a una advertencia de identidad solo significa que el original
contiene más datos fuente de sucursal/correlativo según la comprobación actual.
**No demuestra que 40 casos coincidan con entidades de PostgreSQL**; no se consultó
la base. Tampoco convierte las actuaciones vinculadas en registros listos para
importar: autor, alcance, incidencias y correspondencia judicial siguen pendientes.
Los conteos de incidencias se superponen sobre filas y no deben sumarse como casos.

## Artefactos, integridad y límites de la validación

[original-conciliacion.csv](original-conciliacion.csv) contiene únicamente
coordenadas, hashes, estados y causas: 41 registros CASE, 49 SHEET, 376 ACTION y
201 INCIDENT (190 advertencias + 11 errores), con snapshot en cada fila. No incluye
nombres de personas/hojas, números judiciales, fechas, descripciones o importes.
Los IDs de origen permiten revisar las ubicaciones bajo acceso autorizado al
original sin divulgar identidades. No son IDs de PostgreSQL.

Se recompilaron directamente las fuentes vigentes H1/H1.1 con Java 25 y las
dependencias POI locales; se ejecutó la conciliación del original con un plan
manual vacío. El analizador temporal quedó en `target/legacy-review/`, sin datos
personales embebidos. Solo emitió estadísticas, coordenadas y tipos de celda;
no imprimió fórmulas, valores de identificadores, nombres o descripciones reales.

La comparación binaria antes/después confirmó **original intacto**. El CSV previo
también permaneció idéntico. No se copiaron libros ni datos personales al repositorio.
No se ejecutaron JUnit/Maven nuevamente: esta entrega es una validación de datos
contra el lector sin cambios, no una implementación o modificación de sus reglas.

Únicos archivos nuevos de entrega: este informe y el CSV anonimizado del original.
No se modificaron código productivo, pruebas, configuración, EnEjecucion, frontend,
PostgreSQL o archivos originales. No hubo macros, migraciones, H2, commits,
push o despliegues. Los cambios locales previos se conservaron.

El resultado requiere revisión de las dos inconsistencias y de las pistas entre
campos con etiquetas diferentes por el responsable del archivo. No se propone
todavía modificar el código ni relajar validaciones de asociación o identificadores.
