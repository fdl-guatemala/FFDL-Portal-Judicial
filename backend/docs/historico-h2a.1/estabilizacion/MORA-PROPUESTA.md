# Mora histórica: impacto comparativo y propuesta pendiente de aprobación

Análisis DRY-RUN de 35 valores NUMERIC directos, en 35 expedientes distintos.
No modifica importes, Excel, PostgreSQL, cálculos de la aplicación ni importadores.
No ejecuta macros o FormulaEvaluator. Se conservó el SHA-256 del original:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.

## Diferencias de mora

BigDecimal a partir del literal OOXML, sin pasar por double para los importes.
Solo para comparar: candidato HALF_UP a dos decimales; delta = candidato - original.
El signo positivo aumenta el candidato, el negativo lo reduce. Unidades monetarias
del libro; no se presupone una moneda a partir de su procedencia.

| Medida | Resultado exacto |
|---|---:|
| Incidencias / expedientes afectados | 35 / 35 |
| Aumentos / disminuciones | 16 / 19 |
| Máxima diferencia individual absoluta | 0.004971 |
| Diferencia acumulada con signo | -0.004728629998961 |
| Suma de diferencias absolutas | 0.076986370000539 |
| SUM(moras candidatas) − redondeo(SUM(moras originales)) | 0.00 |

La diferencia neta pequeña no significa que todas las diferencias individuales
sean cero, ni que otras fórmulas o redondeos sean equivalentes. No confundir la
suma absoluta con el cambio neto ni interpretar estos residuos como deuda aprobada.

Los 35 deltas y coordenadas/sourceId están en
[mora-por-incidencia.csv](mora/mora-por-incidencia.csv).
El [resumen reproducible](mora/mora-resumen.txt) contiene todos los acumulados.
Los valores originales y los totales exactos solo se guardan en el archivo privado
externo `C:\Users\Practicante2026\Documents\FFDL-backups\webjudicial-h2a1-20261117\mora-impacto-estabilizacion-cadena-privado.csv`.
No contiene nombres o identificadores judiciales, pero sí importes reales: no
publicarlo ni copiarlo al repositorio. Las referencias compartibles son seudónimas.

## Correspondencia con el Excel

En los 35 expedientes se reconocieron exactamente estas expresiones del resumen,
incluidas sus fórmulas compartidas, resueltas por POI como texto, sin evaluarlas:

- Saldo N: `SUM(Kfila+Lfila+Mfila)`; capital + gastos administrativos + mora.
- Costas P: `SUM(Nfila:Ofila)*0.1`; saldo más cobranza, multiplicado por 0.1.
- Total R: `SUM(Nfila:Qfila)`; suma del rango saldo/cobranza/costas/edictos.

Se contrastaron las cachés almacenadas con la aritmética de esos operandos:
35/35 coincidencias de saldo, 35/35 de costas y 35/35 de total, dentro de 2 ULP
del valor binario de referencia. El umbral sirve para comparar representación,
no para aprobar diferencias financieras. La cadena reconstruida con BigDecimal
coincide también con los 35 totales cacheados al expresarlos a dos decimales.

Los 35 edictos Q están vacíos. En este contraste se omiten como hace SUM(rango),
sin convertirlos en importes financieros cero ni alterar la regla de datos ausentes
del importador. No aceptar fórmulas de otra estructura, externas o arbitrarias.
Los operandos cacheados no se recalcularon en Excel: su coherencia interna no
garantiza vigencia, autoría o validez contable/judicial. No se utilizó monto de
demanda J como sustituto del saldo N ni se inventó una relación adicional.

## Dos escenarios que necesitan decisiones distintas

**A. Cambiar solo mora y mantener las costas almacenadas.** Propagar únicamente
el delta a saldo/total, manteniendo los demás operandos cacheados:
2 totales visibles podrían cambiar: hoja 1 fila 23 en +0.01 y fila 30 en -0.01.
Efecto visible acumulado: 0.00. Este escenario deliberadamente no sigue la
dependencia de P respecto de N; no presentarlo como un recálculo completo del libro.

**B. Seguir toda la cadena aritmética explícita del libro.** Reconstruir únicamente
las tres expresiones reconocidas con los componentes originales exactos y, después,
sustituir mora por el candidato. No es una evaluación general de fórmulas ni una
regla implementada en el sistema. Al depender costas del saldo, el delta exacto
del total es 1.1 veces el delta de mora:

| Medida del total, escenario B | Resultado |
|---|---:|
| Expedientes comparables | 35 |
| Diferencia acumulada exacta con signo | -0.0052014929988571 |
| Suma de diferencias absolutas exactas | 0.0846850070005929 |
| Máxima diferencia individual absoluta exacta | 0.0054681 |
| Totales visibles que cambian | 4 |
| Aumentos / disminuciones visibles | 3 de +0.01 / 1 de -0.01 |
| Cambio visible neto | +0.02 |

El neto exacto negativo y el neto visible positivo son compatibles: cada total se
redondea individualmente y algunos cruzan un umbral de centavo. No redondear solo
un agregado para decidir el tratamiento de expedientes individuales.

## Propuesta concreta para revisión, sin implementación

1. Mantener los originales de mora, costas y totales como evidencia inmutable de
   origen. Mantener en revisión los 35 expedientes por precisión, además de sus
   otros pendientes; no sustituirlos por el candidato del diagnóstico.
2. Si se decide usar dos decimales en destino, proponer **HALF_UP por importe
   individual**, con trazabilidad del original, candidato, delta, versión de regla
   y responsable. La aprobación debe ser explícita. HALF_EVEN coincidía en esta
   muestra, pero la elección debe cubrir también futuros empates.
3. Aprobar por separado qué prevalece: importes históricos de costas/totales o su
   recomposición. Recomiendo conservar los históricos hasta que negocio confirme
   la autoridad de la fórmula observada y revise los cuatro totales con cambio
   visible del escenario B. La fórmula encontrada no se convierte automáticamente
   en regla institucional ni en permiso para alterar importes judiciales.
4. Resolver la compatibilidad con el servicio actual, que recalcula importes al
   crear demandados, antes de habilitar cualquier persistencia histórica. Esta
   propuesta no cambia ese servicio ni agrega columnas o migraciones.
5. Tras una aprobación futura, regenerar el plan y las validaciones con la versión
   aprobada y el inventario vigente; mantener los otros bloqueos de identidad,
   sucursal, alcance, autoría y catálogos. Ni siquiera una aprobación de precisión
   vuelve READY estos expedientes por sí sola.

Los 7 residuos de representación de capital/gastos continúan bajo la propuesta
previa, sin normalización aplicada. Resolver solo esos siete no desbloquea casos.

## Reproducción y reversión

Herramienta offline `backend/tools/HistoricalMoraImpact.java`: argumentos original,
CSV H2A previo, carpeta nueva de salida compartible y CSV privado fuera del repositorio.
Requiere classpath del backend/POI y comprueba 35 orígenes únicos, snapshot, tipo,
clasificación significativa, consistencia del acumulado y original inalterado.
No tiene conexiones PostgreSQL ni métodos de persistencia. CREATE_NEW protege
los archivos existentes; solo se reemplazaron nuestros informes provisionales.

Revertir el diagnóstico consiste en retirar únicamente la herramienta y sus
informes de esta estabilización, previa revisión de cambios posteriores. No hay
saldos, Excel o PostgreSQL que restaurar. No tocar respaldos o informes previos.
