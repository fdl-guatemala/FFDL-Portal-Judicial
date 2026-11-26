# Migración histórica H1.2 — implementación DRY-RUN

Implementa [los requisitos H1.2](HISTORICO-H1.2-REQUISITOS.md), sin habilitar H2 ni
persistencia. Reutiliza H1/H1.1 y crea una vista nueva: sus resultados originales
no se modifican ni se sustituyen en los reportes anteriores.

## Funcionalidad

### Correspondencias manuales verificadas

`HistoricalMigrationPlanner.planFile(...)` lee un CSV auxiliar de hasta 1 MiB,
sin seguir enlaces simbólicos del archivo final ni escribir en él. El parser
también acepta texto mediante `plan(...)`; admite hasta 10.000 filas de datos.
La cabecera es:

```text
snapshot,catalog_snapshot,sheet_source_id,case_source_id,branch_ref,identity_type,identity_digest
```

Todos los campos salvo `identity_type` son SHA-256 de 64 caracteres hexadecimales.
El tipo es `EXPEDIENTE`, `PROCESO` o `CORRELATIVO`. No se admiten nombres o texto
libre. Filas incompletas/malformadas rechazan el archivo auxiliar sin procesamiento
parcial; referencias bien formadas pero inválidas producen decisiones de rechazo.

Se valida snapshot del libro, snapshot del catálogo, existencia de ficha/caso de
origen, sucursal, duplicados en todo el archivo, destinos ya asignados, conflictos
históricos y contradicciones en identificadores. El ID usado como evidencia debe
existir **en la fuente original del resumen y en la ficha, con el mismo tipo y
valor**; no se toma un proceso que H1 hubiera copiado de esa misma ficha al resumen
como prueba independiente. Expediente/proceso se limitan a 50 caracteres conforme
al contrato actual. Fórmulas no verificadas en expediente bloquean su corrección.

`identity_digest` se calcula con
`HistoricalPlanningInputs.identityDigest(namespace, tipo, valorOriginalNormalizado)`.
El correlativo usado como evidencia debe ser histórico, positivo y válido; nunca
una propuesta. El número de proceso no reemplaza al expediente. Los ceros iniciales
del expediente textual se conservan; el correlativo es un entero y se normaliza.

El catálogo externo verificado resuelve la sucursal del resumen. Si la ficha tiene
sucursal, debe coincidir; si falta, el auxiliar aporta la referencia explícita y
se exige todavía la evidencia compartida de identidad original. No se acepta un
nombre de persona/hoja como evidencia. La correspondencia es uno a uno; no se
permite una reasignación ni se resuelve un duplicado eligiendo arbitrariamente.

Las correcciones aceptadas se aplican **solo a la vista H1.2 en memoria**:
estado `MANUAL_VERIFIED`. Sus actuaciones con fecha/descripción válidas pasan de
pendientes por asociación a válidas internas. Fechas inválidas, fórmulas de
actuación o descripción ausente no se convierten en éxitos por aceptar un vínculo.
Se conserva el origen de cada acción. No se modifica H1.1 ni se escribe en PostgreSQL.

### Catálogo e inventario offline

`BranchCatalog` recibe aliases de sucursales revisados explícitamente por el
responsable y referencias opacas SHA-256. Rechaza aliases ambiguos al normalizar
caja/espacios. No crea sucursales ni deduce IDs de PostgreSQL de una etiqueta Excel.
Aliases solo viven en memoria y nunca se exportan; su `toString` está redactado.

`Inventory` es opcional: origen SHA-256, instante de captura y rangos ocupados por
referencia de sucursal. Las claves definen su alcance, incluso si la lista de
ocupados de una sucursal está vacía. Su fingerprint incluye origen, fecha, ámbito y
rangos ordenados. Se rechaza inventario de sucursales no presentes en el catálogo.
No existe conector ni consulta de PostgreSQL: ambos son entradas offline explícitas.
Su procedencia y vigencia deben revisarse fuera del plan; el fingerprint no es una
certificación automática de que los datos procedan realmente de PostgreSQL.

Ejemplo únicamente sintético:

```java
var branch = HistoricalPlanningInputs.hash("sucursal-sintetica");
var catalog = new BranchCatalog(Map.of("Sucursal sintética", branch));
var inventory = new Inventory(
    HistoricalPlanningInputs.hash("inventario-sintetico"), Instant.EPOCH,
    Map.of(branch, List.of(new Range(1, 1), new Range(3, 3))));
var report = planner.planFile(bytes, namespaceEstable, archivoAuxiliar, catalog, inventory);
String csvAnonimizado = report.csv();
```

No se debe incorporar un catálogo real con datos sensibles al repositorio ni copiar
aliases/números judiciales a código o logs. `correctionTemplateCsv()` genera una
plantilla sin candidatos inventados. Debe completarse bajo acceso autorizado al
original antes de cargarla. El catálogo debe suministrarse antes de elaborar las
correspondencias: cambiarlo invalida el snapshot del auxiliar.

### Propuestas de correlativos

`CorrelativoProposalPlanner` es una función pura, sin `CorrelativoService` ni
repositorios. Reserva primero todos los históricos enteros positivos válidos y los
ocupados del inventario. Ordena las filas por hash de origen y propone el menor
libre desde 1, por sucursal, reservando cada propuesta. Usa intervalos para soportar
inventarios extensos y detectar agotamiento sin reservar miles de millones de enteros.

Conserva históricos válidos; duplicados en la misma sucursal o colisiones con
inventario producen `CONFLICT` para los afectados, sin renumerarlos. El mismo número
en distintas sucursales es válido. Sin sucursal verificada: `REVIEW`, sin propuesta.
Sin inventario que cubra una sucursal: propuestas y conservación solo del lote,
marcadas `BATCH_ONLY`/`inventoryCovered=false`, sin promesa de unicidad frente a la base.
Los enteros deben estar entre 1 e Integer.MAX_VALUE. Fechas, fracciones, cero,
negativos, valores ambiguos o vacíos no se reinterpretan como correlativos históricos.

El DTO conserva separados estado histórico (`VALID`, `MISSING`, `INVALID`), hash
del valor/evidencia original, estado de decisión y propuesta. Los valores históricos
interpretados solo se usan en memoria; no se sustituyen en el Excel ni se exportan.
`VALID` histórico indica un entero interpretable; la unicidad y el ámbito se reflejan
en la decisión, que aún puede ser conflicto/revisión.

**Las propuestas nunca se incorporan al conjunto de evidencia de asociaciones.**
El algoritmo de vínculos y la validación de correcciones solo ven los valores
originales, antes de cualquier número propuesto.

No se implementa la continuidad definitiva MAX + 1: completar huecos históricos
en DRY-RUN no cambia el contador de altas actuales. La transacción, bloqueo,
coordinación con usuarios simultáneos y auditoría de la asignación definitiva
siguen reservados a H2 autorizado.

### Investigación de fórmulas

Solo se investiga una referencia directa a una celda del mismo libro. No se usan
evaluadores, funciones, operaciones aritméticas, enlaces externos, nombres definidos,
cadenas de fórmulas o macros. El destino debe ser literal no vacío, seguro y estar
etiquetado como **expediente**, no proceso/correlativo. Se exige sucursal verificada
en ambos extremos e identidad independiente compartida y única por proceso o
correlativo original; contradicciones o datos ambiguos dejan revisión.

La caché no prueba identidad. Si existe y contradice el destino, se bloquea; las
cachés compartidas se validan antes de acceder a POI para no generar logs con valores
de índices defectuosos. Los números recuperados mantienen precisión y los textos
sus ceros iniciales. El candidato recuperado queda separado, con digest y ubicación
de destino; no se cambia la celda fuente ni se fuerza un vínculo automático.

## Reporte, trazabilidad y privacidad

`HistoricalPlanReport` incluye vista conciliada, decisiones de números, fórmulas
y correcciones aceptadas/rechazadas, snapshot de libro/catálogo/inventario,
namespace protegido, versión de regla `H1.2-1` y `planId` determinista. Cambiar
snapshot, catálogo, inventario o decisiones cambia el plan. No hay operación de
confirmación de un plan obsoleto o de escritura de un plan vigente.

El CSV expone únicamente hashes, coordenadas (hoja/fila/columna desde 1), estados,
causas, gravedad y **números nuevos propuestos**; no exporta correlativos históricos,
nombres, fechas, números judiciales, fórmulas o descripciones. El DTO también
conserva los hashes de evidencia del auxiliar y ubicaciones de destino de fórmulas.
Esas evidencias se fijan en `planId` junto con las decisiones. Los incidentes de
H1 se conservan como `H1_INCIDENT`: son procedencia histórica, no errores borrados
silenciosamente al corregir la vista H1.2. Las nuevas decisiones deben leerse junto
a esa procedencia y a la clasificación de acciones/fichas.

Los nuevos tipos `NUMBER`, `FORMULA`, `CORRECTION` separan propuestas, revisiones
y rechazos. `CONFLICT`/corrección rechazada son ERROR; propuesta/revisión son WARNING.
Un registro `INFO` conservado sin inventario todavía está limitado al lote; el
código `BATCH_ONLY` y el indicador del DTO conservan explícita esa limitación.
No se escriben eventos de auditoría en la base: el reporte/auxiliar y sus snapshots
constituyen la trazabilidad local para revisión, sin duplicar auditoría judicial.

## Validación del original

Se ejecutó la versión final contra `Reporte de procesos judiciales.xlsm` en modo
solo lectura. Snapshot:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.

No se proporcionaron correspondencias confirmadas, catálogo verificado de sucursales
ni inventario. Se usó un auxiliar vacío explícito y catálogo vacío, sin inventarlos:

| Resultado | Cantidad |
|---|---:|
| Expedientes reconocidos | 41 |
| Fichas vinculadas internamente | 36 |
| Fichas pendientes | 13 |
| Actuaciones válidas vinculadas | 250 |
| Actuaciones pendientes | 125 |
| Actuación excluida por descripción ausente | 1 |
| Correlativos históricos positivos interpretables | 40 |
| Correlativo inválido | 1 |
| Propuestas en el original | 0: sucursales sin catálogo verificado |
| Correcciones manuales aplicadas a la vista real | 0: auxiliar vacío |

La fórmula de **hoja 1, fila 19, columna 6** es una referencia interna cuyo destino
está en **hoja 25, fila 3, columna 2**, literal etiquetado como **número de proceso**.
No se evaluó la fórmula ni se imprimió su expresión/valor. H1.2 deja
`FORMULA_TARGET_NOT_LITERAL_EXPEDIENTE`: no es seguro aceptar un proceso como
expediente bajo las reglas confirmadas. Requiere revisión manual y no recupera
automáticamente las cinco actuaciones afectadas.

La comparación binaria antes/después confirmó el original intacto. Se generaron:

- [Reporte anonimizado del original](docs/historico-h1.2/conciliacion-original.csv).
- [Auxiliar vacío utilizado](docs/historico-h1.2/correspondencias-vacias.csv).
- [Plantilla pendiente de completar](docs/historico-h1.2/correspondencias-plantilla.csv).

El reporte tiene 709 registros más encabezado: 41 casos, 49 fichas, 376 acciones,
201 incidencias H1.1 (190 WARNING y 11 ERROR), 41 decisiones de numeración y una
de fórmula. No representa autorización para escribir. Los 41 números quedan en
revisión por falta de catálogo verificado, incluso los 40 interpretables: no se
afirma unicidad frente al sistema existente.

## Pruebas ejecutadas

JDK 25 y distribución local Maven 3.10.0, 17 de noviembre de 2026:

```text
-Dtest=HistoricalMigrationTests,HistoricalReconciliationTests,HistoricalMigrationPlannerTests,CorrelativoProposalTests verify
```

**37 pruebas aprobadas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS y JAR correcto.**
Son 10 regresiones H1, nueve H1.1, 12 de planificación H1.2 y seis de correlativos.
Cubren el ejemplo `{2,7}`/ocupados `{1,3}`→propuestas `{4,5}`, reservas anteriores a
propuestas, dos sucursales, duplicados/ocupados, rango máximo, inventario ausente,
sucursal no resuelta, orden determinista, cambios de snapshot/inventario, archivo
auxiliar sin efectos sobre fuentes/H1.1, evidencia falsa/desconocida/duplicada,
contradicciones, origen cambiado, números generados que no vinculan fichas,
fórmulas directas verificables, caché contradictoria, proceso≠expediente,
ceros iniciales, precisión insegura, cadenas/ciclos/externos/funciones, falta de
descripción/fecha y configuración desactivada o solicitud de modo escritura.

Se reforzó el acceso a cachés tras detectar que un fixture sintético corrupto
provocaba un log de POI; la ejecución final no usa ese acceso inseguro. Las pruebas
no contienen información real. Las advertencias Maven HTTP 401 de metadatos
Flyway/Redgate no impidieron verificar; no se cambiaron credenciales.

No se ejecutaron pruebas de integración contra PostgreSQL ni la suite global
que inicializa scripts SQL aislados. Las pruebas de concurrencia/rollback y
MAX + 1 definitivo quedan expresamente para H2. No se modificó ni se ejecutó el
importador EnEjecucion. Tampoco hubo cambios al frontend, originales, esquema o
permisos, migraciones, commits, push o despliegues.

## Archivos y reversión exclusiva de H1.2

Nuevos archivos productivos dentro de `src/main/java/com/ffdl/webjudicial/historico/`:

- `dto/HistoricalPlanningInputs.java`: catálogo, inventario, evidencia y auxiliar.
- `dto/HistoricalPlanReport.java`: salida segura, trazabilidad y CSV.
- `service/HistoricalEvidence.java`: interpretación de evidencia fuente en memoria.
- `service/CorrelativoProposalPlanner.java`: propuestas deterministas sin persistencia.
- `service/HistoricalMigrationPlanner.java`: validación, fórmulas y vista conciliada.

Nuevas pruebas en `src/test/java/com/ffdl/webjudicial/historico/`:

- `CorrelativoProposalTests.java`.
- `HistoricalMigrationPlannerTests.java`.

Modificados: `config/HistoricalMigrationConfig.java` para registrar el planner bajo
la desactivación/DRY-RUN existentes, y `dto/ReconciliationReport.java` para añadir
`MANUAL_VERIFIED`. Nuevos artefactos: este documento y los tres CSV anteriores.
No se alteraron las decisiones de la especificación ni los reportes previos.

Desactivar con `historical.migration.enabled=false` y reiniciar. Para revertir
solo H1.2, revisar cambios posteriores y retirar los nuevos archivos anteriores,
el bean `historicalMigrationPlanner` y el valor `MANUAL_VERIFIED` añadido al enum.
Conservar H1/H1.1, sus propiedades, pruebas y todos los cambios locales previos.
No se necesitan SQL, restauración de datos ni modificación de originales.
No usar reset/stash ni restauración global. Un plan local también puede descartarse
y regenerarse con snapshots vigentes, sin efectos sobre ningún dato persistido.

## Pendientes

Obtener catálogo de sucursales aprobado e inventario de ocupación con origen/fecha;
completar el auxiliar con correspondencias e identificadores del mismo tipo; resolver
la diferencia semántica proceso/expediente de la fórmula y las otras incidencias
históricas. Si no hay evidencia suficiente, seguir en revisión. No adaptar ni
relajar automáticamente esas reglas a partir de coincidencias de nombres o del
número que el plan proponga. La continuidad transaccional MAX + 1 no forma parte
de esta entrega y permanece pendiente de H2 autorizado.
