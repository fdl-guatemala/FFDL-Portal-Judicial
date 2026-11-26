# H2A.4 — Identificadores internos y factibilidad de saldos

Validación del 18 de noviembre de 2026. Exclusivamente DRY-RUN. No se ejecutaron
inserciones, actualizaciones, reservas de secuencias, migraciones ni macros.
Se conservaron los cambios locales y no se modificaron frontend, EnEjecucion,
entidades, DTO de escritura ni el cálculo financiero habitual.

## Resultado sobre el original

Libro leído desde Descargas con acceso de lectura compartida. SHA-256 antes y
después: `58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Catálogo e inventario de entrada: `docs/historico-sucursales-registradas/`.
El inventario es una instantánea; esta simulación no reserva correlativos ni
revalida ocupación mediante escrituras.

| Resultado | Cantidad |
|---|---:|
| Expedientes reconocidos | 41 |
| Listos | 0 |
| En revisión | 41 |
| Bloqueados, estado CASO/BLOCKED | 0 |
| Fichas vinculadas / pendientes | 36 / 13 |
| Actuaciones asociadas al caso / pendientes / omitidas | 250 / 125 / 1 |
| Personas individualmente confirmadas | 0 |
| Conjuntos de demandados pendientes de confirmar | 41 |
| Saldos individuales calculables con pertenencia verificada | 0 |
| Intenciones potenciales de identidad de caso | 41 |
| Valores numéricos de ID asignados o reservados | 0 |
| Códigos históricos ausentes en este original | 0 |
| Fechas históricas literales válidas / fórmulas en revisión | 5 / 36 |
| Fechas históricas realmente ausentes en este original | 0 |
| Totales que conservan revisión manual | 4 |

La cantidad de personas y, por tanto, de saldos individuales pendientes es
**indeterminada**. No equivale a 41 demandados: 40 celdas contienen conjuntos de
nombres y una contiene una fórmula. No se dividen textos por conjunciones, no
se deduplican personas solo por nombre ni se asigna todo el saldo al primer nombre.
Los IDs internos resuelven la clave técnica; no prueban quién integra cada caso.

Los 41 expedientes tienen candidatos de capital, gastos administrativos, mora y
cobranza a nivel del caso. En los 41, edictos está ausente y costas procede de
una fórmula no aceptada como base individual. Además, falta la atribución de
cada base a una persona verificada. Por eso no se llama al calculador con estos
importes. Una ausencia de edictos tampoco significa cero.

Los estados CASO/REVIEW no indican que no haya incidencias bloqueantes de detalle:
persisten ocho fechas de actuaciones inválidas, una descripción insuficiente,
dos identificadores de tipo ambiguo y una identidad de expediente por resolver
en la evidencia H1. Véanse hoja, fila, origen y causa en los CSV. No habilitan importación.
Los cuatro totales de las filas 6, 23, 24 y 30 del resumen siguen pendientes.
Las 13 fichas sin asociación y las 125 actuaciones pendientes no se promueven.
Las 250 asociadas conservan autor histórico desconocido; no se inventa uno.

## Implementación

`HistoricalFeasibilityPlanner` produce por expediente el estado del crédito
opcional y de la fecha histórica, las bases candidatas del caso, sus carencias
y la pertenencia individual pendiente. `HistoricalFeasibilityReport` incorpora
esas decisiones con hoja, fila, sourceId y clave de caso. Los CSV publicables
incluyen referencias técnicas y huellas; no nombres, códigos reales, fechas
personales ni importes originales.

El código histórico ausente produce `ABSENT_NULL_ALLOWED` y valor NULL. Un valor
presente inválido o un encabezado duplicado requiere revisión. No se usa como
clave primaria ni como sustituto de la identidad verificable del expediente.
Las fechas literales válidas se conservan en memoria; las ausentes son NULL.
Las fórmulas permanecen en revisión, sin ejecutar ni aceptar su caché como fecha
de actualización, y sin sustituirla por una actuación, presentación o importación.

`HistoricalIndividualBalance` exige pertenencia individual confirmada y las seis
bases explícitas del cálculo completo. Reutiliza `CalculoFinanciero.base` y la
sobrecarga de seis argumentos de `calcular`; no cambia fórmulas, signos, rango
ni precisión. Valida también cobranza y edictos antes de totalizar, sin redondear
entradas inválidas. No introduce los valores predeterminados de cero o costas 500.
Los campos faltantes se devuelven individualmente; no se invoca ningún servicio
de creación de demandados.

La regla de planificación pasa de H2A.3-1 a H2A.4-1. Se conservan constructores
compatibles de los reportes. Las relaciones de vista previa usan claves de origen
de caso, no códigos de crédito ni IDs inventados. La regla nueva invalida la
aprobación de planes anteriores; no se deben reutilizar como permisos de escritura.

## Contrato y propuestas pendientes

El contrato completo, requisitos externos y propuesta de fecha opcional están
en [CONTRATO-Y-PENDIENTES.md](docs/historico-h2a.4/CONTRATO-Y-PENDIENTES.md).

`casos.no_asistencia_financiera` ya admite NULL en entidad, DTO y PostgreSQL.
No requiere migración. `grupos.codigo` sigue obligatorio y único: es otro campo,
no se elimina esa restricción ni se rellena con el código histórico ausente.

La fecha de actualización histórica no tiene un campo propio actual.
`casos.actualizado_en` es técnico, NOT NULL y administrado automáticamente;
no debe hacerse nullable ni recibir la fecha del Excel. Se propone conservar
la fecha histórica opcional en procedencia del futuro lote, o añadir un campo
separado nullable si debe consultarse en el caso. Ambas opciones requieren
revisión previa; no se implementó ni aplicó ningún cambio de esquema.

## Evidencias y reproducción

En `docs/historico-h2a.4/resultado-original/`:

- `resumen.txt`: cantidades y salvaguardas.
- `factibilidad-individual.csv`: las 41 evaluaciones, ubicación, origen, campos necesarios y estado de fechas/crédito.
- `previsualizacion.csv`: decisiones y campos con causas por origen.
- `actuaciones-por-caso.csv`: asociaciones y pendientes.
- `normalizacion-financiera.csv`: procedencia anonimizada y totales en revisión.
- `h12-evidencia.csv` y `manifiesto.csv`: trazabilidad de lectura y planificación.

Se conserva la normalización de H2A.2/H2A.3: 35 moras cambiadas, diferencia
acumulada -0.004728629998961 y siete componentes aceptados por representación,
sin compensar monto reclamado ni resolver los cuatro totales pendientes.
La procedencia financiera con valores originales permanece fuera del repositorio,
en `C:\Users\Practicante2026\Documents\FFDL-backups\historico-h2a4-20261118\procedencia-financiera.csv`.
No se incluye su contenido en logs ni en este informe.

El CLI offline se ejecutó dos veces sobre el original. Son idénticos por SHA-256
los CSV de previsualización, actuaciones, normalización y factibilidad. Las
marcas de ejecución del manifiesto sí corresponden a cada ejecución. El ledger
durable sigue sin desplegarse: determinismo del dry-run no significa idempotencia
persistida ya habilitada. El usuario offline sigue sin ser un usuario autenticado
apto para importar. Se verificaron los bytes originales sin modificar el libro.

Repetición, desde backend, después de compilar el CLI contra las clases actuales:

```powershell
java -cp 'target/legacy-review;target/classes;target/legacy-review/lib/*' HistoricalH2aPreview 'C:\Users\Practicante2026\Downloads\Reporte de procesos judiciales.xlsm' docs/historico-sucursales-registradas target/h2a4-otra-revision
```

Utilizar una carpeta de salida nueva: el CLI no sobrescribe informes existentes.
Mantener `historical.migration.enabled=false`, `historical.migration.dry-run=true`,
`historical.migration.h2a.enabled=false` y
`historical.migration.h2a.writes-enabled=false`. El CLI solo produce reportes.

## Pruebas ejecutadas

Comando de selección ejecutado con Maven 3.10.0 instalado (equivalente al
wrapper del proyecto), modo offline y el repositorio Maven local:

```text
mvn -o -Dmaven.repo.local=C:\Users\Practicante2026\.m2\repository -Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests verify
```

Resultado final: **146 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS**.
Ocho pruebas nuevas de factibilidad cubren crédito ausente/presente y anonimato,
relaciones sin IDs ficticios, ejecución repetida, fecha ausente/literal/fórmula,
cálculo por reglas vigentes, pertenencia sin confirmar, cada base faltante,
cero explícito y signo/precisión/rango inválidos en las seis bases.
La selección también verifica H1, H1.1, H1.2, H2A anteriores y regresión de
actuaciones, demandados, cálculo general y el lector legacy sin modificarlo.

El primer intento detectó un fallo en la prueba nueva de repetición: serializaba
el workbook sintético dos veces, pudiendo cambiar sus bytes ZIP y, correctamente,
la huella del origen. Se corrigió la prueba para repetir los mismos bytes; no
se relajó la comparación del plan ni la detección de cambios de archivo.
La última revisión amplió la validación de las seis bases del adaptador y volvió
a ejecutar toda la selección. Log final: `target/h2a4-final-verify.log`.

No se ejecutó suite global, frontend ni inserciones de integración contra
PostgreSQL. No se atribuye a esta ejecución la resolución de fallos globales
preexistentes documentados en H2A.1. `git diff --check` terminó sin errores;
Git emitió avisos de conversión LF/CRLF en cambios locales anteriores.

## Archivos y reversión exclusiva

Nuevos: `HistoricalFeasibilityReport.java`, `HistoricalFeasibilityPlanner.java`,
`HistoricalIndividualBalance.java`, `HistoricalFeasibilityTests.java`, este
informe y `docs/historico-h2a.4/`.

Modificados: `HistoricalBatchReport.java` (componente feasibility y constructores),
`HistoricalBatchPlanner.java` (integración, causas y versión) y
`tools/HistoricalH2aPreview.java` (nuevo CSV y contadores).

Para revertir exclusivamente H2A.4: revisar diferencias locales; retirar sus
cuatro clases nuevas y las integraciones de factibilidad/fecha histórica,
restaurar puntualmente las causas previas y la versión H2A.3-1; retirar del CLI
el CSV y contadores nuevos. Conservar los demás cambios H1–H2A.3 y del usuario.
No restaurar archivos completos ni usar reset/stash. No hace falta restauración
SQL ni del Excel porque no se modificaron. Conservar evidencias conforme a
custodia y regenerar cualquier plan después de revertir su versión.

Pendientes antes de una fase con escrituras: confirmar integrantes y su origen,
obtener bases individuales explícitas (incluidos edictos/costas), resolver
catálogos y estados, cuatro totales, identidad del expediente ambiguo, fichas
huérfanas y política de autor/procedencia. Aprobar almacenamiento de fecha
histórica y ledger transaccional. No se inició H2B.
