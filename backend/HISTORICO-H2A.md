# H2A — preparación de lotes históricos, sin persistencia

Actualización posterior de negocio: la fecha de traslado jurídico es opcional.
Ver [requisitos H2A.1](HISTORICO-H2A.1-REQUISITOS.md). Este informe conserva el
resultado de H2A anterior; ver la implementación posterior en [H2A.1](HISTORICO-H2A.1.md).

Implementación del 17 de noviembre de 2026. No importa expedientes, demandados,
grupos o actuaciones. No existe ejecutor de escrituras ni endpoint de confirmación.
No se aplicó ninguna migración. H1, H1.1, H1.2 y EnEjecucion permanecen intactos.

## Contratos revisados y conflictos

Se revisaron AGENTS.md, entidades Caso, Demandado, Grupo, Actuacion y Sucursal,
RegistroCompletoDto, DemandadoRegistroDto, CasoDto, RegistroExpedienteService,
DemandadoService, CorrelativoService, AuditoriaService y las pruebas históricas.
Se conservan los cambios locales previos, incluidos los del frontend.

Caso exige sucursal, correlativo y fecha de traslado jurídico; UNIQUE es por
sucursal/correlativo. Grupo no tiene sucursal_id y requiere un código único.
El registro completo individual requiere exactamente un demandado; un texto
con varios nombres no determina cardinalidad ni permite crear un grupo.
Demandado tiene importes individuales NUMERIC(12,2) y valores por defecto que no
representan datos históricos ausentes. Su servicio recalcula montoDemanda y
saldoSistema al crear: **no es compatible con una carga histórica que preserve
esos importes**. H2A no lo llama ni modifica sus reglas. Actuacion exige usuario
y permite alcance caso/demandado, que no se puede deducir del autor del archivo.
Las cuatro entidades judiciales revisadas conservan @Version.

## Correspondencia de campos

Los encabezados se reconocen por nombre normalizado, sin depender de posición.
Las variantes ortográficas confirmadas se documentan; encabezados duplicados se
bloquean. Los candidatos válidos no son datos aprobados para insertar.

| Origen histórico | Destino propuesto | Tratamiento H2A |
|---|---|---|
| Sucursal | casos.sucursal_id | Catálogo verificado H1.2; no crea sucursales. IDs actuales 694/695/696. |
| Correlativo físico | casos.correlativo | Decisión H1.2 e intención de bloqueo; conservar histórico o propuesta separada desde 1. |
| fecha de trasalado a Juridico; variantes traslado | casos.fecha_traslado_juridico | Obligatoria; fecha nativa/ISO inequívoca. Ausencia requiere revisión; ambigüedad bloquea. |
| No. Asistencia Financiera | casos.no_asistencia_financiera | Identificador textual seguro, máximo 50; no es código de grupo. |
| Tipo de Garantia | casos.tipo_garantia_id | Requiere correspondencia explícita con catálogo; no crear ni elegir ID por aproximación. |
| Juzgado | casos.juzgado_id | Requiere catálogo; no escribir la columna legacy juzgado a espaldas del servicio. |
| No.De expediente | casos.no_expediente | Máximo 50; distinto de proceso/correlativo. Fórmulas quedan con evidencia H1.2; no se evalúan. |
| No.De proceso, si existe | casos.no_proceso | Máximo 50; no reutilizar expediente como proceso ni viceversa. Dato de ficha requiere vínculo/evidencia aprobados. |
| Oficial | casos.oficial_id | Correspondencia explícita de catálogo, no inferencia por nombre personal. |
| tipo de Juicio | casos.tipo_juicio_id | Correspondencia explícita de catálogo. |
| Demandados | demandados.nombre | Solo evidencia: no separar por comas/conjunciones, ni asociar por nombre. Revisión de identidad y cardinalidad. |
| monto en demanda | demandados.monto_demanda | No escritura directa: campo derivado en el contrato actual. Resolver discrepancia antes de importar. |
| Capital | demandados.capital | Candidato decimal; falta verificar a qué demandado pertenece. |
| Gastos Adminitrativos / Gastos Administrativos | demandados.gastos_administrativos | Mismo criterio individual. |
| Mora | demandados.mora | Mismo criterio individual; no sumar ni recalcular. |
| Saldo según el sistema | demandados.saldo_sistema | Preservación histórica pendiente: servicio actual lo deriva. |
| Gastos de Cobranza | demandados.gastos_cobranza | Mismo criterio individual. |
| costas Procesales | demandados.costas_procesales | No reemplazar ausencia por 500 ni por cero. |
| Edictos | demandados.edictos | Mismo criterio individual. |
| Tota a Cobrar / Total a Cobrar | Resumen derivado; sin columna de carga | No se recalcula ni se copia a otro importe. |
| Fecha de Presentacion de la Demanda | casos.fecha_presentacion_demanda | Opcional; no inventar fecha ausente. |
| Demanda Presentada; Con lugar | casos.demanda_presentada; con_lugar | Solo booleano nativo o SI/NO, V/F, TRUE/FALSE explícitos. Ausencia no equivale a falso. |
| oficios entregados por juzgado; oficios de bancos presentado; Oficio de Salario Presentado | casos.oficios_entregados_juzgado; oficios_bancos_presentados; oficio_salario_presentado | Mismo criterio booleano; fórmulas y otros marcadores requieren revisión. |
| Cancelado; Desistido | casos.cancelado; desistido | Mismo criterio booleano. |
| Fecha de actualización; última gestión | Evidencia de referencia H1.2 | No crean actuación adicional, ni se usan como actualizado_en de Hibernate. |
| Notas u otras columnas sin contrato | Sin destino | Revisión manual, no usar como identidad ni descripción de actuación. |
| Ficha: FECHA; GESTIONES / ACCIONES REALIZADAS | actuaciones.fecha; descripcion | Solo filas válidas/vinculadas por H1.2; autor y alcance siguen sin aprobación. |
| Sin campo histórico confirmado | casos.estado_id; transaccion; archivado | Exigir política explícita; no aplicar defaults silenciosos. |
| Sin identidad de grupo verificada | casos.grupo_id / grupos.codigo | No crear grupos. No atribuir sucursal propia a Grupo. |
| Procedencia individual futura | demandados.origen_datos / referencia_origen | Requiere identidad estable individual aprobada; no se construye desde nombres. |

BigDecimal se obtiene del valor numérico OOXML sin redondearlo. Texto decimal
simple con punto o coma y hasta dos decimales se acepta como candidato. Formatos
con separadores ambiguos/de miles no confirmados requieren revisión; no adivinar
la configuración regional. Se comprueban signo, escala y límite de NUMERIC(12,2).
Una ausencia se exporta ABSENT_NOT_ZERO y no recibe huella de cero. No se ejecutan
fórmulas ni se toman sus cachés como importes confirmados.

## Implementación

`HistoricalBatchPlanner.preview` vuelve a ejecutar H1.2 sobre los mismos bytes,
catálogo, inventario y correspondencias. No acepta un reporte editable como permiso
para persistir. El informe contiene campos propuestos, coordenadas, causas y huellas,
sin payload judicial. Conserva aparte toda la evidencia H1.2.

Cada lote tiene huella de plan H1.2, versión H2A, inventario de orígenes y referencia
opaca del responsable de revisión. La fecha es de **planificación**, no importación.
El CLI offline no tiene usuario autenticado: lo declara sin atribuir actuaciones
a quien leyó el archivo. En la confirmación futura, usuario/fecha/IDs creados deben
proceder del servidor y de la transacción, nunca de este manifiesto.

Las claves de origen incluyen namespace estable, tipo y sourceId de H1.2. Un
recibo confirmado coincidente produce ALREADY_IMPORTED; un cambio de archivo o
contenido para el mismo origen produce BLOCKED, sin actualización. Ledger ausente
no significa que PostgreSQL esté libre de duplicados. H2A no mantiene un ledger
durable ni una caché que se haga pasar por uno. UNIQUE y atomicidad de la propuesta
de esquema son necesarios para garantizar la idempotencia futura entre procesos.

Un lote representa el libro completo; su confirmación futura será atómica.
`DEMANDADOS` es un conjunto pendiente por fila del resumen, **no un demandado
creado ni una cantidad confirmada**. Las actuaciones omitidas y fichas pendientes
siguen en la lista manual, con origen y coordenadas. Los motivos/campos permiten
distinguir REVIEW, BLOCKED, OMITTED y ALREADY_IMPORTED. READY está reservado a
registros con todas las decisiones aprobadas: esta entrega no inventa aprobaciones
de identidad individual, política de estados, autoría o alcance. Por tanto no
promueve automáticamente ningún registro real a READY.

`HistoricalNumberingIntent` prepara en memoria asignaciones e intención MAX + 1,
con inventario explícito, números ocupados y control de agotamiento. Conserva los
históricos; las propuestas no vinculan fichas. El plan de bloqueo usa sucursales
ordenadas y una huella de inventario; no bloquea ni reserva PostgreSQL.

El mecanismo de reversión implementado solo calcula bloqueos por propiedad de lote,
versión/huella, grafo incompleto o dependencias externas. No elimina entidades. El
borrado físico sigue prohibido y la baja lógica está pendiente: resolver esa política
antes de habilitar una reversión ejecutable. No afirmar que se ha probado un rollback
real de PostgreSQL.

## Resultado del original

Se ejecutó `HistoricalH2aPreview` sobre el original de Descargas, sin auxiliares
manuales inventados y con el catálogo/inventario previo de H1.2. Una consulta
`BEGIN READ ONLY` confirmó base local webjudicial PostgreSQL 17.11, sucursales
694/GUA, 695/MAZ y 696/QUE, y cero casos, demandados, grupos, actuaciones y contadores.
El inventario utilizado conserva su fecha de captura original; **no es una reserva
actual ni un plan válido para confirmar escrituras**.

| Resultado | Cantidad |
|---|---:|
| Expedientes reconocidos | 41 |
| Fichas vinculadas / pendientes | 36 / 13 |
| Actuaciones válidas H1.2 / pendientes / descartadas | 250 / 125 / 1 |
| Casos H2A bloqueados / en revisión | 35 / 6 |
| Conjuntos de demandados por revisar | 41 |
| Actuaciones H2A en revisión / omitidas | 375 / 1 |
| Registros listos para persistir | 0 |
| Intenciones de numeración preparadas | 3 |
| Escrituras ejecutadas | 0 |

Los 250 registros válidos del lector no son 250 actuaciones autorizadas para
persistir: falta aprobar autoría, alcance y preparación del caso padre. Los otros
125 continúan pendientes por H1.2. La fila sin descripción permanece omitida.

Nuevos conflictos detectados: 33 casos sin fecha de traslado (8 fechas válidas);
42 importes numéricos con más de dos decimales reales en OOXML: capital 3,
gastos administrativos 4 y mora 35. Se inspeccionaron tipos y escalas sin imprimir
valores. No se debe afirmar que esos saldos sean incorrectos: son incompatibles
con la escala del destino sin una decisión de precisión/redondeo. No se redondearon.
Esos 42 campos explican los 35 casos bloqueados. Hay además 127 campos destino
con fórmulas sin evaluar, 189 booleanos no reconocidos y 131 valores obligatorios
ausentes (incluye los 33 traslados). Son conteos de campos, no de personas ni de
expedientes distintos. Las fechas ambiguas de actuaciones siguen en H1.2.

Distribución H1.2 conservada: Guatemala 22 históricos válidos; Mazatenango 14
históricos y propuesta nueva 1 para hoja 1 fila 5; Quetzaltenango 4 históricos.
La fórmula de expediente de hoja 1 fila 19 continúa pendiente: refiere a un proceso,
no acredita un expediente. No se resolvieron las 13 fichas por coincidencia de nombres.

Informes: [resumen](docs/historico-h2a/resultado-original/resumen.txt),
[previsualización detallada](docs/historico-h2a/resultado-original/previsualizacion.csv),
[manifiesto](docs/historico-h2a/resultado-original/manifiesto.csv),
[evidencia H1.2](docs/historico-h2a/resultado-original/h12-evidencia.csv).
Coordenadas 1-based; hashes son referencias seudónimas, no datos anónimos imposibles
de correlacionar. Conservar el control de acceso a estos reportes.

## Configuración y reproducción

Por defecto `historical.migration.enabled=false`,
`historical.migration.h2a.enabled=false`, `historical.migration.dry-run=true` y
`historical.migration.h2a.writes-enabled=false`.
Para obtener el bean de planificación se necesitan ambas propiedades enabled=true.
Con dry-run=false o writes-enabled=true el contexto activado falla deliberadamente.
No existe configuración que habilite persistencia en H2A.

El CLI `backend/tools/HistoricalH2aPreview.java` es una herramienta offline explícita,
no un proceso automático. Acepta tres argumentos: ruta del original, carpeta del
catálogo/inventario de H1.2 y carpeta nueva de salida. Solo emite reportes controlados;
CREATE_NEW evita sobrescribir informes previos. No copia el original al repositorio.
La herramienta usa los IDs locales confirmados y no se debe reutilizar en otra base
sin revisión del catálogo. No permite ejecutar un lote ni proporciona credenciales.

Tras compilar backend y preparar el classpath de dependencias Maven, en PowerShell:

```powershell
javac -cp 'target/classes;target/legacy-review/lib/*' -d target/legacy-review tools/HistoricalH2aPreview.java
java -cp 'target/legacy-review;target/classes;target/legacy-review/lib/*' HistoricalH2aPreview `
  'C:\Users\Practicante2026\Downloads\Reporte de procesos judiciales.xlsm' `
  docs/historico-sucursales-registradas docs/historico-h2a/nueva-ejecucion
```

`target/legacy-review/lib` es el classpath local ya extraído, no una dependencia
versionada. Puede sustituirse por el classpath Maven equivalente. La herramienta
no inicia Spring Boot ni conecta a PostgreSQL.

## Pruebas y límites

Ejecutado Maven 3.10.0 instalado (misma versión del wrapper), Java 25, modo offline:

```text
mvn -o -Dtest=HistoricalMigrationTests,HistoricalReconciliationTests,HistoricalMigrationPlannerTests,CorrelativoProposalTests,HistoricalBatchPlannerTests verify
```

Resultado: **48 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS**.
H1 10; H1.1 9; H1.2 12 + correlativos 6; H2A 11.
Se probaron repetición determinista, recibos confirmados, cambios de origen,
inventario duplicado/ausente, cero frente a ausencia, coma decimal, precisión,
fechas ambiguas, fórmulas inertes, corrupción, ficha huérfana, XLSM/VBA inerte,
configuración desactivada y rechazo de escritura, continuidad MAX + 1,
agotamiento y guardas de reversión. Las advertencias del contexto fallido son
esperadas en las pruebas que intentan activar escrituras.
También se ejecutó el CLI contra el original: bytes idénticos al finalizar.
No se ejecutó el conjunto global de integración ni pruebas de concurrencia real,
confirmación, autenticación HTTP o reversión contra PostgreSQL. No se inició el
backend ni se aplicaron SQL de prueba a la base de desarrollo.

## Archivos de H2A y reversión exclusiva

Archivos nuevos bajo `src/main/java/com/ffdl/webjudicial/historico/`:
`config/HistoricalBatchConfig.java`, `dto/HistoricalBatchInputs.java`,
`dto/HistoricalBatchReport.java`, `service/HistoricalBatchPlanner.java`,
`service/HistoricalBatchSafety.java`, `service/HistoricalNumberingIntent.java`.
Prueba nueva `src/test/java/com/ffdl/webjudicial/historico/HistoricalBatchPlannerTests.java`.
Herramienta nueva `tools/HistoricalH2aPreview.java`; este documento y
`docs/historico-h2a/` con propuesta e informes. Único archivo previo modificado:
`src/main/resources/application.properties`, agregando las dos propiedades H2A.

Para desactivar, mantener historical.migration.h2a.enabled=false. Para revertir
solo el código de H2A, retirar exclusivamente los seis Java nuevos, la prueba,
herramienta y documentación H2A, y las dos propiedades con su comentario. Verificar
antes que no hayan recibido cambios posteriores. No restaurar globalmente
application.properties: contiene modificaciones previas. No usar reset/stash ni
borrar historico completo: allí están H1/H1.1/H1.2. No restaurar PostgreSQL ni el
Excel porque H2A no los modificó.

## Decisiones y riesgos pendientes

Revisar manualmente las fechas de traslado ausentes, la precisión de importes,
las fórmulas/booleanos, identidad y saldos individuales, catálogos faltantes,
autoría/alcance de actuaciones, estados y fichas pendientes. Aprobar propuesta
de ledger y estrategia de baja/compensación. Resolver el recálculo de importes
y sincronización del contador existente antes de implementar una confirmación.
Los sourceId basados en hoja/fila no justifican reasociar automáticamente un
archivo editado: mantener namespace estable y tratar cambios como revisión.
Siguiente paso recomendado: revisar estos resultados y decisiones; mantener
desactivadas todas las escrituras hasta una autorización específica posterior.

[Propuesta de esquema, transacción y reversión](docs/historico-h2a/PROPUESTA-ESQUEMA.md).
