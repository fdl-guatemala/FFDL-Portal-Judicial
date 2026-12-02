# Cierre técnico de Importaciones H2B

**Estado operativo: NO-GO.** Las pruebas de escritura son de laboratorio,
con PostgreSQL 17 desechable y libros sintéticos. El Excel histórico se
evaluó sin conectar a PostgreSQL. Su SHA-256 antes y después fue
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.

## Cobertura del Excel

El DRY-RUN usa la captura y las validaciones de origen del motor actual.
Identificó 41 expedientes en la hoja 1, filas 2–42. Hay 31 con un demandado
reconocido, nueve con varios y uno de composición indeterminada. Hay
**0 expedientes listos para escribir**. Los controles de destino se
mantuvieron sin acreditar, ya que requieren el destino autorizado.

| Unidades afectadas | Bloqueo y evidencia necesaria |
|---|---|
| Hoja 1, filas 2–42 | Se requiere aprobación de las referencias de juzgados, oficiales, tipos de garantía y tipos de juicio contra registros vigentes. Cotejar también el manifiesto de sucursal, la decisión de grupo cuando corresponda y el inventario de origen, correlativos, expedientes y procesos del destino. |
| Hoja 1, fila 5 | El correlativo en `resumen!A5` tiene formato de fecha. H2B conserva el valor almacenado y bloquea la fila con `CORRELATIVE_UNVERIFIED` y `CORRELATIVE_DATE_FORMAT`. Hace falta acreditar el correlativo con la fuente primaria. La fila sigue en el lote de 23 candidatos para revisión. |
| Hoja 1, filas 2, 3, 4, 12, 14, 15, 22, 25 y 40 | Hace falta acreditar la identidad y seis bases de cada integrante y conciliarlas con los componentes del expediente. Los importes propuestos por reparto en H2A no son esa evidencia. |
| Hoja 1, fila 19 | Identificador de origen no válido para escritura y fórmula de demandados que apunta a una ficha sin asociación verificada. También hay fórmulas en juzgado y oficial. Se necesitan el identificador cotejado, la lista de integrantes vinculada al expediente y las dos referencias acreditadas a partir de evidencia primaria. |
| Hoja 1, filas 6, 23, 24 y 30 | Total histórico discrepante. Se requieren bases y total conciliados, o una explicación aprobada que sustente las diferencias. |
| Hoja 1, fila 29 | Monto de demanda inválido. Hace falta cotejar su importe original y su precisión con la fuente judicial. |
| Hoja 1, fila 31 | Costas con caché contradictoria. Se requiere la base de costas acreditada y la conciliación del total. |

El detalle de cada caso conserva hoja, fila y origen SHA-256, y enumera
los controles pendientes. Con la regla confirmada por el propietario,
`X` se interpreta como verdadero y una celda vacía en una columna presente
como falso. Se conserva el criterio de vacío del lector, incluidos textos
compuestos solo por espacios, y los booleanos nativos conservan su valor
explícito. `N/A` se interpreta como `NO_APLICA` y proyecta `false` en
el destino. La auditoría conserva el literal y su interpretación,
distinta de una celda vacía o de un booleano negativo. Las fórmulas
y otros literales sin una regla aprobada siguen pendientes.
`Archivado` y `Transacción` se inicializan en `false` al crear expedientes
mediante H2B, incluso cuando el libro omite esas columnas. Se conserva la
evidencia original de cualquier columna presente. Una marca no reconocida
en una columna presente sigue en revisión. El estado procesal se decide
por separado mediante la correspondencia de su propio catálogo.

**41 de 41 expedientes superan la validación de marcas**, frente a 39 con
la regla anterior. Las celdas `Z2`, `AA2` y `AA8` conservan el literal
`N/A` con interpretación `NO_APLICA`. El conteo de expedientes listos
para escribir sigue en **0**.

El DRY-RUN registra la huella del Excel, la hoja, la fila, la columna, el
tipo y la huella del original, además del valor interpretado. Los literales
reconocidos se conservan en Base64 y el libro original conserva las celdas
completas. H2A registra por separado la huella original y la del valor
aplicable a la importación. En H2B, la auditoría del lote conserva las
marcas originales y sus coordenadas junto con los valores aplicados.
[Expedientes](importaciones-h2b-dry-run/expedientes.csv) ·
[Procedencia de catálogos](../backend/docs/historico-h2a.10/resultado-final/catalogos-procedencia-h2a8.csv) ·
[Marcas por celda](importaciones-h2b-dry-run/marcas.csv) ·
[Resumen de marcas](importaciones-h2b-dry-run/resumen-marcas.txt).

De las 376 filas de actuaciones, 250 tienen expediente asociado y
carecen de autoría acreditada. Otras 119 requieren una asociación
verificada, dos de ellas también con fecha inválida. Seis filas asociadas
requieren fecha válida. La fila 11 de la hoja 29 quedó omitida de la
lectura histórica por falta de descripción y H2B la trata como evidencia
pendiente. Para importar una actuación se requiere vínculo al expediente,
autor histórico, fecha válida y descripción acreditada. Las 13 fichas
huérfanas se identifican en el inventario. Las 376 capturas tienen contenido
conservable dentro de los límites de 7D, sujeto a la clave y a que se confirme
una ejecución apta en un destino autorizado.
[Actuaciones](importaciones-h2b-dry-run/actuaciones.csv) ·
[Fichas](importaciones-h2b-dry-run/hojas.csv).

Para reproducir el DRY-RUN, compilar el backend y
[`HistoricalH2bDryRun.java`](../backend/tools/HistoricalH2bDryRun.java)
con Java 25 y el classpath de sus dependencias. Ejecutar la clase
`com.ffdl.webjudicial.historico.service.HistoricalH2bDryRun` con la ruta del
Excel y un directorio de salida nuevo. El programa no abre una conexión,
no evalúa macros o fórmulas y exporta coordenadas, estados y huellas.
Dos lecturas del Excel devolvieron resultados idénticos byte a byte.
El ensayo del lector y los planificadores se hizo en seco, con la misma
huella del libro antes y después.

La verificación de correlativos obtuvo 21 pruebas aprobadas. El ensayo en
PostgreSQL desechable comprobó que el plan bloquea una celda con formato de
fecha aunque su serial esté libre y dentro del contador M3. Se conserva el
valor original y su coordenada. La nueva lectura del Excel histórico cambió
solo los bloqueos de la fila 5 y conservó los diagnósticos de actuaciones,
hojas y marcas.

La verificación de `NO_APLICA` obtuvo 210 pruebas aprobadas y cuatro
omitidas con H2B desactivado. Incluyó la regresión del alta manual con
datos sintéticos en PostgreSQL 17 desechable.

La verificación de la inicialización obtuvo 210 pruebas aprobadas y tres omitidas. Las pruebas
en PostgreSQL 17 desechable comprobaron ambos valores iniciales y la
ausencia de un estado procesal inferido, con columnas ausentes y con
`X` como dato de origen. También verificaron la conservación de los casos
preexistentes y de la evidencia de auditoría con permisos de solo inserción.
La regresión 7B–7E sin la propuesta 017 también pasó.

## Suite general y defectos corregidos

La suite general pasó de 27 incidencias a 24. Se mantuvieron las aserciones
anteriores. Con la prueba adicional hubo 886 casos, con siete fallos,
17 errores y 34 omitidos.

| Casos de la línea base | Causa y resultado |
|---|---|
| 1 · Cambio de grupo por editor | La edición consultaba el destino antes de exigir permiso para cambiar la vinculación. Ahora adoptar un grupo existente, reemplazar o desvincular un grupo exige Admin en edición. El grupo omitido se conserva y la asociación de un grupo nuevo a un caso sin grupo mantiene su autorización. |
| 1 · Nombre de grupo | La validación aceptaba un nombre formado únicamente por espacios. Ahora se rechaza si se proporciona ese valor. |
| 1 · Arranque general | El contenedor compartido agotaba conexiones con la caché de contextos Spring (SQLSTATE 53300). El pool se acotó solo en el classpath de pruebas y el arranque pasó en la suite general. |
| 15 · Lecturas de documentos | Los fixtures crean entidades con FK de categoría y la asociación JPA sigue nula en el contexto de prueba. La conversión a DTO intenta leer su nombre. H2B no escribe documentos. |
| 6 · Contrato HTTP de documentos | Los `POST` antiguos envían JSON al endpoint multipart y los `PUT` omiten la categoría obligatoria. Las rutas devuelven 415 o 400, respectivamente, antes de alcanzar las aserciones esperadas. |
| 2 · Fixture de migración 002 | El INSERT de prueba omite `categoria_id` en el esquema actual que lo exige. Falla al preparar los datos, antes de ejecutar 002. |
| 1 · Costas del alta manual | La prueba aislada espera cálculo porcentual sin dato. El contrato HTTP vigente usa Q500 cuando se omiten las costas. Cambiarlo reprodujo tres regresiones de alta. H2B conserva las bases explícitas y mantiene el contrato histórico. |

La verificación dirigida sobre la versión final obtuvo 229 aprobadas y tres
omitidas, con cero fallos o errores. Con PostgreSQL 17 desechable se
ejercitaron expedientes individuales, varios demandados con importes
distintos, grupos nuevos y existentes acreditados y revisión de actuaciones
pendientes. Las pruebas también verificaron autorización, continuidad,
idempotencia, concurrencia, auditoría y reversión. La ejecución separada
7B–7E sin la propuesta 017 pasó.

## Equivalencias explícitas de catálogos

El registro 7A reutiliza la propuesta, las celdas, el evento y la auditoría de
decisiones. Para las celdas de un literal histórico sin candidato por
normalización, un Admin fuera de vista previa puede enviar `PROPOSE` al
endpoint de decisiones existente. Además de `destinationId`, los
`cellIds` acreditados y el motivo, envía el objeto `equivalence` con
`destinationName` (nombre exacto del registro vigente) y `evidenceSha256`
(SHA-256 del documento de acreditación custodiado). El nombre y el ID deben
coincidir en el catálogo de la referencia. El motivo y la huella deben
caber juntos en el límite de 300 caracteres del evento.

El registro conserva la huella del libro y del literal, las coordenadas
asociadas a la sucursal, la huella del registro de destino, la generación
y la revisión. En el evento `PROPOSED` se conserva la huella del documento
presentado. El Admin verifica el documento custodiado antes de enviar
`APPROVE` para la misma propuesta, destino y conjunto de celdas.
La revocación y el rechazo de una equivalencia también requieren Admin.
El sistema exige la referencia al documento en el registro. Su revisión
documental corresponde a la autoridad que aprueba.

La propuesta y su aprobación se comprueban bajo los bloqueos existentes.
Si el origen tiene uno o varios candidatos por normalización, el flujo
ordinario gobierna la resolución. Una equivalencia explícita también se
bloquea si el destino falta, su nombre tiene variantes ambiguas o si para
el mismo literal, catálogo y libro se intenta registrar otro destino en
conflicto. Durante la preparación y, otra vez, dentro de la transacción de
H2B, se verifica el estado aprobado, la revisión, la huella del catálogo y
la huella del destino vigente. La auditoría del lote vincula la celda y el
literal original con la referencia de la decisión y el ID aplicado.

El mapa privado de los primeros 23 expedientes aporta 23 celdas judiciales
para este flujo y 69 para el flujo ordinario. Los IDs de un laboratorio
solo son válidos allí. Para el uso posterior debe acreditarse el destino,
obtener sus IDs y registrar las decisiones con sus celdas en ese destino.
Se utiliza la API existente. El formulario actual de Angular sigue
ofreciendo las correspondencias por normalización.

El ensayo utilizó PostgreSQL 17.11 desechable con el esquema consolidado.
El libro de prueba conservó las 92 celdas de catálogo y sus coordenadas del
mapa privado y usó expedientes y demandados sintéticos. Se acreditaron 19
destinos con IDs generados en esa base. El registro aprobó y H2B revalidó
las 23 celdas explícitas y las 69 ordinarias. La ejecución sintética
comprobó los 92 IDs aplicados y el literal, la celda y la decisión en la
auditoría. El ensayo rechazó destinos inexistentes o ambiguos y propuestas
contradictorias o de un rol no autorizado. Un cambio de nombre en el
catálogo invalidó la aplicabilidad de la decisión. Se verificó la huella
del Excel histórico antes y después.

La verificación dirigida con la regresión 7F completó 206 pruebas, con
203 aprobadas y tres omitidas por sus condiciones de entorno. La
regresión 7B–7E con expedientes sintéticos y sin la propuesta 017 también
pasó. La verificación separada del registro 7A y del mapa íntegramente
sintético aprobó sus dos pruebas. Este cambio usa el esquema del registro
7A existente.

## Alcance exacto del primer lote de 22

El artefacto local `backups/historico-catalogos/primer-lote-22-h2b/alcance-autorizado-primer-lote-22.json`
se derivó de `decisiones-propietario.json`. Cada referencia se cotejó con
el SHA-256 del Excel y con la coordenada de origen. La fila 5 de Mazatenango
queda fuera mientras no se acredite su correlativo. El manifiesto autoriza
22 expedientes, 22 demandados, 147 actuaciones en cola cifrada, cero
actuaciones para importar y cero grupos. Cada expediente requiere su
acreditación individual y la decisión `SIN_GRUPO`. Se preservan las
decisiones de catálogo y la evidencia original.

El campo `migration` de la entrada del libro en
`historico.preview.branch-scope.manifest` contiene los conjuntos exactos
`cases`, `queuedActions`, `importedActions` y los valores `parties`,
`groups` y `partyProofRequired`. El tamaño de cada conjunto determina el
conteo autorizado correspondiente. Los orígenes usan el SHA-256 de
`huella:case:hoja:fila` o `huella:action:hoja:fila`. El archivo local entrega
el SHA-256 y el objeto `migration`. La entrada se completa con `summary`
y `branches` acreditados en el destino bajo el manifiesto existente. Los
IDs y códigos de sucursal del laboratorio son propios de esa base.

H2B incluye únicamente los orígenes autorizados. Una actuación vinculada
a un expediente fuera del alcance tampoco puede entrar por aparecer en
la lista. Si cambia el conjunto de unidades elegibles, el número de
demandados o grupos, o el destino previsto de una actuación, el motor
rechaza el plan completo con `MIGRATION_SCOPE_MISMATCH`. El SHA-256 y el
alcance se incorporan al ID del plan. El motor vuelve a calcular el plan
después de tomar los bloqueos de autorización, sucursales, catálogos,
autoría, correlativos, casos y acreditaciones instaladas. Un libro sin
alcance configurado permite diagnóstico y bloquea cualquier ejecución
nueva con `MIGRATION_SCOPE_REQUIRED`.

### Reserva M3 y auditoría

El error PostgreSQL `42501` ocurrió al confirmar el `PUT` de M3. Hibernate
comparó la instantánea del JSON de auditoría con un mapa que contenía un
valor `Long` y programó un `UPDATE` de la entrada recién insertada. La
entidad `Auditoria` se declaró inmutable. La auditoría sigue siendo de
solo inserción y comparte transacción con la reserva; un fallo al
insertarla revierte el contador.

En el laboratorio se comprobó `PUT /api/sucursales/{id}/correlativo` con
un Admin y el valor `anterior` obtenido por `GET` o por el contrato de
inicialización de M3. El rol de aplicación tuvo `SELECT` en
`correlativos_sucursal`, `INSERT (sucursal_id, siguiente)` y `UPDATE
(siguiente)`. En `auditoria` tuvo `SELECT` e `INSERT`. Los permisos de
escritura de M3 se limitaron a la tabla del contador y a insertar su
evento. El Admin de la aplicación sigue siendo obligatorio para el `PUT`.

### Resultado del ensayo

En PostgreSQL 17.11 desechable, la API M3 reservó las tres sucursales y
registró tres eventos. Se cotejaron 19 destinos de catálogo y 88 celdas
aprobadas para las unidades del lote. Antes de confirmar, el ensayo
encontró 22 unidades elegibles y cero escrituras judiciales. La
confirmación con datos sintéticos produjo 22 expedientes, 22 demandados,
147 actuaciones en cola cifrada, cero actuaciones importadas y cero
grupos. Los orígenes persistidos coincidieron con los dos conjuntos del
manifiesto sintético. El reintento con el mismo UUID devolvió el mismo
recibo sin duplicar registros.

El ensayo excluyó una fila ajena y una actuación adicional vinculada a un
expediente seleccionado. Rechazó cambios en la huella y el ID del plan,
el paso de una actuación de la cola a importación y una confirmación
mientras concurría una escritura M3. Se verificaron el rechazo de M3 a
un rol sin autorización, el conflicto de versión del contador y la
reversión por fallo de auditoría. Un fallo de auditoría al final de H2B
revirtió los expedientes, demandados y la cola del intento sintético.
La verificación completa del backend con la regresión 7F registró 923
pruebas aprobadas y 37 omitidas por las condiciones de ejecución. La
regresión separada de la cola y su resolución en 7B–7E también pasó.

En `backups/historico-catalogos/primer-lote-22-h2b/`,
`simulacion-alcance-m3.json` contiene el resultado y la matriz sintética.
`cotejo-alcance.json` acredita, mediante lectura local del original, que
los orígenes corresponden a los expedientes exactos y que las 147 fuentes
son recuperables. El cotejo del original se hizo sin conexión a una base
de datos. La ejecución operativa sigue en **NO-GO**.

## Procedimiento para una futura ejecución autorizada

1. **Aprobar destino y alcance.** Negocio Judicial valida los bloqueos y el
   sustento por unidad. Seguridad autoriza al Admin ejecutor sin vista previa, la autoridad
   que carga evidencia y sus permisos. Operaciones acredita destino,
   manifiesto de sucursales, generación externa, custodia de la clave de
   pendientes y artefacto autorizado. El perfil actual y las propuestas
   013–017 solo admiten el laboratorio, incluso si se activa el interruptor.
   La autorización operativa requiere un artefacto y un destino revisados.
2. **Respaldar y ensayar.** Verificar la recuperación de un respaldo coherente
   de expedientes, grupos, demandados, actuaciones, auditoría, contadores,
   registros de decisiones, recibos y pendientes. Custodiar por separado
   la clave que descifra pendientes y la generación de continuidad. Ensayar
   restauración y conciliación en aislamiento. Acordar la ventana de
   ejecución y las escrituras concurrentes que se suspenderán.
3. **Cerrar el plan.** Verificar hash del libro, generación y revisión,
   destino por sucursal, permisos vigentes, catálogo y acreditaciones.
   Configurar el alcance con el manifiesto bajo custodia. Consultar M3
   por sucursal y reservar mediante su `PUT` con comparación de `anterior`.
   Verificar el recibo de la API y el evento de auditoría, luego comprobar
   que cada número histórico esté libre y quede por debajo de `siguiente`.
   Cotejar el inventario de origen del destino y exigir el plan sin bloqueos
   con los cinco conteos autorizados. Guardar el SHA-256, ID del plan,
   actor y UUID de solicitud antes de confirmar. El motor revalida el
   plan dentro de la transacción.
4. **Conciliar el resultado.** Consultar el recibo con el mismo actor y
   UUID. Para `COMPLETED`, cotejar orígenes, IDs, conteos, importes,
   actuaciones pendientes y auditoría. Ante timeout o resultado
   indeterminado, consultar recibo y registros de origen antes de emitir
   otra solicitud. Repetir el mismo UUID y plan recupera el resultado
   registrado dentro de la misma generación. Para un `FAILED` confirmado,
   verificar la reversión, corregir la causa, recalcular el plan y usar
   un UUID nuevo.
5. **Recuperar con continuidad.** Suspender la ejecución si divergen recibo,
   registros, auditoría o clave. Conservar evidencia y suspender los permisos
   antes de una restauración autorizada. Volver a acreditar el destino
   restaurado y rotar la generación fuera del respaldo. Conciliar con el
   inventario previo antes de cualquier reintento. Una ejecución confirmada
   requiere recuperación o compensación autorizada, sin borrar ni
   reasignar registros judiciales como método de reintento.

[Autorizaciones y continuidad](importaciones-6c-autorizacion-operativa.md) ·
[Contrato de laboratorio 7F](importaciones-7f-integrantes-y-creditos-grupales.md).
