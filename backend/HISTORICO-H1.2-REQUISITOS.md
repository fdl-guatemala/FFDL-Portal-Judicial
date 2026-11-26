# H1.2 — requisitos actualizados

Decisiones funcionales del 17 de noviembre de 2026. Este documento especifica
H1.2; no implementa sus algoritmos ni habilita escrituras. Conserva los resultados
y pendientes de H1/H1.1, incluida la validación del original.

## Alcance y restricciones

H1.2 será exclusivamente DRY-RUN, desactivado por defecto. No realizará escrituras
en PostgreSQL, cambios al frontend, macros, migraciones, commits, push ni despliegues.
No iniciará H2 ni modificará EnEjecucion. No alterará archivos Excel originales.
Los planes y la evidencia serán reversibles, locales y vinculados al snapshot.

Los requisitos de asignación definitiva y continuidad posterior se documentan
para la fase futura autorizada; **no se ejecutarán en H1.2**. No llamar desde un
DRY-RUN a métodos de asignación/configuración que actualicen contadores o auditoría.

## Correlativos históricos y propuestas

1. Conservar los correlativos históricos válidos: enteros positivos dentro del
   rango de `Caso.correlativo` (Integer), interpretados sin pérdida de precisión,
   sin formato de fecha u otra representación ambigua, y únicos dentro de su sucursal.
   No modificar correlativos ya existentes de un caso persistido.
2. La sucursal debe estar identificada de forma verificable. Sin sucursal resuelta
   no hay ámbito seguro para numerar: registrar pendiente y no generar propuesta.
3. Para correlativos vacíos o inválidos, proponer el **menor entero positivo
   disponible desde 1**, independientemente para cada sucursal. Una propuesta no
   es una asignación, un identificador histórico recuperado ni un ID de PostgreSQL.
4. Antes de proponer, reservar en memoria todos los correlativos históricos válidos
   del lote y todos los ocupados de la sucursal en el inventario de referencia.
   Luego reservar cada propuesta para que no se repita dentro del mismo plan.
   No asignar primero números que aparezcan en filas históricas válidas posteriores.
5. El inventario de ocupación debe tener origen, fecha/snapshot y alcance explícitos.
   Sin inventario de los casos existentes solo se puede declarar unicidad del lote;
   **no afirmar unicidad frente a PostgreSQL** ni que el plan ya es aplicable.
   H1.2 puede trabajar con un inventario de referencia de solo lectura suministrado
   explícitamente; esta actualización no consulta ni modifica la base.
6. Para reproducibilidad, ordenar las filas a proponer por su identificador estable
   de origen dentro de cada sucursal. Mantener el mismo resultado para la misma
   entrada, snapshot, inventario y orden definido; un cambio invalida el plan previo.
7. Un correlativo puede repetirse en sucursales distintas, nunca en la misma.
   Si dos filas reclaman el mismo correlativo histórico en la misma sucursal, o
   chocan con un caso existente cuya identidad no esté confirmada, registrar conflicto
   bloqueante. No elegir ganador, fusionar casos ni renumerar silenciosamente
   para ocultarlo. Resolver la identidad/duplicidad antes de aceptar ese grupo.
8. Si se agota el rango entero, registrar error bloqueante sin desbordamiento ni
   reutilización de números ocupados.
9. Mantener separados el valor histórico interpretado, el estado vacío/inválido,
   la causa y el número propuesto. No sustituir el dato original en memoria o en Excel.
10. **No usar correlativos generados para inferir asociaciones** entre fichas y
    expedientes, comprobar identidad ni resolver contradicciones. Primero conciliar
    con evidencia original; el número propuesto es solo una salida del plan.

Ejemplo sintético: sucursal A con ocupados `{1,3}` e históricos válidos `{2,7}`.
Dos filas sin correlativo reciben propuestas `{4,5}`. Otra sucursal con `{1}`
puede proponer `2` sin conflicto. Los valores válidos `2` y `7` se conservan.

## Continuidad y asignación definitiva futura

Tras una migración futura autorizada, los nuevos casos deben continuar en
**MAX(correlativo) + 1 de su propia sucursal**, considerando todos los casos
confirmados de ella. Esto es diferente de completar huecos históricos desde 1:
en el ejemplo anterior, el siguiente nuevo expediente sería `8`, no `6`.

La asignación definitiva debe ejecutarse dentro de una transacción y serializar
la numeración por sucursal, incluyendo migración y altas simultáneas. Revalidar
ocupación, conflictos e identidad al confirmar; un plan DRY-RUN puede caducar.
Conservar UNIQUE(sucursal_id, correlativo), bloqueo efectivo y rollback: una
consulta MAX seguida de INSERT sin sincronización no garantiza unicidad.
La actualización del contador, los casos y su auditoría crítica deberán confirmar
o revertirse juntos. Un conflicto no sobrescribe datos: invalida la confirmación
afectada y exige recalcular/revisar el plan.

Existe `CorrelativoService` con contador por sucursal, bloqueo y propagación
transaccional MANDATORY para asignar; su valor inicial configurable actualmente
parte de 350 + 1 por defecto. **No se cambió ese servicio.** La fase futura deberá
conciliar explícitamente su estado con MAX + 1 y las altas concurrentes; no suponer
que el contador inicial cumple la nueva continuidad ni reducirlo durante operaciones
en curso. No introducir un segundo asignador que compita con el existente.

## Expediente almacenado como fórmula

Problema observado en el original: hoja 1, fila 19, columna de número de expediente.
H1.1 la rechazó sin evaluarla; eso dejó una ficha y cinco actuaciones adicionales
pendientes. H1.2 deberá investigarla, no asumir que el rechazo identifica el valor correcto.

1. Inspeccionar tipo de celda, expresión y referencias en memoria, con coordenadas
   y origen. No registrar expresión literal o valores reales en logs/informes
   compartidos. No ejecutar macros ni un evaluador general de fórmulas.
2. Aceptar para investigación automática únicamente referencias directas a una
   celda del mismo libro con sintaxis reconocida. Verificar hoja, coordenada, tipo,
   ausencia de contradicciones y significado del campo de destino.
3. No seguir enlaces externos, archivos, URLs, funciones, operaciones aritméticas,
   nombres definidos o referencias indirectas. Referencias encadenadas, circulares,
   destino vacío, error Excel o destino que también sea fórmula requieren revisión
   manual bajo este alcance conservador. No usar cachés como evidencia concluyente.
4. Un texto o número recuperable técnicamente es solo un candidato. Validar su
   identidad con evidencia independiente de la misma entidad y del mismo tipo de
   identificador, con sucursal/ámbito verificados; la propia referencia no debe
   usarse como prueba circular de identidad.
5. Conservar la distinción entre **número de expediente**, **número de proceso** y
   **correlativo físico**. Si el destino está etiquetado como proceso, no aceptarlo
   como expediente sin una regla explícita adicional. No utilizar números generados
   para validar la recuperación ni elegir un candidato por coincidencia de nombre.
6. Preservar representación textual y ceros iniciales cuando correspondan; rechazar
   conversiones numéricas que pierdan precisión o cuya semántica/formato sea ambiguo.
7. Sin certeza suficiente, emitir `REQUIERE_REVISION_MANUAL`, manteniendo el vínculo
   y actuaciones afectados pendientes. No inventar un expediente, convertir a cero
   ni relajar globalmente la validación de identificadores para aceptar esa fila.
8. No modificar el original. Todo valor candidato/confirmado para diagnóstico debe
   conservar evidencia, estado y origen separado del valor fuente y de las propuestas
   de correlativo. La inspección real y sus resultados quedan pendientes de implementar.

## Auditoría, trazabilidad, seguridad y reversión

Cada incidencia y propuesta debe incluir snapshot del libro, namespace estable,
hoja/fila/columna, identificador de origen, sucursal de referencia protegida,
tipo de campo, causa, versión de la regla, inventario utilizado y estado
(`CONSERVADO`, `PROPUESTO`, `CONFLICTO`, `REQUIERE_REVISION_MANUAL`). No crear
identidades o sucursales a partir de nombres sin correspondencia verificada.

Los informes compartidos solo incluirán hashes, coordenadas, estados y causas,
sin nombres, números judiciales, fórmulas o valores financieros reales. Los valores
sensibles necesarios para revisión solo permanecen en memoria bajo acceso autorizado.
Conservar la evidencia histórica; no sustituir datos originales por propuestas.

En DRY-RUN, la trazabilidad se obtiene del reporte/plan local, sin escribir eventos
de auditoría a PostgreSQL ni duplicar la auditoría existente. Preparar la evidencia
que necesitará la transacción futura, sin ejecutarla ni atribuir automáticamente
actuaciones a quien realiza la lectura.

Revertir un plan consiste en descartarlo y regenerarlo con un snapshot válido:
ningún dato persistido o Excel necesita restauración. No usar reset, stash ni
restauraciones globales que eliminen cambios locales. La reversión del código
futuro de H1.2 deberá documentarse por separado cuando se implemente.

## Pruebas automatizadas requeridas para implementar H1.2

Esta matriz es criterio obligatorio de aceptación, **no pruebas ya implementadas
o ejecutadas**. Usar fixtures sintéticos y conservar las regresiones H1/H1.1.

| Escenario | Resultado esperado |
|---|---|
| Históricos válidos `{2,7}` y ocupados `{1,3}` | Conservar 2/7 y proponer 4/5 a dos filas inválidas |
| Una fila válida aparece después de una inválida | Reservar primero todos los válidos; no ocupar su número |
| Dos sucursales con huecos distintos | Calcular primer disponible independientemente |
| Duplicado en la misma sucursal | Conflicto bloqueante, sin elegir ganador |
| Igual correlativo en sucursales distintas | Admitirlo sin confundir expedientes |
| Conflicto con inventario de existentes | No reutilizar ni sobrescribir; revisión de identidad |
| Vacío, cero, negativo, fracción, fecha o fuera de rango | Clasificar inválido y proponer solo con sucursal resuelta |
| Sucursal no resuelta o inventario ausente | Pendiente; no afirmar unicidad global |
| Mismo snapshot/inventario | Plan determinista; propuestas sin duplicados |
| Cambio de snapshot/inventario | Invalidar plan anterior y recalcular |
| Propuesta coincide con un texto/número de ficha | No producir ninguna asociación nueva por esa coincidencia |
| Huecos históricos frente a continuidad de altas | Huecos desde 1; alta futura desde MAX + 1 |
| Agotamiento de Integer | Error controlado sin overflow |
| Fórmula con referencia directa interna verificable | Candidato separado y validación independiente antes de aceptar |
| Destino etiquetado como proceso o correlativo | No aceptarlo automáticamente como número de expediente |
| Caché contradice destino o identidad | Bloqueo/revisión, sin evaluar fórmula arbitraria |
| Referencia externa, función, cadena, ciclo, destino vacío/error | Revisión manual, sin macros, evaluación o acceso externo |
| Texto con ceros iniciales y entero de precisión ambigua | Preservar texto; rechazar recuperación numérica insegura |
| Original y reporte sin datos personales | Bytes intactos; no fórmulas/identificadores reales en logs/exportaciones |
| Modo desactivado y solicitud de escritura | Mantener desactivación por defecto y rechazar escritura |
| Ejecución H1.2 | Cero llamadas a métodos de escritura o asignación definitiva |

Las pruebas de concurrencia de asignación definitiva, colisión entre dos altas o
entre alta y migración, sincronización MAX + 1 y rollback de contador/auditoría
deben diseñarse para una fase futura autorizada, con PostgreSQL aislado. H1.2 solo
probará simulaciones/planes sin persistencia: no ejecutar esas escrituras ahora.

## Estado de esta actualización

No existía una especificación H1.2 en el repositorio; se creó este documento.
Se revisaron AGENTS.md, estado de Git, informe del original y servicio actual de
correlativos. No se modificaron código, configuración ni archivos de pruebas.
No se ejecutaron pruebas: únicamente se actualizaron requisitos y su matriz de
aceptación. Siguiente paso: implementar H1.2 y sus pruebas sintéticas conforme a
esta especificación, manteniendo la separación de H2 y de la asignación definitiva.
