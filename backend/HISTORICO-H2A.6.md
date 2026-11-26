# H2A.6 — Elegibilidad individual sin habilitar escrituras

19 de noviembre de 2026. Exclusivamente DRY-RUN. No se modificaron PostgreSQL,
Excel, EnEjecucion, frontend, entidades judiciales, permisos, cálculos financieros
habituales, dependencias o archivos .env. No se ejecutaron macros, evaluadores
Excel, migraciones, commits, push, despliegues ni H2B. Se revisaron AGENTS.md,
Git, H1–H2A.5, auditoría de elegibilidad y pruebas, conservando los cambios locales.

## Resultado y limitación de entorno

Se eliminó la salida fija de casos en REVIEW. El planificador ahora evalúa
individualmente origen, catálogos, identidad/finanzas, actuaciones y condiciones
de persistencia. READY es alcanzable con evidencia completa, comprobado con
datos sintéticos. READY describe elegibilidad del plan; no autoriza una escritura
ni desactiva HistoricalBatchSafety.

**Docker y PostgreSQL local no estuvieron disponibles durante esta ejecución.**
Fallaron tanto el acceso al daemon como la conexión a 127.0.0.1:5433. No se
iniciaron servicios ni se cambió infraestructura. El reporte real usa la última
instantánea READ ONLY, capturada el **18/11/2026 a las 14:56:52 de Guatemala**,
marcada explícitamente `DATABASE_SNAPSHOT_CURRENT=false`. No se presenta como
verificación del catálogo actual. La falta de evidencia actual impide READY.

| Categoría individual | Expedientes |
|---|---:|
| A. READY reales | 0 |
| B. Origen validado, condiciones de persistencia pendientes | 30 |
| C. Revisión por datos de origen o actuaciones locales | 11 |
| D. Bloqueados por incompatibilidad técnica individual | 0 |

La partición suma 41. El cero de D no significa que el entorno esté operativo:
la disponibilidad/verificación actual es una reserva global de persistencia
registrada en los 41 casos, incluidos los de categoría C. D identifica conflictos
individuales como aprobaciones obsoletas, IDs inexistentes o inventario incoherente.

Se conservan 51 demandados identificados, 51 saldos base y **50 totales individuales
completos**. Permanecen las 250 actuaciones vinculadas, 125 pendientes, una omitida
por el lector anterior y las 13 fichas sin asociación. Los cálculos completos no
promueven un caso con contradicciones, catálogos o decisiones pendientes.

La [matriz de los 41 casos](docs/historico-h2a.6/resultado-final/matriz-expedientes.csv)
incluye sucursal, correlativo pseudonimizado, categoría, cinco dimensiones de
validación, integrantes, saldos/totales, actuaciones locales, tratamiento de
fecha, huella de fórmula y causas específicas. No publica nombres, identificadores
judiciales ni correlativos reales.

## Evaluación implementada

`HistoricalEligibilityPlanner` reemplaza la clasificación fija por:

1. BLOCKED_TECHNICAL si la evidencia individual es contradictoria: origen o
   catálogo cambiados frente a la aprobación, IDs no existentes, actor distinto,
   sucursal/numeración conflictiva o capturas de catálogo/ocupación incoherentes.
2. REVIEW_SOURCE si hay datos contradictorios o insuficientes: integrantes sin
   confirmar, precisión no aprobada, totales/costas discrepantes, fecha inválida,
   identidad no verificable o actuaciones locales pendientes/omitidas.
3. VALIDATED_PENDING_PERSISTENCE si el origen supera esa evaluación pero faltan
   correspondencias, decisiones o evidencias para preparar una persistencia segura.
4. READY únicamente cuando las tres listas anteriores están vacías.

La evaluación distingue coincidencias de catálogo propuestas y correspondencias
aprobadas. Un nombre coincidente no aprueba un mapeo. Cada ID aprobado debe existir
en su catálogo observado; la sucursal se comprueba también contra sus IDs reales.
Los correlativos generados no crean identidad original ni asociaciones de fichas.

Las aprobaciones individuales se vinculan a todos los bytes del archivo, la
huella del catálogo y una referencia de revisor. Si cualquiera cambia, no se
reutiliza la aprobación. Las decisiones de campos se incorporan a la huella de
contenido para evitar omitir como repetida una operación cuyo mapeo cambió.
No se usa como clave el nombre de una persona o un código de crédito opcional.

HistoricalEligibilityInputs representa **evidencia interna confiable**, no una
petición HTTP ni credenciales. Un hash identifica la evidencia; no autentica por
sí solo al revisor o al actor. El futuro llamador servidor deberá construirla
desde lecturas verificadas, revisión autorizada y contexto autenticado. El CLI
entregado no admite aprobaciones o IDs arbitrarios como argumentos, y deja
actor, ledger y contrato operativo sin acreditar; no fabrica aprobaciones reales.

Para READY se exige también inventario de idempotencia, actor autenticado
coincidente con el responsable y referencia del contrato de persistencia/procedencia
revisado. Un grupo existente necesita tanto existencia como evidencia de que
puede vincularse; su mera existencia no basta por la restricción UNIQUE de grupo.
La opción de no crear entidad Grupo requiere una decisión explícita, no se
infiere automáticamente por cantidad de demandados.

Los constructores y la firma anterior de preview se conservan. Esa firma usa
evidencia no disponible y, por tanto, no aprueba por defecto. Las actuaciones
válidas solo reciben READY en el plan cuando su caso también cumple los
requisitos; las huérfanas siguen pendientes y las omitidas conservan su estado.
El reporte de asociación de actuaciones y sus datos originales no se altera.

## Fecha histórica: comprobación específica

Se verificaron **36 celdas FORMULA de la columna U, índice 21**, cuyo encabezado
normalizado es `fechadeactualizacion`. Las cinco fechas literales válidas se
conservan; las 36 fórmulas producen NULL bajo la decisión aprobada.

`HistoricalDate.originalFormula` conserva exactamente la expresión en memoria,
con toString redactado. Se publican ubicación y huella; la fórmula original se
guarda fuera del repositorio en UTF-8 codificado Base64, reversible sin evaluarla.
Base64 no es cifrado: esos archivos siguen siendo privados. No se utiliza la
caché, una fecha de actuación, presentación o importación como sustituto.
No se modifica `casos.actualizado_en` ni su auditoría técnica.

La excepción no se aplica a otras fechas, encabezados duplicados o fechas
literales inválidas. Una incidencia de referencia H1 atribuible exclusivamente
a esa fecha opcional puede conservarse como información cuando no existe una
referencia de última gestión que también necesite revisión. Una referencia
inválida de última gestión permanece en revisión: no se elimina genéricamente
una causa H1 para aumentar READY. Las incidencias originales siguen disponibles.

## Catálogos: propuestas y ausencia de altas

La última captura disponible coincide con el contexto facilitado, pero no se
revalidó hoy. Contiene tres sucursales, cuatro estados y ningún juzgado, tipo
de juicio, garantía u oficial.

| Catálogo | Valores de origen distintos detectados | Propuesta |
|---|---|---|
| Sucursales | Guatemala, Mazatenango y Quetzaltenango | Correspondencias previas 694/695/696; requieren captura actual antes de READY. |
| Juzgados | 28 literales distintos y una fórmula | Revisar denominaciones, equivalencias y futuras altas; fórmula de fila 19 pendiente. |
| Tipos de juicio | 4 literales distintos | Propuesta de catálogo, sin asignar IDs. |
| Tipos de garantía | 2 literales distintos | Propuesta de catálogo, sin asignar IDs. |
| Oficiales | 9 literales distintos y una fórmula | Revisar denominaciones y fórmula de fila 19; no inventar oficiales. |
| Estados | Ningún estado judicial explícito en el resumen | Cuatro estados disponibles en la captura anterior; elección requiere regla/aprobación. |

Los conteos de textos no demuestran equivalencias semánticas ni la cantidad
definitiva de entidades a crear. Las
[45 propuestas](docs/historico-h2a.6/resultado-final/catalogos-propuestas.csv)
tienen referencias `PROPOSAL-…`, huellas y filas de origen; **assigned_id queda
vacío**. Esas referencias no son IDs PostgreSQL y no se usan para declarar READY.
Los valores originales correspondientes se conservan solo en el archivo privado.

Una referencia presente necesita correspondencia aprobada y verificada. Si un
campo de catálogo realmente está ausente y su modelo es opcional, se conserva
NULL; no se inventa un registro. Una fórmula de catálogo sin verificar no se
trata como ausencia. Se conservan las FK y validaciones de las entidades actuales.

## Estados, marcas y decisiones pendientes

No se agregaron valores predeterminados. X y vacío no se interpretan como TRUE
o FALSE automáticamente. Se conservan los booleanos inequívocos ya admitidos
por el Portal; una aprobación no puede contradecir un booleano explícito.
En el original, los 186 X, 98 vacíos y tres textos no estándar siguen requiriendo
reglas por campo. Transacción y Archivado no tienen columnas de origen.

[Decisiones pendientes por caso](docs/historico-h2a.6/resultado-final/decisiones-pendientes.csv)
identifica estado judicial y cada marca con columna y forma del dato, sin
proponer defaults no aprobados. Los estados de EnEjecucion no se utilizan.
No se modificó su lector ni la obligatoriedad de cod_opera.

También requieren revisión la necesidad de Grupo y su vínculo, la procedencia
solidaria, el actor importador, el ledger y el contrato de persistencia específico.
READY no habilita un escritor: H2B y cualquier cambio de esquema siguen fuera
del alcance. Al ejecutar una importación futura se deberá revalidar el inventario,
la concurrencia, las autorizaciones y los correlativos en la transacción real.

## Once revisiones de origen y sus solapamientos

| Filas del resumen | Motivo |
|---|---|
| 6, 23, 24, 30 | Cuatro totales discrepantes; se mantienen las causas financieras anteriores. |
| 19 | Identidad/composición sin confirmar; también tiene referencias de juzgado y oficial por fórmula sin verificar. |
| 29 | Referencia de monto reclamado con precisión incompatible; sin redondeos adicionales. |
| 31 | Costas contradictorias y total individual incompleto; sin cero o mínimo sustitutivo. |
| 12, 36, 38 | Seis actuaciones locales con fechas no aceptadas, repartidas 3/1/2. |
| 22 | Actuación local omitida por falta de descripción. |

Las siete filas indicadas expresamente en el requerimiento son distintas; no
se solapan entre sí. Los cuatro casos con incidencias locales de actuaciones
son otros cuatro: por eso quedan 11 en REVIEW_SOURCE y 30 de origen validado.
Dentro de la fila 19 sí se solapan varias causas, sin multiplicar expedientes.

Los 34 casos con distribución financiera limpia se conservan como tal; cuatro
tienen historial local que requiere revisión, de modo que no cumplen todas
las dimensiones para READY. No se descartan actuaciones para promoverlos.

Las 13 fichas huérfanas no se agregan como reserva global ni se vinculan por
nombre o correlativo generado. Sus 119 actuaciones pendientes permanecen
separadas: 117 por asociación y dos por fecha. Las otras seis pendientes sí
tienen caso conocido. No se duplican actuaciones por demandado y su alcance
se conserva en CASE, con demandado_id NULL.

## Finanzas y trazabilidad conservadas

Se mantienen Edictos vacío = 0.00 solo para este origen, original NULL y causa
explícita de inferencia; 305 cuotas financieras, reparto igualitario en centavos,
sobrantes por orden estable y conservación por componente. Las 35 conversiones
de mora y siete residuos de representación de capital/administrativos no cambian.
No se ajusta monto reclamado ni total para compensar diferencias.

Los informes de distribución, normalización y actuaciones se comparan por
SHA-256 con H2A.5. La procedencia de fórmulas y referencias se exporta por separado,
con el mismo sourceId y coordenadas. Las fuentes originales no se modifican.
La comparación ejecutada confirmó esos tres informes idénticos a H2A.5 y todos
los informes públicos repetidos idénticos. Se verificaron las 36 expresiones
privadas decodificando Base64 y recalculando sus huellas, sin evaluarlas: todas
coinciden con su fila de procedencia pública, columna 21 y valor NULL. La matriz
contiene exactamente 41 sourceId distintos y las 11 filas de revisión previstas.
`git diff --check` terminó con código 0.

## Pruebas y resultados reales

Comando ejecutado desde backend con Maven 3.10.0 existente, offline:

```text
mvn -o -Dmaven.repo.local=C:\Users\Practicante2026\.m2\repository -Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests verify
```

**198 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS.** Son las 176 de
regresión y 22 nuevas de HistoricalEligibilityTests, con datos sintéticos.
Incluyen READY completo, REVIEW pendiente, IDs inexistentes, catálogos incompletos,
nombre coincidente sin aprobación, estados, marcas ausentes/contradictorias,
sucursal no acreditada, identidad no inventada por correlativo generado,
grupo inexistente/ocupación no verificada, cambios de origen/catálogo/decisiones,
actor incompatible, fecha opcional/fórmula de otro campo, referencias de última
gestión, aislamiento de huérfanas, actuaciones locales, reparto y determinismo.

Las pruebas READY utilizan IDs del inventario sintético de prueba, no IDs
ficticios para los 41 expedientes reales. Se comprueba además que el guard
rechaza salir de DRY-RUN. No se modificaron las reglas financieras habituales.

Los primeros intentos detectaron pérdida de dos causas de advertencia financiera,
que se corrigió en código sin debilitar esas pruebas. También se corrigió la
construcción de celdas de los fixtures nuevos y el alcance de la excepción de
fecha. La prueba anterior de fecha histórica cambió su expectativa conforme a
la decisión aprobada; los demás controles se mantienen. Log definitivo:
`target/h2a6-final-verify.log`.

Se compiló y ejecutó el CLI con el original y se repitió la simulación. La
evidencia de comparación e invariantes está en `validacion.txt` junto al resultado.
No se ejecutó suite global, frontend, persistencia real, arranque Spring conectado
a PostgreSQL o nuevas consultas SQL exitosas. Los fallos globales anteriores no
se declaran resueltos; no se presenta la captura del día 18 como una consulta del 19.

## Archivos y operación

Nuevos:

- `historico/dto/HistoricalEligibilityInputs.java`.
- `historico/dto/HistoricalEligibilityReport.java`.
- `historico/service/HistoricalEligibilityPlanner.java`.
- `HistoricalEligibilityTests.java`.
- `tools/HistoricalH2a6Preview.java`.
- Este informe y `docs/historico-h2a.6/`.

Modificados: HistoricalBatchPlanner.java, HistoricalBatchReport.java,
HistoricalFeasibilityPlanner.java, HistoricalFeasibilityReport.java y la
expectativa de fórmula en HistoricalFeasibilityTests.java. Se preservan
constructores anteriores y la configuración desactivada por defecto.

Resultado autorizado de esta ejecución:
`docs/historico-h2a.6/resultado-final/`, con matriz, elegibilidad, propuestas,
decisiones, procedencia pública, causas agrupadas y los informes financieros y
de actuaciones. `resultado-inicial` es evidencia intermedia. Los informes H2A.5
anteriores se conservan como históricos; su auditoría de clasificación fija no
debe interpretarse como evaluador H2A.6.

Privado, fuera del repositorio:
`C:\Users\Practicante2026\Documents\FFDL-backups\historico-h2a6-20261119\validado\`:
`fechas-originales-base64.csv` y `catalogos-originales-base64.csv`. Sus cadenas
permiten reconstruir exactamente expresiones/textos de origen sin ejecutarlos;
no deben publicarse. Base64 es codificación, no protección criptográfica.

El CLI recibe Excel, instantánea JSON de solo lectura, salida nueva y carpeta
privada externa opcional. No conecta a PostgreSQL ni recibe aprobaciones de
catálogos/actor desde sus argumentos. Rechaza un destino privado dentro del
repositorio y usa CREATE_NEW para no sobrescribir evidencias.

## Desactivación y reversión exclusiva

Mantener historical.migration.enabled=false, historical.migration.dry-run=true,
historical.migration.h2a.enabled=false y historical.migration.h2a.writes-enabled=false.
No se cambió ninguna propiedad ni existe un escritor activado por READY.

Para revertir H2A.6: revisar cambios posteriores y retirar puntualmente la
integración de eligibility y el nuevo overload de preview; volver a H2A.5-2,
sus huellas y clasificación anterior. Retirar el componente adicional de
HistoricalBatchReport y las clases nuevas cuando no tengan referencias.
Restaurar la expectativa y el tratamiento anteriores de fórmula histórica,
conservando la nulabilidad de fechas realmente ausentes. Mantener H1–H2A.5,
Edictos, reparto, fecha de traslado opcional y migración 007 intactos.
No restaurar archivos completos, usar reset/stash ni eliminar cambios ajenos.
No hay SQL inverso ni Excel que restaurar. Conservar evidencias según custodia
y regenerar planes al cambiar de versión de reglas.

Siguiente revisión: disponer de Docker/PostgreSQL para capturar catálogos actuales,
revisar las propuestas y aprobar las decisiones de estados/marcas y vínculo de
grupo. Después, resolver las 11 revisiones locales y revisar el contrato operativo.
No iniciar H2B ni importar por tener un cálculo completo.
