# H2A.8 — Reglas aprobadas y correspondencias históricas

19/11/2026. Se leyó el requerimiento adjunto completo, AGENTS.md y las instrucciones
de frontend, se revisó Git, H2A.6/H2A.7 y los contratos actuales. Se conservaron
los cambios locales. Exclusivamente DRY-RUN; no se modificaron PostgreSQL,
Excel, frontend, EnEjecucion, auditoría general, entidades ni permisos. Sin
macros, evaluación de fórmulas, migraciones, commits, despliegues o H2B.

## Reglas incorporadas

`HistoricalApprovedRules` interpreta X únicamente en un encabezado inequívoco de
demanda presentada, cancelado o transacción. Para estos campos TRUE requiere
afirmación explícita; FALSE requiere negación explícita; ausencia, fórmula o
literal no reconocido se conserva como NULL, con causa. No se amplió X a otros
campos (con lugar, oficios, desistido), cuyo significado sigue pendiente.

La fecha de presentación se lee de su propia columna y fila: se conserva una
fecha nativa o literal válida, no se fabrica ninguna. Una fecha ambigua o fórmula
no se evalúa ni se sustituye. Demanda presentada es independiente del estado
judicial y de fecha de traslado. Los encabezados duplicados no validan marcas.

El planificador incorpora la regla y un campo explícito para transacción; la
versión de contenido pasa a H2A.8-1. El cambio de versión cambia huellas del plan
respecto de H2A.7: es una revisión de contenido, no una importación realizada.
Los orígenes por archivo/hoja/fila permanecen estables. Las aprobaciones manuales
anteriores representan evidencia individual verificada por el revisor, no
defaults: no generamos ninguna ni aceptamos IDs/aprobaciones por argumentos CLI.

## PostgreSQL actual

Se verificó el mismo contenedor `webjudicial-dev-db-1`, healthy, PostgreSQL 17.11,
base webjudicial, publicación exclusivamente `127.0.0.1:5433`. Captura de trabajo:
**19/11/2026 12:27:07 Guatemala / 18:27:07 UTC**, READ ONLY y menos de cinco
minutos al comenzar ambos DRY-RUN. No se utilizó una captura antigua.

Sucursales: 694 Guatemala/GUA, 695 Mazatenango/MAZ, 696 Quetzaltenango/QUE.
Estados: 1 En proceso, 2 Finalizado (final), 3 Suspendido, 4 Reabierto.
Juzgados, tipos de juicio, garantías y oficiales: cero registros en cada tabla.
Casos, demandados, grupos, actuaciones y documentos: cero; administrador activo:
uno, roles: siete. La captura posterior conserva conteos, catálogos, ocupación,
esquema e indicadores de integridad. No se probaron escrituras ni autenticación.

## Marcas y fechas comprobadas individualmente

| Resultado de la simulación | TRUE | FALSE | NULL |
|---|---:|---:|---:|
| Demanda presentada | 41 | 0 | 0 |
| Cancelado | 6 | 0 | 35 |
| Transacción | 0 | 0 | 41 |

Las 41 X y las 41 fechas válidas pertenecen a la misma fila/source_id de cada
expediente, con encabezados únicos. Las fechas quedan conservadas; su huella
se publica para trazabilidad, sin difundir fechas judiciales concretas.
Las seis X de cancelado están en filas **5, 9, 10, 13, 23, 37**, hoja 1.
Los demás cancelados están vacíos y no existe columna transacción. No hay
evidencia negativa que permita asignar FALSE en estos dos campos.

[Marcas con celda, fila, origen, valor y causa](docs/historico-h2a.8/resultado-final/marcas-h2a8.csv).
La fecha/estado de lectura figura por expediente en la matriz actualizada.

**Compatibilidad:** ambos flags son NOT NULL y boolean primitivo en JPA;
el DTO permite Boolean NULL, pero el servicio omite setters ante NULL, y
Angular emplea controles no nullable y `transaccion ?? false` en edición.
La auditoría usa LinkedHashMap/JSONB, admite NULL y distingue NULL de FALSE;
deben revisarse los snapshots/getters al cambiar JPA. La simulación no oculta
la incompatibilidad: registra `NULL_PRESERVED_CURRENT_MODEL_INCOMPATIBLE`.
La regla de negocio ya está resuelta; esa causa es técnica, no otra petición
de confirmación del significado de vacío.

[Propuesta de adaptación compatible y recuperación — NO APLICADA](HISTORICO-H2A.8-PROPUESTA-NULL.md).
No se cambió el comportamiento general ni se creó una migración ejecutable.

## Estado judicial separado

| Clasificación respecto del estado actual | Expedientes |
|---|---:|
| Expresamente documentado en campo Estado | 0 |
| Deducible con evidencia suficiente y verificada | 0 |
| Desconocido / necesita confirmación | 41 |
| Contradicción de un estado actual confirmado | 0 |

No existe columna Estado. Tener demanda presentada, sentencia/con lugar,
cancelado o desistido no determina por sí solo uno de los cuatro estados.
No se propone un quinto estado «Demanda presentada» ni asignación global a En proceso.

Se contrastaron las 250 actuaciones vinculadas por su origen: 36 expedientes
tienen historial asociado y cinco no. Para cada historial se registran todos
los orígenes de la fecha más reciente (incluidos empates), y se cuentan las
actuaciones anteriores que no se utilizaron como estado actual. Una búsqueda
conservadora de expresiones explícitas de finalización/suspensión/reapertura en
las notas más recientes no encontró candidatos en ese vocabulario. Esa búsqueda
no sustituye revisión jurídica del texto libre ni certifica ausencia de otros
indicios: ningún estado deducido queda aprobado. No se reconstruye estado
actual a partir de una nota antigua cuando existen notas posteriores.

[Matriz de evidencia y decisión de estado](docs/historico-h2a.8/resultado-final/estados-h2a8.csv).
Pendiente: confirmar por expediente el estado vigente o aprobar una política
de conservación NULL (el FK lo admite); no confundir esta aprobación con
la regla ya aprobada para cancelado/transacción.

## Catálogos con procedencia y correspondencias

| Catálogo | Literales distintos | Fórmulas | Existentes reutilizables |
|---|---:|---:|---:|
| Juzgados | 28 | 1 | 0 |
| Tipos de juicio | 4 | 0 | 0 |
| Tipos de garantía | 2 | 0 | 0 |
| Oficiales | 9 | 1 | 0 |
| Total | 43 | 2 | 0 |

Las 45 propuestas se contrastaron con datos actuales, con **164 ocurrencias**
de origen (cuatro campos por expediente). Cada ocurrencia conserva hoja,
fila, celda y source_id, huella original, normalización para comparación,
categoría, correspondencia existente, propuesta de creación y decisión pendiente.
No se inventan IDs: no hay correspondencias para esos cuatro catálogos vacíos.
El juzgado y oficial por fórmula en fila 19 siguen pendientes; no se evalúan,
no se convierten en nombres ni se tratan como campos vacíos.

[Catálogos con procedencia anonimizada](docs/historico-h2a.8/resultado-final/catalogos-procedencia-h2a8.csv).
Los valores históricos y normalizados legibles están **solo fuera del repositorio**:
`C:/Users/Practicante2026/Documents/FFDL-backups/historico-h2a8-20261119/final-orden/catalogos-procedencia-privada.csv`.
El CSV protege literales frente a interpretación como fórmulas y conserva la
fórmula original en Base64, sin evaluarla. Base64 no cifra: acceso privado.

Los diez pares se revisaron separadamente, sin unirlos:

| Par | Propuestas | Comparación | Decisión |
|---|---|---|---|
| 1 Juzgado | 003 / 013 | Acento, puntuación o espacio interno | Confirmar identidad |
| 2 Juzgado | 006 / 025 | Acento, puntuación o espacio interno | Confirmar identidad |
| 3 Juzgado | 008 / 029 | Mayúsculas o espacios de borde | Confirmar identidad |
| 4 Juzgado | 014 / 027 | Mayúsculas o espacios de borde | Confirmar identidad |
| 5 Juzgado | 024 / 026 | Acento, puntuación o espacio interno | Confirmar identidad |
| 6 Oficial | 031 / 038 | Mayúsculas o espacios de borde | Confirmar identidad y juzgado |
| 7 Oficial | 032 / 035 | Mayúsculas o espacios de borde | Confirmar identidad y juzgado |
| 8 Oficial | 033 / 036 | Mayúsculas o espacios de borde | Confirmar identidad y juzgado |
| 9 Oficial | 034 / 039 | Mayúsculas o espacios de borde | Confirmar identidad y juzgado |
| 10 Juicio | 042 / 043 | Mayúsculas o espacios de borde | Confirmar identidad |

Los números de propuesta llevan prefijo `PROPOSAL-`. Son referencias de revisión,
no IDs de PostgreSQL. [Revisión de pares](docs/historico-h2a.8/resultado-final/revision-diez-pares.csv).
Los 33 grupos léxicos posibles no son 33 nuevas entidades aprobadas.
Solo se confirmaron correspondencias de sucursal: 694 con 22 expedientes,
695 con 15 y 696 con cuatro. [Lista confirmada](docs/historico-h2a.8/resultado-final/correspondencias-confirmadas.csv).
No se crearon catálogos ni se asignaron estados o IDs nuevos.

## Elegibilidad individual

| Clasificación | Total |
|---|---:|
| READY real | 0 |
| Origen validado, condiciones de persistencia pendientes | 30 |
| Incidencias particulares de origen/actuaciones | 11 |
| Bloqueo técnico individual por contradicción de inventario/IDs | 0 |

Los once siguen en filas **6, 12, 19, 22, 23, 24, 29, 30, 31, 36, 38**, hoja 1:
cuatro totales discrepantes (6/23/24/30), integrantes e identidad por fórmula
(19), monto reclamado no aceptable (29), costas contradictorias (31), actuaciones
locales pendientes/omitidas (12/22/36/38). No se resolvieron mediante una regla global.

La reserva de demanda presentada desapareció en los 41; la de cancelado
afirmativo, en seis. En los 35 restantes y en las 41 transacciones, el significado
NULL está decidido pero falta compatibilidad técnica. Hay además catálogos,
estado judicial y otras marcas sin aprobación, relación con grupos, inventario de
idempotencia, actor autenticado y contrato de persistencia/procedencia revisado.
Estas causas están enumeradas por caso: no se añadió un REVIEW fijo a todos.
Resolver solo demanda/cancelado no hace READY a ninguno. Hasta **30** podrían
quedar preparados al resolver todas sus condiciones pendientes con evidencia;
los once necesitan también resolver sus incidencias individuales.

[Matriz H2A.8 de los 41 expedientes](docs/historico-h2a.8/resultado-final/matriz-h2a8.csv):
origen, identidad de demandados, distribución financiera, estado judicial,
marcas, catálogos, actuaciones y persistencia separados.
[Causas/decisiones individualizadas](docs/historico-h2a.8/resultado-final/decisiones-h2a8.csv).
`matriz-expedientes.csv` conserva también las dimensiones del planificador.
`decisiones-pendientes.csv` es inventario heredado de formas de celda, no la
lista efectiva tras aplicar reglas: usar `decisiones-h2a8.csv` para esta última.

## Finanzas, actuaciones y pruebas

Se mantienen 51 demandados identificados, 50 totales individuales completos,
250 actuaciones vinculadas, 125 pendientes y 13 fichas sin asociación. No se
duplica por demandado ni se relacionan fichas por nombres. Se verificaron los
250 identificadores de origen contra las actuaciones leídas del mismo archivo.

Edictos vacío sigue 0.00 con inferencia registrada; reparto igualitario por
componente, conservación exacta de centavos, código de crédito opcional,
identificadores internos a generar por PostgreSQL y correlativos únicos por
sucursal permanecen intactos. Sin compensaciones del total reclamado.

Ejecución final de `verify` con:

```text
-Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests
```

**222 pruebas aprobadas, cero fallos, errores u omitidas**: las 210 anteriores
y doce nuevas. Log `target/h2a8-tests-final.log`. Las nuevas cubren X y fecha,
encabezados inequívocos, TRUE/FALSE/NULL, marcas no aprobadas, fórmulas, fechas
ambiguas y nativas, estado independiente, incompatibilidad JPA/DTO, auditoría
NULL y READY sintético alcanzable con referencias y evidencia verificadas.
Las pruebas anteriores cubren variantes ambiguas, catálogos, actuación por caso,
finanzas, distribución e idempotencia. No se ejecutó la suite global completa,
pruebas frontend ni migraciones de prueba contra la base local.

Se compiló el CLI y se repitió el DRY-RUN final con la misma captura actual;
los archivos públicos coinciden byte a byte. Se contrastaron también los
informes financieros y de actuaciones con H2A.7 sin diferencias. SHA-256 del
Excel conservado:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
La constatación de repetibilidad y conservación está en `verificaciones.txt`.
La primera comparación detectó orden variable de catálogos en el CSV entre
procesos Java. Se corrigió usando orden explícito y se repitió el DRY-RUN final;
no se cambiaron valores, decisiones ni finanzas para corregirlo.

## Archivos, reproducción, riesgos y reversión

Modificados: `HistoricalBatchPlanner.java` (regla/procedencia de marcas y versión)
y `HistoricalEligibilityPlanner.java` (decisiones resueltas y NULL incompatible).
Nuevos: `HistoricalApprovedRules.java`, `HistoricalApprovedRulesTests.java`,
`tools/HistoricalH2a8Preview.java`, este informe, propuesta NULL e informes
anonimizados bajo `docs/historico-h2a.8/`. No se editaron los CLI H2A.6/H2A.7.

El CLI H2A.8 recibe Excel, captura actual READ ONLY, salida nueva y directorio
privado externo. Reutiliza el exportador H2A.7 y valida base/endpoint/antigüedad;
no conecta a servicios de escritura. Sus dependencias son las existentes.
Los originales y textos personales solo se leen en memoria o se exportan al
directorio privado. No registrar esos objetos en logs. Capturas/huellas son
evidencia offline, no autenticación de un usuario ni autorización de importación.

Riesgos: variantes léxicas pueden ocultar juzgados/oficiales diferentes; texto
libre histórico no certifica estado actual; omitir NULL al usar el servicio
actual alteraría su significado; un nuevo esquema nullable exige lectores
compatibles. Mantener DRY-RUN y todas las revisiones hasta resolverlo.

Reversión exclusiva H2A.8: se guardaron las versiones previas exactas de los
dos planificadores en `target/h2a8-before/`. Comparar primero con las versiones
actuales y comprobar que no hubo trabajo posterior; restaurar únicamente esos
dos archivos desde esas copias. Retirar únicamente los archivos nuevos H2A.8
enumerados y sus informes tras revisión. No ejecutar reset, clean o restauración
general: existen numerosos cambios previos sin seguimiento. Las copias en
target son temporales y se perderían con clean; conservarlas fuera del repositorio
si se necesita retenerlas. No hay SQL ni datos que revertir.

Próximos pasos sujetos a revisión: aprobar/adaptar nullable de las dos marcas;
confirmar las correspondencias y nombres de catálogos, las dos fórmulas y diez
pares; decidir estados y marcas restantes por evidencia; resolver las once
incidencias; revisar contrato, actor, ledger, auditoría y correlativos
transaccionales. No crear registros reales sin nueva autorización.
