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
   Confirmar libre y reservado cada correlativo, cotejar registros
   preexistentes y aprobar el conjunto exacto de casos y actuaciones.
   Guardar el SHA-256, ID del plan, actor y UUID de solicitud antes de
   confirmar. El motor revalida el plan dentro de la transacción.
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
