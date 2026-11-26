# H2A.2 — normalización histórica de mora, exclusivamente DRY-RUN

Decisión aprobada e implementada el 17 de noviembre de 2026:
`original.setScale(2, RoundingMode.HALF_UP)` solo para la mora del importador
histórico. No se alteraron CalculoFinanciero, DemandadoService, EnEjecucion,
frontend, saldos persistidos, Excel o migraciones. No se inició H2B.

## Implementación y procedencia

`HistoricalMoraNormalizer` toma los números directamente del literal OOXML y
construye BigDecimal desde texto, sin convertir el importe a double. Conserva
literal original, BigDecimal original, normalizado y delta = normalizado - original.
Los textos numéricos simples siguen la convención de un separador decimal punto
o coma; no se admiten separadores de miles combinados, fórmulas o texto arbitrario.

Se registra también sourceId, snapshot del libro en el reporte, hoja, fila, columna,
estado y causa. La ausencia conserva null; cero se normaliza a 0.00. No se sustituyen
datos inválidos por cero. La operación matemática admite positivos y negativos,
incluidos medios centavos; la validación de importación **conserva la prohibición
previa de importes negativos y el límite NUMERIC(12,2)**. Un negativo pequeño que
redondea a cero sigue rechazado según su original. No se autoriza una nueva clase
de saldos por aprobar el redondeo.

El planificador usa el normalizado para la huella del candidato de mora y retira
solo su incompatibilidad de escala. El saldo sigue pendiente de identidad y
propiedad individual; no se reparte un importe entre demandados ni se crean entidades.
Las otras validaciones financieras permanecen iguales. El monto reclamado no se
reescribe y los totales/costas calculados por diagnóstico no se convierten en payload.

`HistoricalFinancialReport` conserva decisiones inmutables de mora y comprobación
de totales. toString oculta sus valores. La exportación compartible muestra
referencias, estados, huellas y deltas; la exportación completa con importes se
reserva a un destino privado explícito fuera del repositorio. No se imprimen
importes originales, nombres o números judiciales en stdout.

La versión del lote cambia de H2A.1-1 a **H2A.2-1**. Se conservan las claves estables
de origen, pero la huella de contenido de casos/conjuntos de demandados incluye la
política actual: un recibo anterior de otra política no se acepta como equivalente
silenciosamente. Los reintentos idénticos conservan lote/huellas y no duplican
decisiones; con un ledger coincidente se clasifican ALREADY_IMPORTED. La idempotencia
persistente futura sigue necesitando el ledger y transacciones propuestos en H2A;
no se desplegó ningún ledger ni se efectuaron INSERT/UPDATE.

## Totales: revisión, nunca compensación

`HistoricalMoraTotalReview` solo reconoce las tres expresiones observadas:
saldo = capital + administrativos + mora; costas = (saldo + cobranza) * 0.1;
total = SUM del rango saldo/cobranza/costas/edictos. Verifica los encabezados y
referencias reales de la fila, sin depender de posiciones fijas ni usar un evaluador
general. Admite las sumas explícitas equivalentes reconocidas; otras expresiones,
encabezados duplicados, componentes/cachés ausentes o contradicciones requieren revisión.

Se compara aritmética BigDecimal y cachés a dos decimales para el diagnóstico;
no hay conversiones double/BigDecimal en esta comprobación nueva. No se afirma
vigencia financiera por coincidir una caché. Los edictos realmente vacíos se omiten
solo al interpretar la suma diagnóstica del libro; permanecen ausentes como campo
financiero. No se normaliza capital, administrativos, cobranza, costas o edictos.

Si el total visible candidato cambia, se agrega
`MORA_DEPENDENT_TOTAL_CHANGED_MANUAL_REVIEW`. Los originales de monto reclamado,
costas y total siguen intactos. Si no es posible verificar la cadena, se agrega
una causa de revisión específica; no se presupone que el impacto sea cero.

## Resultado sobre el original

Archivo original leído desde Descargas, SHA-256 conservado:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Se reutilizaron catálogo e inventario H1.2 existentes, sin conexión a PostgreSQL;
el inventario es referencia capturada, no reserva actual para confirmar importaciones.

| Resultado | Cantidad |
|---|---:|
| Expedientes / fichas vinculadas / pendientes | 41 / 36 / 13 |
| Moras normalizadas en la vista | 41 |
| Moras cuyo valor cambia / equivalentes a dos decimales | 35 / 6 |
| Casos BLOCKED, antes / después | 35 / 7 |
| Casos que pierden el bloqueo de precisión | 28 |
| Casos REVIEW, después | 34 |
| Casos READY | 0 |
| Totales con revisión manual / no verificables | 4 / 0 |
| Actuaciones válidas H1.2 / pendientes / omitidas | 250 / 125 / 1 |
| Escrituras PostgreSQL / modificaciones Excel | 0 / 0 |

La diferencia acumulada de mora aceptada es **-0.004728629998961**.
Las 35 diferencias individuales están en el reporte compartible; los originales
y normalizados completos se preservan en el CSV privado.

Las 7 incidencias restantes de precisión corresponden a capital (3) y gastos
administrativos (4), en 7 expedientes distintos. No se eliminaron ni redondearon.
Los otros pendientes de H2A —identidad y saldos individuales, catálogos, booleanos,
política de estado, autoría/alcance, etc.— permanecen. Perder BLOCKED por escala
no significa estar aprobado para importar.

Los mismos cuatro sourceId identificados en la estabilización anterior se
redetectaron, sin codificarlos como excepciones en el programa:

| Hoja | Fila del resumen | Estado actual |
|---|---|---|
| 1 | 6 | REVIEW |
| 1 | 23 | REVIEW |
| 1 | 24 | REVIEW |
| 1 | 30 | REVIEW |

Son tres diferencias visibles de +0.01 y una de -0.01 en el escenario de totales
dependientes, neto +0.02. Estos candidatos solo explican la revisión pendiente;
**no se actualizó el total reclamado ni se aplicó compensación**.

Informes:

- [Resumen de ejecución](docs/historico-h2a.2/resultado-original/resumen.txt).
- [Normalización, deltas y totales por origen](docs/historico-h2a.2/resultado-original/normalizacion-financiera.csv).
- [Cambios de clasificación por expediente](docs/historico-h2a.2/resultado-original/comparacion-por-expediente.csv).
- [Previsualización completa y bloqueos restantes](docs/historico-h2a.2/resultado-original/previsualizacion.csv).
- [Manifiesto del lote](docs/historico-h2a.2/resultado-original/manifiesto.csv).

Procedencia privada completa, 41 moras y sus comprobaciones de total:
`C:\Users\Practicante2026\Documents\FFDL-backups\webjudicial-h2a1-20261117\h2a2-procedencia-financiera.csv`.
Contiene original_raw, original_amount, normalized_mora y difference; los totales
están marcados TOTAL_DIAGNOSTIC. No copiarlo al repositorio o a logs públicos.
Las referencias compartibles son seudónimas, no anonimización irreversible.

## Ejecución repetida y pruebas

Se ejecutó dos veces el mismo original. Previsualización, normalización financiera
y evidencia H1.2 tienen hashes idénticos entre ejecuciones, con el mismo batchId.
Solo cambia la fecha de planificación del manifiesto. Cada ejecución contiene una
decisión de mora por origen; los archivos se crean nuevos, no se agregan filas a
un reporte anterior. No existe una importación real con la que generar duplicados.

Comando final Maven 3.10.0/Java 25, sin iniciar Spring Boot completo ni conectarse
a PostgreSQL:

```text
mvn -o -Dtest=Historical*Tests,CorrelativoProposalTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests verify
```

**123 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS.** Son 74 históricas,
incluidas 20 nuevas de H2A.2, más regresiones de cálculos habituales, servicio de
demandados y las 21 existentes de EnEjecucion. No se modificó ese importador.

Las nuevas pruebas cubren positivos/negativos, más de dos decimales, valores ya
exactos, medio centavo positivo/negativo, ausencia/cero, signo/rango originales,
procedencia, privacidad, totales con mora/costas, totales sin cambio, fórmulas no
reconocidas, cachés contradictorias y repetición con recibos de origen. Se verifica
que el monto de demanda y el total original no se sobrescriben. También se
ejecutó la comparación de planes: 28 transiciones, 7 bloqueados y 4 revisiones.

Log final: backend/target/h2a2-final-verify.log. No se ejecutaron en esta entrega
la suite global, pruebas de frontend ni de persistencia/concurrencia real. No se
afirma que los fallos globales previos hayan sido corregidos.

## Configuración y reproducción

Se conservan `historical.migration.enabled=false`,
`historical.migration.h2a.enabled=false`, dry-run=true y writes-enabled=false.
La configuración existente sigue rechazando habilitar escrituras. La aprobación
financiera no activa automáticamente la lectura ni una importación real.

`tools/HistoricalH2aPreview.java` conserva sus tres argumentos existentes y añade
un cuarto opcional para la procedencia privada. Comprueba que el destino privado
real esté fuera del repositorio y que no exista; usa CREATE_NEW.
Con backend compilado y classpath Maven/POI preparado, desde backend:

```powershell
javac -cp 'target/classes;target/legacy-review/lib/*' -d target/legacy-review tools/HistoricalH2aPreview.java
java -cp 'target/legacy-review;target/classes;target/legacy-review/lib/*' HistoricalH2aPreview `
  'C:\Users\Practicante2026\Downloads\Reporte de procesos judiciales.xlsm' `
  docs/historico-sucursales-registradas CARPETA_NUEVA_DE_INFORMES RUTA_PRIVADA_EXTERNA_CSV
```

Sin cuarto argumento los valores completos permanecen en la vista de memoria;
los reportes compartibles contienen huellas/deltas. No introducir datos reales
en pruebas o rutas del repositorio. El classpath local de target puede sustituirse
por uno Maven equivalente; no se agregó ninguna dependencia.

## Archivos y reversión exclusiva

Nuevos Java: dto/HistoricalFinancialReport.java;
service/HistoricalMoraNormalizer.java; service/HistoricalMoraTotalReview.java;
test HistoricalMoraNormalizationTests.java, dentro del módulo historico.
Modificados: HistoricalBatchPlanner.java, HistoricalBatchReport.java y
tools/HistoricalH2aPreview.java. Nuevos: este documento, el script documental
docs/historico-h2a.2/Comparar-Planes.ps1 y los informes de esa carpeta.

Para desactivar, mantener los flags del módulo en false. Para revertir solo H2A.2,
retirar esos tres Java nuevos y la prueba, y restaurar puntualmente los cambios
de mora, DTO de reporte, versión/huellas y CLI a H2A.1, revisando cambios posteriores.
No restaurar todos los archivos del módulo o del proyecto: conservan trabajo local
previo. No usar reset/stash ni retirar la fecha opcional o migración 007.
Descartar los planes H2A.2 y regenerar con la regla que corresponda; no reinterpretar
recibos de otra versión como equivalentes. No restaurar PostgreSQL ni el Excel:
H2A.2 no los modificó. Conservar la evidencia privada según la política de custodia.

Riesgos/pendientes: resolver manualmente los cuatro totales, la precisión restante
de capital/administrativos, los vínculos/identidades y la compatibilidad del servicio
habitual que recalcula al crear demandados. La cadena diagnóstica 10% solo describe
el libro reconocido; no constituye una regla institucional nueva ni autoriza su
persistencia. No avanzar a H2B ni escrituras con base en estos resultados.
