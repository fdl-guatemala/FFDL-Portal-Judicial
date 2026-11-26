# H2A.5 — Distribución igualitaria histórica

**Actualización vigente: H2A.5-2 (Edictos vacío = 0.00).** Véase
[HISTORICO-H2A.5-EDICTOS.md](HISTORICO-H2A.5-EDICTOS.md) y los informes en
`docs/historico-h2a.5/edictos-vacios/`. La regla anterior de mantener Edictos vacío
como importe desconocido queda sustituida exclusivamente para esta columna del
Excel histórico del abogado. El resto de este documento conserva la evidencia
de H2A.5-1; sus cifras anteriores no representan el resultado actualizado.

18 de noviembre de 2026. Exclusivamente DRY-RUN, sin repositorios de escritura,
JDBC, reservas de secuencias, macros, migraciones ni cambios del Excel original.
Se revisaron AGENTS.md, Git, H2A.4, entidades, DTO, CalculoFinanciero,
DemandadoService y el agregado financiero de CasoRepository. Se conservaron
los cambios locales. La decisión actual de reparto igualitario prevalece sobre
la instrucción anterior de no asumir saldos iguales; se aplica solo a históricos.

## Regla implementada

Cada componente aceptado se convierte a centavos con BigDecimal y BigInteger,
sin pasar por double. Se divide entre integrantes confirmados y los centavos
restantes se asignan a los primeros en el orden textual de origen. Se rechazan
orígenes/órdenes duplicados y cantidades sin integrantes. La suma de cuotas
es exactamente el componente normalizado del caso, incluso con cero o importes
menores que la cantidad de personas. Ninguna cuota tiene fracciones de centavo.
Los negativos no se admiten porque el modelo vigente los rechaza.

Se conserva la diferencia exacta frente a la cuota ideal mediante
`rounding_numerator / denominator`, donde
`rounding_numerator = cuota * cantidad_integrantes - componente_del_caso`.
Así no se aproxima una división periódica, como 1/3. La suma de esas diferencias
es cero para cada componente. El orden es el mismo para todos los componentes;
no depende del ID futuro de PostgreSQL, de nombres ordenados alfabéticamente
ni del orden de una colección recibida.

Confirmación adicional del usuario durante esta entrega: las comas y «y»
separan integrantes; las celdas literales sin esos separadores contienen uno.
La regla reconoce nombres literales, conserva sus textos y genera claves de
procedencia por expediente y ordinal, no IDs de PostgreSQL. Una lista incompleta,
vacía, duplicada o con otros separadores queda en revisión. No se usan nombres
para asociar fichas y casos ni para fusionar personas entre expedientes.

Para la celda de demandados con fórmula se admite únicamente una referencia
simple a una celda literal de una ficha que H2A.3 ya haya vinculado al mismo
caso. No se utiliza el resultado guardado, no se evalúan funciones ni se siguen
referencias externas, cadenas de fórmulas o macros. Si falla esa comprobación,
la cantidad real permanece desconocida, no cero.

## Componentes y derivados

| Dato del Excel | Tratamiento histórico |
|---|---|
| Capital y gastos administrativos | Se conservan originales; solo se aceptan los residuos de representación ya aprobados en H2A.3. |
| Mora | Normalización aprobada HALF_UP a dos decimales de H2A.2, con original y diferencia. |
| Gastos de cobranza y edictos | Solo valores explícitos válidos; ausencia nunca equivale a cero. |
| Costas literales | Valor explícito del expediente, sin repetir mínimos por persona. |
| Costas calculadas en el libro | Se reconoce exclusivamente la expresión local conocida del 10%, con saldo/fórmula y cachés coherentes; se reconstruye una vez sobre componentes del caso y luego se reparte. No se usa un evaluador Excel. |
| Saldo según sistema | Derivado: capital + administrativos + mora. Las cuotas se suman para proponer el saldo individual. No se añade otra vez como componente. |
| Total a cobrar | Derivado de los seis componentes; solo se propone individualmente si todos están presentes y son válidos. Nunca se suma al saldo como otro componente. |
| Monto en demanda | Referencia original independiente, con reparto contable separado cuando admite dos decimales. No se agrega a los seis componentes ni se altera para compensar diferencias. |

El helper de gastos permite probar porcentaje/mínimo aplicados una sola vez al
caso, pero el lector no inventa un mínimo para este libro: verifica su expresión
conocida del 10%. Las operaciones financieras habituales del Portal, incluida
la política de costas iniciales 500, no se modificaron.

Los importes originales numéricos y las cachés se conservan como procedencia,
también cuando se rechazan. Las cachés están identificadas como diagnóstico y
no como valores autorizados de importación. Las cuotas propuestas son una
distribución contable: **no limitan la responsabilidad solidaria de cada integrante**.
El plan conserva el alcance SOLIDARY_CASE, el monto original en demanda y el
total original del expediente. No crea una nueva obligación por cada cuota.

## Simulación del original

SHA-256 del libro: `58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Se verificó de nuevo al terminar. Catálogo/inventario de entrada:
`docs/historico-sucursales-registradas/`; es una instantánea, no una reserva actual.

| Resultado | Cantidad |
|---|---:|
| Expedientes reconocidos | 41 |
| Listos / en revisión / estado CASO bloqueado | 0 / 41 / 0 |
| Expedientes con composición confirmada | 40 |
| Demandados identificados por expediente | 51 |
| Saldos base individuales propuestos | 51 |
| Totales individuales completos propuestos | 0 |
| Cuotas de componentes financieros propuestas | 254 |
| Cuotas separadas de monto en demanda de referencia | 50 |
| Fichas vinculadas / pendientes | 36 / 13 |
| Actuaciones asociadas al caso / pendientes / omitidas | 250 / 125 / 1 |
| IDs numéricos asignados o escrituras en PostgreSQL | 0 |

Hay 31 expedientes con un demandado, ocho con dos y uno con cuatro: 51
participaciones, no una afirmación de 51 personas distintas en toda la institución.
En la fila 19 del resumen la fórmula de demandados no apunta a una ficha con
asociación verificable al caso: su cantidad continúa desconocida y no se
distribuye ningún componente de ese expediente.

Los 51 saldos base se obtienen de capital, administrativos y mora. No son totales
completos: **edictos está ausente en las 41 filas**, por lo que los 41 expedientes
permanecen en revisión. El contador anterior `calculableIndividualBalances=0`
exige las seis bases para un resultado completo; `proposedIndividualSaldos=51`
es el nuevo contador de saldos base. No se deben interpretar como contradictorios.

Incidencias financieras concretas, además de edictos:

- Filas 6, 23, 24 y 30: conservan la revisión manual de los cuatro totales
  discrepantes identificados anteriormente. Ninguna distribución los aprueba.
- Fila 31, columna P: la fórmula local del 10% está reconocida y el saldo guardado
  es coherente, pero la caché de costas contradice el cálculo de sus componentes
  a centavos. Las costas de esa fila no se aceptaron ni distribuyeron. Causa
  `CASE_EXPENSE_CACHE_CONTRADICTS_COMPONENTS`; requiere revisión adicional a los
  cuatro totales anteriores, no se corrige el Excel ni se elige uno de los valores.
- Fila 29, columna J: el monto en demanda tiene 13 decimales significativos.
  No se extiende a este campo el permiso de normalizar mora o residuos de
  capital/administrativos. Se conserva el original y no se reparte esa referencia.

También siguen pendientes catálogos, estados, 36 fechas históricas almacenadas
como fórmulas, autores históricos desconocidos, las 13 fichas sin correspondencia
y las incidencias heredadas de identidad/fechas/descripciones. Un caso con
estado REVIEW puede contener incidencias bloqueantes de detalle; el conteo de
CASO/BLOCKED no es autorización para importarlo.

Se mantienen las 35 conversiones de mora, su diferencia acumulada
-0.004728629998961 y las siete correcciones de representación de H2A.3. El
redondeo del reparto redistribuye centavos, no cambia esos totales normalizados.

## Revisión del servicio de creación y adaptación pendiente

DemandadoService.crear siempre recalcula; montoDemanda es READ_ONLY y se sustituye
por el total calculado, origenDatos pasa a MANUAL y las ausencias pueden introducir
ceros o costas 500. Con seis bases explícitas válidas, la sobrecarga de seis
argumentos de CalculoFinanciero conserva costas y suma sin mínimos/porcentajes
adicionales. H2A.5 no llama al servicio de creación.

Antes de cualquier persistencia, preparar una vía exclusiva de migración que:

1. Exija las seis cuotas explícitas y una composición de integrantes revisada,
   valide su suma contra cada componente del caso y no introduzca valores por defecto.
2. Reciba costos derivados ya calculados una vez al caso; reutilice únicamente
   la suma/validación existente para cada persona.
3. Conserve en la procedencia del caso/lote el monto reclamado y total originales,
   sus referencias, normalizaciones y la responsabilidad solidaria, separados
   del montoDemanda derivado del modelo habitual. No reutilice el DTO READ_ONLY
   para intentar guardar silenciosamente el monto reclamado del Excel.
4. Mantenga origen HISTORICO, actor autenticado, claves de origen de caso/miembro,
   versión de reglas, ledger idempotente y auditoría en la misma transacción.
5. Rechace fichas, totales o componentes sin resolver y no asuma que el agregado
   SQL con COALESCE constituye confirmación de importes ausentes.

CasoRepository obtiene totalACobrar sumando los componentes de demandados;
no hay un campo independiente actual de monto original/solidaridad histórica
en Caso. La procedencia se conserva ahora en el plan; su almacenamiento definitivo
requiere revisar el contrato/ledger propuesto antes de cualquier cambio de
esquema. No se implementó esa escritura, no se cambió el servicio normal y
no se inició H2B.

## Pruebas y evidencias

Selección ejecutada desde backend con Maven 3.10.0 instalado, offline y el
repositorio Maven local:

```text
mvn -o -Dmaven.repo.local=C:\Users\Practicante2026\.m2\repository -Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests verify
```

Las 21 pruebas nuevas cubren uno/dos/tres o más integrantes, divisiones exactas,
restos, cero, negativos rechazados, precisión/rango, orden estable, integrantes
ausentes/duplicados, porcentaje/mínimo al caso, conservación de total, fórmulas
restringidas, caché contradictoria, monto de referencia sin doble suma,
discrepancias aunque mora no cambie, procedencia y ejecuciones repetidas.
La selección incluye la regresión H1–H2A.4, actuaciones, demandados, cálculo
habitual y EnEjecucion. Log final: `target/h2a5-final-verify.log`.
Resultado final ejecutado: **167 pruebas, 0 fallos, 0 errores, 0 omitidas;
BUILD SUCCESS**. HistoricalDistributionTests contiene las 21 pruebas nuevas.
No se ejecutaron suite global, frontend ni pruebas de persistencia de datos reales;
los fallos globales anteriores no se declaran resueltos.

Informe definitivo: `docs/historico-h2a.5/resultado-final/`:

- `resumen.txt`, `previsualizacion.csv` y `manifiesto.csv`.
- `distribucion-financiera.csv`: composición y cada cuota con referencia técnica,
  componente, estado y diferencia exacta de reparto. Los importes se publican
  como huellas; los nombres no se exportan.
- `factibilidad-individual.csv`, `normalizacion-financiera.csv`,
  `actuaciones-por-caso.csv` y `h12-evidencia.csv`: diagnóstico por hoja/fila/origen.
- `auditoria-reparto.txt`: verificación independiente de los CSV privados,
  conservación, duplicados y magnitud de redondeo. Las carpetas anteriores
  resultado-original y resultado-validado son evidencias intermedias.

La procedencia completa está fuera del repositorio, en
`C:\Users\Practicante2026\Documents\FFDL-backups\historico-h2a5-20261118\procedencia-final.csv`
y su archivo hermano `procedencia-final.csv.distribucion.csv`. No contienen
nombres; sí importes originales/normalizados/cuotas, por lo que son privados.

El CLI conserva su uso de tres argumentos o cuatro con destino privado externo.
Siempre usar una salida nueva; CREATE_NEW impide sobrescribir evidencias. El
auditor independiente se ejecuta sobre el CSV privado de distribución y solo
imprime agregados. El libro se abre exclusivamente en lectura. La repetición
compara las huellas de los informes de distribución, previsualización, actuación,
normalización y factibilidad. La fecha de ejecución del manifiesto cambia.

La auditoría ejecutada confirmó 238 conjuntos caso/componente repartidos:
199 financieros y 39 del monto reclamado de referencia. Cero errores de
conservación de componentes, diferencias de reparto o saldos; cero cuotas
duplicadas. La diferencia neta introducida por el reparto es cero y la máxima
diferencia individual frente a la cuota ideal es 0.0075, también al excluir
las referencias de monto reclamado. Se entregaron 20 centavos sobrantes entre
las cuotas financieras conforme al orden estable. Los cinco informes comparados
resultaron idénticos por SHA-256 entre las dos ejecuciones finales; el original
conservó la huella indicada. No se atribuye esta prueba a importes no repartidos.

El ledger sigue sin desplegarse y el CLI no representa un actor autenticado
autorizado para importar. Repetición determinista no demuestra todavía
idempotencia persistida/concurrente en PostgreSQL. Cambiar integrantes u origen
invalida la huella del contenido; no se reutilizan aprobaciones previas.

## Archivos y reversión exclusiva

Nuevos:

- historico/dto/HistoricalDistributionReport.java.
- historico/service/HistoricalEqualDistribution.java, HistoricalPartyReader.java
  y HistoricalDistributionPlanner.java.
- HistoricalDistributionTests.java.
- tools/HistoricalDistributionAudit.java.
- Este informe y docs/historico-h2a.5/.

Modificados: HistoricalBatchPlanner.java (H2A.5-1, integración y causas),
HistoricalBatchReport.java (distribution, preservando constructores anteriores)
y tools/HistoricalH2aPreview.java (CSV de reparto, exportación privada y contadores).
No se modificaron dependencias, entidades, esquema, frontend ni EnEjecucion.

Para desactivar, conservar historical.migration.enabled=false,
historical.migration.dry-run=true, historical.migration.h2a.enabled=false y
historical.migration.h2a.writes-enabled=false; no se habilitaron escrituras.

Para revertir solo H2A.5: revisar cambios posteriores y retirar puntualmente la
integración de distribution y normalización de estados de sus campos en el
planificador; volver a H2A.4-1 y a sus causas previas; retirar el componente y
constructor nuevo del reporte y sus líneas de exportación del CLI. Retirar los
archivos nuevos de H2A.5 que ya no se utilicen y conservar evidencias según
custodia. Mantener íntegros H1–H2A.4 y todos los cambios locales ajenos; no usar
reset/stash ni restaurar archivos completos. No se necesita SQL inverso ni
restauración del Excel, porque no se modificaron. Regenerar los planes después
de cualquier reversión de la versión de reglas.

Siguiente paso recomendado: revisar edictos, la composición de la fila 19,
el monto reclamado de la fila 29, las costas de la fila 31 y los cuatro totales;
aprobar después el contrato específico de persistencia/procedencia solidaria.
Esta entrega no autoriza la importación real.
