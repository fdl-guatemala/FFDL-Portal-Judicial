# H2A.5-2 — Edictos vacío equivale a cero histórico

18 de noviembre de 2026. Decisión aprobada aplicada exclusivamente al planificador
del Excel histórico del abogado. DRY-RUN, sin cambios en PostgreSQL, Excel,
cálculos financieros habituales, frontend o EnEjecucion. No se ejecutaron macros,
migraciones, commits, despliegues ni H2B. Se revisaron AGENTS.md, Git, lector,
planificador, reportes y pruebas, conservando los cambios locales existentes.

## Cambio mínimo y procedencia

Si el encabezado Edictos existe una sola vez y la celda de su fila está vacía,
el plan incorpora `BigDecimal.ZERO.setScale(2)`. Se incluyen celdas no materializadas
en una columna conocida, celdas BLANK y cadenas vacías o con solo espacios.
Un encabezado ausente/duplicado, una fórmula, un marcador no vacío, un negativo
o un importe inválido no autorizan la inferencia. Los importes explícitos válidos
conservan su valor y procedencia, incluido cero explícito.

La inferencia se registra con causa `HISTORICAL_EDICTOS_EMPTY_INFERRED_ZERO`,
hoja/fila, columna, sourceId y clave de componente originales. El `original`
permanece NULL y el normalizado es 0.00; no se presenta un cero inventado como
original del Excel. La diferencia de normalización es NULL porque no había un
número original que restar. El CSV privado deja esos campos vacíos; el público
y la previsualización indican expresamente la causa de inferencia. La colección
de valores originales tampoco agrega una celda literal que nunca existió.

El modelo de procedencia solo permite original NULL para esta combinación
exacta: componente Edictos, causa de inferencia y valor 0.00 con escala dos.
El repartidor admite ese original ausente controlado y continúa validando los
valores monetarios efectivos. Los demás componentes no adquieren esta excepción.
La regla de lote pasa de H2A.5-1 a H2A.5-2 para impedir reutilizar silenciosamente
aprobaciones o huellas de contenido con las reglas anteriores.

## DRY-RUN completo sobre el original

Se utilizó el libro de Descargas y el catálogo/inventario previamente registrado
en `docs/historico-sucursales-registradas/`. No se reservaron IDs o correlativos.
SHA-256 del original:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.

| Resultado | Antes H2A.5-1 | Ahora H2A.5-2 |
|---|---:|---:|
| Expedientes reconocidos | 41 | 41 |
| Listos para importación / revisión / estado CASO bloqueado | 0 / 41 / 0 | 0 / 41 / 0 |
| Composiciones confirmadas / pendientes | 40 / 1 | 40 / 1 |
| Demandados identificados por expediente | 51 | 51 |
| Saldos base individuales calculados | 51 | 51 |
| Totales individuales completos calculados | 0 | 50 |
| Expedientes con seis bases y composición que permiten cálculo completo | 0 | 39 |
| Distribuciones financieras sin incidencias propias / en revisión | 0 / 41 | 34 / 7 |
| Edictos inferidos de celdas vacías | 0 | 41 |
| Cuotas de componentes financieros | 254 | 305 |
| Cuotas separadas de monto en demanda de referencia | 50 | 50 |
| Fichas vinculadas / pendientes | 36 / 13 | 36 / 13 |
| Actuaciones asociadas / pendientes / omitidas | 250 / 125 / 1 | 250 / 125 / 1 |

Los 51 son participaciones como demandados en sus casos, no una deduplicación
de personas distintas en toda la institución. Edictos también se interpreta a
nivel del caso sin integrantes confirmados, pero no se distribuye allí.

**Calculable no significa aprobado.** Los cuatro expedientes con diferencias
de totales pueden tener cuotas calculadas, pero permanecen en revisión. Las
34 distribuciones PROPOSED solo superan el examen de reparto financiero: el
plan integral conserva los 41 casos en REVIEW por catálogos, estados, identidad,
fechas/procedencia y demás pendientes. No hay expedientes aprobados para importar.
El contador antiguo calculableIndividualBalances cuenta casos, no personas:
39 casos permiten 50 totales individuales completos. El otro demandado con saldo
base calculado pertenece al caso cuyas costas siguen sin confirmar.

La auditoría independiente verificó 278 conjuntos caso/componente repartidos,
incluyendo 39 referencias separadas del monto reclamado. Cero diferencias de
conservación, saldos inconsistentes, cuotas duplicadas o diferencia neta de
reparto. Las 51 nuevas cuotas de Edictos son 0.00: no agregan sobrantes; se
mantienen 20 centavos repartidos por el orden estable de origen y una diferencia
individual máxima frente a la cuota ideal de 0.0075 en el resto de componentes.
Ningún monto reclamado se ajustó para compensar diferencias.

## Incidencias restantes

| Ubicación del resumen | Pendiente |
|---|---|
| Filas 6, 23, 24 y 30 | Los mismos cuatro totales originales discrepantes; revisión obligatoria conservada. |
| Fila 19 | Fórmula de demandados hacia ficha sin vínculo verificable para ese caso. Cantidad desconocida y ninguna cuota distribuida. |
| Fila 29, J | Monto reclamado con 13 decimales; no se le aplica la regla de Edictos ni se normaliza automáticamente. |
| Fila 31, P | Caché de costas contradictoria con sus componentes/fórmula; no se distribuyen esas costas y el total individual sigue pendiente. |

Continúan los catálogos sin correspondencia, decisiones de estado/transacción,
36 fechas históricas almacenadas como fórmulas, autores históricos desconocidos
y las 13 fichas pendientes. La evidencia heredada mantiene ocho fechas de
actuaciones inválidas, una descripción insuficiente, dos identificadores de
tipo ambiguo y una identidad de expediente por resolver. El estado agregado
CASO/BLOCKED=0 no elimina incidencias bloqueantes de detalle.

## Pruebas ejecutadas

Comando ejecutado desde backend con Maven 3.10.0 instalado y repositorio local:

```text
mvn -o -Dmaven.repo.local=C:\Users\Practicante2026\.m2\repository -Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests verify
```

**176 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS.** Incluye las
167 anteriores y nueve pruebas nuevas de HistoricalEmptyEdictosTests. Se
actualizó una expectativa previa de HistoricalDistributionTests que exigía
mantener Edictos vacío pendiente; ahora comprueba la decisión aprobada y que
las costas del caso siguen aplicándose una sola vez. No se relajaron las
validaciones de los demás componentes ni se ocultaron errores.

Las nuevas pruebas verifican vacíos físicos/BLANK/cadenas, cero explícito,
importe positivo con restos, reparto entre tres integrantes, conservación,
procedencia y original NULL, cada otro componente ausente sin conversión a
cero, encabezado ausente/duplicado, fórmulas/marcadores/importes inválidos y
repetición manteniendo revisión de totales. Log: `target/h2a5-edictos-verify.log`.

Se ejecutó dos veces el DRY-RUN completo. Se comparan distribución,
previsualización, factibilidad, normalización y actuaciones. Frente a H2A.5-1,
los informes de normalización financiera y actuaciones son idénticos por
SHA-256: las 35 conversiones de mora, siete correcciones de representación,
sus diferencias y las asociaciones judiciales permanecen iguales.
Los cinco informes comparados fueron idénticos entre ambas ejecuciones y se
verificaron exactamente las filas 6, 23, 24 y 30 en revisión de totales. El
original conservó su SHA-256. Evidencia: `validacion-repeticion.txt` en la carpeta
actualizada. `git diff --check` terminó con código 0.
No se ejecutó suite global, frontend ni persistencia de integración; no se
afirma haber resuelto los fallos globales documentados anteriormente.

## Informes y archivos

La evidencia anterior se conserva sin sobrescribirla. Resultado actualizado en
`docs/historico-h2a.5/edictos-vacios/`: resumen, manifiesto, previsualización,
distribución, factibilidad, normalización, actuaciones, evidencia H1.2 y
auditoría del reparto. Se emplean índices de hoja/fila y claves de origen;
no nombres ni identificadores personales reales en informes públicos o logs.

Procedencia financiera privada, fuera del repositorio:
`C:\Users\Practicante2026\Documents\FFDL-backups\historico-h2a5-edictos-20261118\procedencia.csv`
y `procedencia.csv.distribucion.csv`. No se publica su contenido.

Modificados en esta actualización:

- HistoricalDistributionPlanner.java: inferencia solo en Edictos con encabezado válido.
- HistoricalDistributionReport.java: original ausente controlado y exportación de procedencia.
- HistoricalEqualDistribution.java: manejo del original ausente permitido, sin cambiar centavos.
- HistoricalBatchPlanner.java: versión y causa de inferencia en el campo de previsualización.
- HistoricalDistributionTests.java: expectativa de Edictos actualizada.
- tools/HistoricalH2aPreview.java: contadores de inferencias y totales individuales completos.
- HISTORICO-H2A.5.md: referencia al resultado vigente.

Nuevos: HistoricalEmptyEdictosTests.java, este informe y su carpeta de evidencias.
No se modificaron entidades, esquema, configuración, dependencias, frontend o
el servicio financiero habitual.

## Desactivación, reversión y siguiente revisión

Se mantienen historical.migration.enabled=false, dry-run=true,
historical.migration.h2a.enabled=false y writes-enabled=false. El CLI explícito
solo genera informes. El ledger sigue sin desplegarse; la simulación repetida
no demuestra importación concurrente persistida ni habilita escrituras.

Para revertir solo esta decisión, retirar la rama de inferencia de Edictos,
restaurar original obligatorio/normalizationDifference en Amount y su exportación,
retirar la excepción del repartidor y los cambios de procedencia del campo,
volver a H2A.5-1 y a la expectativa anterior de la prueba afectada. Retirar
puntualmente las pruebas nuevas/contadores si ya no se necesitan. Preservar
H2A.5 y todos los demás cambios locales; no restaurar archivos completos ni
usar reset/stash. No se necesita SQL inverso ni restauración del Excel. Conservar
evidencias y regenerar planes tras cualquier cambio de reglas.

Siguiente revisión: composición de fila 19, monto reclamado de fila 29,
costas de fila 31, los cuatro totales y contratos pendientes de catálogos,
estado y procedencia solidaria. No avanzar a H2B por disponer ahora de cuotas
calculables.
