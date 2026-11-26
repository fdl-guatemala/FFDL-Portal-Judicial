# Compatibilidad de EnEjecucion-Ejemplo.xlsx — Entrega 1

Validación del 17 de noviembre de 2026. Archivo localizado en Downloads, abierto
exclusivamente para lectura. No se inició Spring Boot, PostgreSQL, el scanner ni
migraciones; se invocó directamente el lector actual, sin persistencia.

SHA-256 antes y después, idéntico:
`1ABAE2D1390868DD82967C1B48E5D21F6D71CA617D22C31BF4021B9DAAA254B3`.

## Resultado real

| Concepto | Resultado |
|---|---:|
| Hojas | 1 |
| Encabezados conocidos reconocidos | 20 de 20 |
| Filas de datos leídas | 1.527 |
| Indicador V observado | 59 |
| Indicador F observado | 1.468 |
| Indicadores desconocidos | 0 |
| Filas inválidas según el lector actual | 1.527 |
| Elegibles según el lector actual | 0 |
| Excluidas válidas según el lector actual | 0 |
| Advertencias de importes ausentes | 10.689 |

El archivo tiene estructura compatible y no está corrupto. Reconocer sus columnas
no equivale a aceptar las filas. Las 59 filas V son candidatas según el indicador,
pero ninguna supera hoy todas las validaciones. Las categorías del reporte actual
son excluyentes: una fila F con errores cuenta como inválida, no como excluida válida.

No hay duplicados entre los identificadores no vacíos disponibles. Esto no demuestra
unicidad en el legacy: `cod_opera` no tiene valores y solo existen cuatro `codcre_mig`.

## Tipos observados y propuesta de obligatoriedad

Esta propuesta distingue el diagnóstico DRY-RUN de una futura importación. No cambia
el contrato del código. Una muestra no permite determinar por sí sola las reglas
de negocio ni justificar una clave canónica.

| Columna | Datos observados | Recomendación para DRY-RUN y motivo |
|---|---|---|
| cod_regist | 1.527 vacíos | Opcional: no interviene en el filtro; no asumir que identifica el crédito |
| des_regist | 1.527 vacíos | Opcional: descripción complementaria |
| des_client | 1.527 vacíos | Opcional: no se necesita identidad personal para el diagnóstico |
| cod_opera | 1.527 vacíos; tipo no determinable | Identificación condicional; no exigirlo junto con codcre_mig sin confirmar el contrato |
| des_tipgar | 1.527 vacíos | Opcional: descripción, sin mapeo judicial en esta entrega |
| mon_aproba | 1.527 vacíos; tipo no determinable | Opcional para análisis; advertir ausencia, nunca convertir a cero |
| cap_vencid | 1.527 vacíos; tipo no determinable | Opcional para análisis; advertir ausencia, nunca derivar de otros campos |
| cap_mora | 1.527 vacíos; tipo no determinable | Opcional para análisis; conservar ausencia |
| int_mora | 1.527 vacíos; tipo no determinable | Opcional para análisis; conservar ausencia |
| mor_actual | 1.527 vacíos; tipo no determinable | Opcional para análisis; no deducir su relación con int_mora |
| total_mora | 1.527 vacíos; tipo no determinable | Opcional para análisis; no recalcular ni sustituir |
| dmor_actua | 1.527 vacíos; tipo no determinable | Opcional; semántica pendiente, no declararlo importe por su nombre |
| des_fondo | 1.527 vacíos | Opcional: descripción complementaria |
| monto_cuot | 1.527 vacíos; tipo no determinable | Opcional para análisis; conservar ausencia |
| diapag_cuo | 1.527 vacíos; tipo no determinable | Opcional; tipo y significado pendientes |
| fch_ultpag | 1.386 fechas Excel numéricas y 141 textos marcadores de ausencia | Opcional: la ausencia está representada en la propia muestra |
| en_ejecuc | 1.527 textos V/F | Obligatoria: imprescindible para aplicar la regla de elegibilidad |
| codcre_mig | 4 textos de 13 caracteres; 1.523 vacíos | Identificación condicional; la muestra no respalda exigirlo siempre |
| fch_evento | 703 fechas Excel numéricas y 824 textos marcadores de ausencia | Opcional: no todos los registros tienen evento |
| det_evento | 703 textos y 824 vacíos | Opcional: dato asociado a evento, sin inventar una obligatoriedad cruzada |

En columnas opcionales, ausencia del encabezado debería advertirse y registrarse
como tal, diferenciándola de una celda vacía. Cuando estén presentes, se deben
validar sus valores. Solo `en_ejecuc` es inequívocamente obligatorio para clasificar.
Para considerar una fila identificable se necesita al menos un identificador válido;
la elección de clave o alternativa entre códigos requiere confirmar el diccionario
legacy. No se recomienda aceptar como importables las filas sin identificación.

## Incompatibilidades encontradas

1. **Ambos identificadores obligatorios.** Produce 1.527 errores por `cod_opera`
   vacío y 1.523 por `codcre_mig` vacío. No hay evidencia para exigir simultáneamente
   ambos. Tampoco para equipararlos o inventar un identificador a partir de la fila.
2. **Marcadores de fecha vacía tratados como fechas inválidas.** Los textos de
   ambas columnas contienen únicamente separadores/espacios o ceros de marcador,
   no una fecha ISO. Generan 141 errores en `fch_ultpag` y 824 en `fch_evento`.
   Las fechas numéricas tienen formato `m/d/yy`, calendario 1900, sin fracción
   horaria; el lector las interpreta sin errores. No es necesario cambiar su
   interpretación numérica ni inferir formatos regionales del texto.
3. **Rechazo absoluto de códigos numéricos en el código actual.** No se observa
   en esta muestra porque no hay identificadores numéricos. Es una restricción
   potencialmente excesiva, no una incompatibilidad demostrada por el archivo.
4. **Las 20 columnas exigidas como encabezados.** No falla aquí: están todas.
   Esa exigencia mezcla reconocimiento del formato con datos necesarios para
   clasificar. Conviene separar mínimos estructurales y columnas complementarias.

Los siete campos monetarios vacíos generan 1.527 advertencias cada uno. Esto es
ausencia de información, no importe inválido, ni prueba de que exista saldo cero.
No se puede confirmar si el archivo fue anonimizado ni recuperar los valores ausentes.

## Correcciones mínimas recomendadas, aún no aplicadas

- Separar clasificación V/F de validez completa e informar ambos conteos, conservando
  explícitos los errores. No presentar las 59 V como registros aptos para importar.
- Separar encabezados obligatorios de opcionales según la propuesta anterior.
  Mantener los bloqueos de identificadores faltantes para cualquier futura escritura;
  revisar con el responsable del legacy cuál código identifica realmente el crédito.
- Reconocer mediante una lista explícita los marcadores de fecha ausente del exportador,
  tras confirmar su representación exacta. Convertirlos a ausencia y advertencia,
  no a cero ni a una fecha inventada. Mantener error para cualquier otro texto inválido.
- Permitir identificadores numéricos enteros cuando puedan normalizarse de forma exacta.
  Usar el valor decimal original OOXML y `toBigIntegerExact().toString()`; comprobar
  integridad, signo permitido por el contrato, formato con ceros iniciales y longitud.
  No usar cast a long, redondeo ni formato visual dependiente del idioma.
  Los textos identificadores deben conservar sus ceros iniciales.
  Valores de más de 15 dígitos requieren revisión/reexportación como texto: comparar
  contra el XML solo demuestra conservar lo almacenado, no recuperar precisión que
  Excel ya pudiera haber perdido antes de generar el archivo.
- Conservar la distinción entre ausencia y cero y los importes independientes.

## Validaciones ejecutadas y límites

Se compiló un analizador temporal en `backend/target/legacy-review/` y se ejecutó
con Java 25 y las dependencias POI del artefacto local. Se compilaron directamente
las fuentes actuales de `LegacyReport`, `LegacyExcelReader` y `LegacyValidator`.
El análisis de tipos fue independiente del resultado del validador, para no ocultar
las filas V/F que este descarta. Solo se emitieron estadísticas sin datos personales.

También se ejecutaron dos comprobaciones sintéticas con aserciones:

- **Cero frente a ausencia: pasó.** XLSX de dos filas: siete ceros numéricos en una
  y siete celdas monetarias ausentes en la otra. El lector emitió exactamente siete
  advertencias `AMOUNT_MISSING`, todas por ausencia; ambas filas fueron válidas.
- **Normalización numérica: pasó para dos casos sintéticos**, cero y un entero de
  15 dígitos. La conversión decimal a texto preservó esos valores. Esta comprobación
  no cambia el lector actual, que sigue rechazando identificadores numéricos, ni
  prueba todos los tamaños/formularios ni los códigos del sistema real.

No se ejecutó JUnit/Maven nuevamente en esta validación ni la suite global. No hubo
conexión a PostgreSQL, cambios en frontend, edición del original, migraciones,
commits o despliegues. El único archivo nuevo de entrega es este informe; el
analizador y su salida agregada permanecen en `target/`, fuera del código productivo.
No se implementó Entrega 2 ni se aplicaron las correcciones recomendadas.

Siguiente paso: revisar estas incompatibilidades y obtener una muestra anonimizada
que conserve identificadores representativos y tipos monetarios, junto con el
diccionario de exportación, antes de modificar el contrato del lector.
