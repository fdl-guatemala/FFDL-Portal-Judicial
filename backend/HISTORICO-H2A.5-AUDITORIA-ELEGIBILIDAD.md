# Auditoría final de elegibilidad H2A.5

18 de noviembre de 2026. Informe anonimizado, exclusivamente DRY-RUN.
No se cambiaron validaciones, estados del planificador, datos PostgreSQL,
Excel, importadores, frontend, configuración ni dependencias. No se inició H2B.
No se ejecutaron macros, migraciones, commits, push ni despliegues.

## Conclusión

Los **41 casos quedan en REVIEW porque el planificador fija ese estado** para
todo caso que no esté bloqueado y agrega reservas globales de catálogos,
estados e idempotencia. La expresión actual es
`blocked ? State.BLOCKED : State.REVIEW`: no hay camino hacia READY para casos
en esta versión. Resolver un importe no puede cambiar ese resultado.

La revisión individual distingue **34 propuestas de distribución financiera sin
incidencias propias y siete con incidencias específicas**. Los 50 totales
individuales completos pertenecen a 39 expedientes; incluyen cinco cálculos de
expedientes cuya referencia reclamada o total aún requiere revisión. Por eso
calcular no equivale a aprobar la importación.

| Resultado comprobado | Cantidad |
|---|---:|
| Casos reconocidos / READY / REVIEW / BLOCKED | 41 / 0 / 41 / 0 |
| Composición confirmada / pendiente | 40 / 1 |
| Demandados identificados por expediente | 51 |
| Saldos base calculados / totales individuales completos | 51 / 50 |
| Expedientes con resultado financiero completo calculable | 39 |
| Distribuciones financieras PROPOSED / REVIEW | 34 / 7 |
| Correlativos conservados / propuestos | 40 / 1 |
| Fichas vinculadas / sin asociación | 36 / 13 |
| Actuaciones vinculadas / pendientes / omitidas por H1 | 250 / 125 / 1 |

Estos estados son los existentes, sin promoción de registros. BLOCKED=0 no
demuestra que una escritura sea posible: no se intentó ninguna.

## Matriz individual y anonimización

La [matriz de los 41 expedientes](docs/historico-h2a.5/elegibilidad-final/matriz-expedientes.csv)
contiene sucursal, correlativo pseudonimizado y estado de numeración, cantidad
de demandados, saldos/totales calculados, fichas y actuaciones, comparación de
catálogos, causas exactas actuales y acciones necesarias. La ubicación usa índices
Excel de hoja/fila desde 1. Las filas 2–42 corresponden al resumen.

El correlativo se representa como `COR-…`, derivado de la huella técnica de origen;
no se publican sus valores históricos, números judiciales, nombres, fechas de
personas ni importes privados. El original puede revisarse por coordenada sin
copiar esos datos al repositorio. Hay 22 casos de Guatemala, 15 de Mazatenango
y cuatro de Quetzaltenango. La única propuesta de correlativo corresponde a
la fila 5 de Mazatenango; no se reserva ni se utiliza para asociar fichas.

## Impedimentos agrupados

Los conteos siguientes son **expedientes distintos por causa**, no ocurrencias
de campos. Se solapan y no deben sumarse. El desglose completo está en
[causas actuales](docs/historico-h2a.5/elegibilidad-final/causas-actuales-agrupadas.csv),
[clasificación](docs/historico-h2a.5/elegibilidad-final/causas-agrupadas.csv) e
[incidencias por ubicación](docs/historico-h2a.5/elegibilidad-final/incidencias-clasificadas.csv).

| Causa | Casos | Clasificación y alcance |
|---|---:|---|
| Salida de casos fijada en REVIEW; habilitación de persistencia ausente | 41 | Reserva técnica del lote. No es un error financiero. |
| Ledger/inventario de importaciones confirmadas no suministrado | 41 | Reserva técnica de idempotencia; el CLI pasa ledger=NULL. |
| Actor importador autenticado no vinculado al plan offline | 41 | Reserva técnica. No inventar usuario ni autor histórico. |
| Adaptador de escritura y almacenamiento de procedencia/solidaridad pendientes | 41 | Contrato técnico aún sin implementar; no resolver mediante servicio normal con defaults. |
| Correspondencias de catálogos sin aprobar | 41 | Confirmación manual; cuatro catálogos vacíos y dos referencias por fórmula. |
| Estado, transacción, archivado y significado de marcas/vacíos | 41 | Confirmación de negocio. Los defaults SQL/JPA no prueban el estado histórico. |
| Booleanos no interpretados por H2A.5 | 41 | 189 campos: 186 marcas X y tres textos no estándar. |
| Booleanos vacíos marcados REQUIRED_VALUE_MISSING | 37 | 98 campos. No son campos NOT NULL externos inexistentes: tienen defaults técnicos, que requieren política explícita antes de usarlos. |
| Fecha histórica presente como fórmula | 36 | Revisión de procedencia opcional. No equivale a ausencia ni autoriza sustituirla por una actuación. |
| Cuatro totales discrepantes | 4 | Filas 6, 23, 24, 30; mantener revisión sin compensaciones. |
| Identidad y composición no verificadas | 1 | Fila 19; afecta a ese expediente y a sus referencias, no a los otros 40. |
| Referencia de monto reclamado con 13 decimales | 1 | Fila 29; tratamiento de procedencia monetaria requiere aprobación. |
| Costas contradictorias / total individual incompleto | 1 | Fila 31; no persistir mediante cero o costas por defecto. |
| Necesidad de entidad Grupo y código, si corresponde | 9 | Revisión condicional; varios demandados no prueban por sí solos que deba crearse un Grupo. |

### Errores de persistencia y confirmaciones manuales

Las relaciones a juzgado, tipo de juicio, garantía, oficial y estado son
**nullable** tanto en el esquema leído como en el contrato actual. Un ID
inexistente violaría su FK o fallaría en `buscarRelacionOpcional`; la ausencia
de correspondencia no hace físicamente imposible un INSERT con NULL.
Pero **no se autoriza descartar la referencia del Excel o asignar NULL para
eludir la revisión**. Debe aprobarse el catálogo o la conservación de procedencia.

Las restricciones monetarias de demandados requieren seis bases NOT NULL,
no negativas y numeric(12,2). La fila 31 no permite preparar su conjunto completo
sin resolver costas. La fila 19 no permite crear demandados confirmados.
En la fila 29 el monto reclamado original es una referencia distinta del
montoDemanda derivado que guarda el servicio: no se debe diagnosticar como si
fuera automáticamente el mismo campo, ni redondearlo silenciosamente.

En actuaciones hay ocho fechas no aceptadas por el lector y una descripción
insuficiente, que impiden preparar esas nueve actuaciones para persistir en
su forma actual. Otras 117 tienen fecha y descripción pero carecen de asociación
verificable: requieren confirmación de identidad. El alcance de esas incidencias
es la actuación, no todos los casos del archivo. Véase el
[agrupamiento de actuaciones](docs/historico-h2a.5/elegibilidad-final/actuaciones-incidencias-agrupadas.csv).

### Avisos informativos que conviene separar del estado de elegibilidad

| Aviso actual | Casos | Interpretación propuesta, sin cambiar el lector |
|---|---:|---|
| DRY_RUN_ONLY_CASE_TOTAL_AND_SOLIDARY_RESPONSIBILITY_PRESERVED | 41 | Salvaguarda e información del plan; no defecto de datos. |
| NO_RECALCULATION_OR_DIRECT_WRITE_ALLOWED | 41 | El monto reclamado se conserva como referencia; su protección no prueba que el importe sea inválido. Fila 29 conserva su incidencia propia. |
| FORMULA_NOT_EVALUATED en saldo/total de referencia | 41 | 82 campos de control; H2A.5 reconstruye sus derivados con operaciones permitidas. Mantener los originales y las discrepancias específicas. |
| Autor histórico desconocido y alcance ya resuelto como CASE | 36 | 250 actuaciones; conservar autor histórico desconocido separado del actor importador. No inventarlo. |
| Macros no ejecutadas | Nivel archivo | Salvaguarda informativa, no falla del expediente. |

FORMULA_NOT_EVALUATED también aparece en **otros seis campos**, cinco de la
fila 19 y uno de la fila 31; esos siguen en revisión manual. No se debe excluir
la causa por nombre de forma global. La clasificación propuesta es por campo,
origen y alcance. Todos los avisos originales se conservan; esta auditoría no
los elimina ni convierte errores en éxito.

## Catálogos contrastados con PostgreSQL local

Se verificó `webjudicial`, publicada exclusivamente en `127.0.0.1:5433` por
`webjudicial-dev-db-1`, imagen postgres:17-alpine, servidor 17.11. Las consultas
usaron BEGIN READ ONLY; la instantánea de catálogos/ocupación usó además
REPEATABLE READ y registró transaction_read_only=on. No se consultó MySQL.
Casos, demandados, grupos y actuaciones tienen cero registros en esa instantánea.

| Catálogo | Registros en PostgreSQL | Excel contrastado | Resultado |
|---|---:|---|---|
| Sucursales | 3 | 41 referencias | Todas resueltas: 694 Guatemala/GUA, 695 Mazatenango/MAZ, 696 Quetzaltenango/QUE. |
| Juzgados | 0 | 40 literales y una fórmula | 40 referencias sin contraparte; 28 textos literales distintos y una fórmula pendiente. |
| Tipos de juicio | 0 | 41 literales | Cuatro textos distintos; ninguna correspondencia existente. |
| Tipos de garantía | 0 | 41 literales | Dos textos distintos; ninguna correspondencia existente. |
| Oficiales | 0 | 40 literales y una fórmula | Nueve textos literales distintos y una fórmula pendiente. |
| Estados | 4 | Sin columna explícita de estado | En proceso, Finalizado, Suspendido y Reabierto; no hay regla aprobada para elegirlos desde marcas procesales. |

Son **164 posiciones de referencia** en los cuatro catálogos vacíos: 162
literales y dos fórmulas. Son 41 casos afectados, no 164 casos. Las fórmulas
de Juzgado y Oficial están en la fila 19. Las cantidades de textos distintos
no prueban que existan esa cantidad de entidades distintas: revisar alias y
denominaciones antes de proponer altas. No se crearon catálogos.

Los literales examinados no exceden los límites actuales: máximo 33 caracteres
en juzgado (límite 150), 27 en juicio (80), 11 en garantía (80) y siete en oficial
(100). No se detectaron impedimentos de longitud en esas referencias. Los
valores/digests y coordenadas están en
[referencias-catalogos.csv](docs/historico-h2a.5/elegibilidad-final/referencias-catalogos.csv);
los nombres originales no se publican. El estado nullable no equivale a una
decisión de negocio de dejarlo sin clasificar.

Las siete columnas booleanas que H2A.5 intenta interpretar contienen 186 marcas
X, 98 vacíos y tres textos no estándar. Transacción y Archivado no tienen columnas
de origen y aparecen como COLUMN_ABSENT. La
[matriz de marcas](docs/historico-h2a.5/elegibilidad-final/marcas-por-expediente.csv)
permite revisar cada celda. Confirmar por campo el significado de X, vacío y
texto especial; no asumir que todos los vacíos significan false.

## Revisión de los siete casos específicos

| Fila resumen | Demandados / totales completos | Pendiente y acción |
|---|---|---|
| 6 | 1 / 1 | Conciliar total original frente a componentes normalizados; no compensar monto reclamado. |
| 19 | Desconocidos / 0 | Verificar identidad entre hojas y sucursal; después recuperar integrantes y referencias. No aceptar solo nombres, caché o correlativo generado. |
| 23 | 1 / 1 | Conciliar total original; mantener revisión. |
| 24 | 1 / 1 | Conciliar total original; mantener revisión. |
| 29 | 1 / 1 | Definir conservación/tratamiento de referencia reclamada con 13 decimales, sin alterar cálculos ni aplicar normalización de otro componente. |
| 30 | 1 / 1 | Conciliar total original; mantener revisión. |
| 31 | 1 / 0 | Revisar la caché de costas que contradice la fórmula conocida del caso. No elegir silenciosamente uno de los valores. |

La normalización de mora, los ceros de Edictos inferidos y la distribución de
centavos se conservan. Esta auditoría no recalifica ninguno de esos siete casos.

## Fichas huérfanas e historial local

Las 13 fichas pendientes son las hojas de índice 2, 3, 4, 5, 6, 7, 9, 11,
14, 25, 26, 49 y 50. No tienen candidatos verificables asignados en H1.2; no
se incluyen sus nombres ni se inventan correspondencias. Tienen 119 actuaciones
pendientes: 117 por asociación y dos por fecha. No se les asigna un caso global.

La inspección del planificador confirma que genera registros Kind.FICHA
independientes con parentKey NULL, fuera del bucle de clasificación de cada caso.
Las causas de una ficha huérfana no se copian a otros expedientes. Una prueba
sintética añadió una ficha huérfana y confirmó las mismas causas y la misma
actuación vinculada del expediente válido. Resultado: PASS.

Seis fechas no aceptadas sí pertenecen a casos vinculados: tres actuaciones de
la fila 12, una de la 36 y dos de la 38. Además, una actuación de la fila 22
está omitida por falta de descripción. Son **cuatro casos con revisión local
de historial**, no 41. La omisión procede del lector existente; se conserva
su incidencia y no se vuelve a descartar nada mediante esta auditoría.

Los casos de las filas 2, 5, 8, 19 y 42 carecen de ficha vinculada. Eso requiere
documentar la cobertura de su historial; no demuestra por sí solo que los datos
del caso sean inválidos. Cuatro de ellos tienen composición y cálculos
verificables. La fila 19 mantiene su impedimento propio de identidad/composición.

## Escenarios de resolución por categoría

Son **proyecciones condicionadas**, no cambios del estado actual ni permiso de
escritura. Suponen una futura revisión aprobada de la clasificación: la versión
actual seguirá mostrando REVIEW porque no se modifica su salida fija.

| Resolución hipotética | Candidatos condicionados de caso |
|---|---:|
| Resolver una sola categoría aislada: técnica, catálogos, flags/estado, fecha opcional o datos específicos | 0 en cada escenario; quedan reservas globales compartidas |
| Resolver técnica + catálogos + política de flags/estado | 5: filas 2, 5, 8, 16 y 42 |
| Lo anterior + revisar las fórmulas de fecha histórica opcional | 34 |
| Lo anterior + resolver los siete casos específicos | Hasta 41; techo, no garantía de que exista evidencia suficiente |
| Entre los 34, si se exige además historial local íntegro antes de importar | 30; pendientes las filas 12, 22, 36 y 38 |
| Entre los 34, si todos los expedientes con varios demandados requieren Grupo nuevo sin código confirmado | 25; hipótesis condicional, no regla nueva |

Los nueve casos con varios integrantes están en las filas 2, 3, 4, 12, 14, 15,
22, 25 y 40. Caso.grupo_id es opcional; Grupo.codigo es obligatorio y único
cuando se crea un grupo. Confirmar si corresponde crear esa entidad y cómo
identificarla. No reutilizar el código de crédito opcional ni un correlativo
como código de grupo sin regla aprobada. Los escenarios de grupo e historial
se solapan y no deben restarse entre sí. Véanse los
[escenarios calculados](docs/historico-h2a.5/elegibilidad-final/escenarios-condicionados.csv).

La revisión de fecha sigue siendo opcional en el contrato: las 36 fórmulas son
valores presentes sin interpretación aprobada, no fechas ausentes. Puede
proponerse una política que conserve esa evidencia y separe su revisión de la
elegibilidad del caso; no se aplicó esa política ni se sustituyeron fechas.

## Propuesta de resolución por prioridad

1. **P0 — separar estados y contrato técnico.** Proponer en una siguiente revisión
   una clasificación de elegibilidad de datos separada de DRY-RUN y de la
   habilitación de escritura. Revisar la futura vía específica de migración,
   actor, ledger, auditoría y procedencia solidaria. Mantener escrituras apagadas.
2. **P1 — resolver decisiones comunes.** Revisar los candidatos de los cuatro
   catálogos vacíos y aprobar correspondencias/altas o tratamiento nullable con
   procedencia; confirmar estado, X, vacíos y los tres textos no estándar.
   Ninguna alta o asignación se realiza en esta entrega.
3. **P1 — revisar los siete casos específicos.** Priorizar la identidad de fila 19,
   la referencia monetaria de fila 29, costas de fila 31 y los cuatro totales.
   Resolver con evidencia y aprobación, sin inventar datos ni compensar importes.
4. **P2 — procedencia e historial.** Acordar tratamiento de las 36 fechas opcionales
   por fórmula y del autor histórico desconocido; revisar las cuatro incidencias
   locales de historial y las fichas huérfanas en listas separadas. No convertir
   la existencia de una ficha ajena pendiente en un bloqueo global.
5. **P2 — grupos si procede.** Confirmar necesidad y código para los nueve casos
   múltiples antes de crear relaciones; mantener las FK internas previstas.

No se propone eliminar validaciones por tener cálculos completos. Los avisos
informativos deben mantenerse visibles y trazables con su alcance correcto;
cualquier reclasificación requiere revisar y aprobar el cambio antes de aplicarlo.

## Evidencia, validación y reversión

Se reejecutó el planificador H2A.5-2 con el original y el catálogo/ocupación de
la instantánea actual. El original conservó SHA-256
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
La instantánea privada tiene SHA-256
`f32cc04c967c504b66ff7146486853c9f5d34fa1977419aec10d6825627ed417` y está fuera
del repositorio, en
`C:\Users\Practicante2026\Documents\FFDL-backups\historico-h2a5-elegibilidad-20261118\postgres-readonly.json`.

Se creó únicamente `backend/tools/HistoricalEligibilityAudit.java`, una herramienta
offline sin JDBC ni evaluador de fórmulas, y este informe con sus CSV. El auditor
no modifica ni reutiliza sus clasificaciones para alterar el plan. El código de
los importadores y sus pruebas anteriores se conservaron. La revisión inicial
de Git mostró cambios locales que se mantuvieron.

Validaciones ejecutadas: compilación javac de la herramienta, lectura y
conciliación completa de los 41 casos, consultas SQL explícitamente READ ONLY,
prueba sintética de aislamiento de ficha huérfana y comprobación del Excel intacto.
La repetición del informe verifica su determinismo; el resultado se registra en
`validacion.txt` junto a las matrices. No se ejecutaron escrituras de integración,
suite Maven global, frontend ni migraciones. Las 176 pruebas de la entrega de
Edictos son evidencia anterior; no se presentan como ejecutadas en esta auditoría.

Reproducción desde backend, con las clases del proyecto y bibliotecas existentes:

```powershell
javac -cp 'target/classes;target/legacy-review/lib/*' -d target/legacy-review tools/HistoricalEligibilityAudit.java
java -cp 'target/legacy-review;target/classes;target/legacy-review/lib/*' com.ffdl.webjudicial.historico.service.HistoricalEligibilityAudit '<Excel original>' '<instantánea privada JSON>' '<carpeta de salida nueva>'
```

El auditor no conecta a PostgreSQL: recibe una instantánea privada capturada
previamente solo mediante lecturas. Usa CREATE_NEW para no sobrescribir informes.
Las carpetas auditoria-elegibilidad y auditoria-elegibilidad-final son evidencias
intermedias; **elegibilidad-final** contiene la revisión completa, incluida la
actuación omitida de fila 22 y los límites de catálogo.

Para revertir exclusivamente esta auditoría, retirar su herramienta y sus
documentos/evidencias conforme a custodia, sin restaurar archivos del importador
ni aplicar SQL. No hay datos o esquema que restaurar. No usar reset/stash ni
eliminar cambios locales anteriores.
