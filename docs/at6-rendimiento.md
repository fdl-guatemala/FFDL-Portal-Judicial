# AT6 · Rendimiento de expedientes, documentos, H2B y Reportes

## Método

La referencia se tomó antes de cambiar cada ruta. La medición HTTP usa MockMvc,
PostgreSQL 17.11 desechable y el inicializador de integración existente.
Reutiliza el fixture de Reportes con 16,000 expedientes, 32,000 demandados y
32,000 documentos en ocho sucursales. Distribuye los documentos de una sucursal
en 25 categorías. Mide pronósticos con el primer número libre y con 1,650 números
ocupados, además de altas con 1, 10 y 50 demandados.

Cada mediana HTTP se calcula sobre cinco solicitudes después de un calentamiento.
Los bytes corresponden al JSON sin compresión. El contador de Hibernate registra
sentencias preparadas por JPA, incluidas las de autorización y escritura.
Las consultas directas de Reportes se examinan aparte con
`EXPLAIN (ANALYZE, BUFFERS)`. Para H2B, `pg_stat_statements` cuenta
solo las sentencias de comprobación de identidad. Los tiempos incluyen el
trabajo de la aplicación y pueden variar con la carga local.

| Escenario | SQL JPA antes → después | Mediana en ms antes → después |
| --- | ---: | ---: |
| A11 · Listado de 2,000 expedientes de una sucursal | 6 → 6 | 140 → 153 |
| A11 · Listado global de 16,000 expedientes | 6 → 6 | 557 → 554 |
| A12 · Documentos de una sucursal | 30 → 5 | 148 → 141 |
| A14 · Registro con 1 demandado | 24 → 24 | 88 → 75 |
| A14 · Registro con 10 demandados | 138 → 66 | 336 → 204 |
| A14 · Registro con 50 demandados | 1,598 → 226 | 2,386 → 760 |
| A15 · Pronóstico con el primer correlativo libre | 7 → 7 | 22 → 25 |
| A15 · Pronóstico con 1,650 correlativos ocupados | 1,657 → 7 | 2,135 → 25 |
| A16 · Vista consolidada de documentos, página 600 | 4 → 4, más conteo y página JDBC | 128 → 213 |

En A11, la consulta de referencia con proyección de dos columnas, filtro por
sucursal y correlativo, y 25 filas tardó 0.218 ms en PostgreSQL. Es una
medición del plan SQL acotado. Las solicitudes completas incluyen agregados,
autorización, mapeo y serialización. En A15, el nuevo plan tomó 1.656 ms
en el tramo denso. En A16, el conteo tomó 41.966 → 53.625 ms y la consulta de
página 93.815 → 116.010 ms. La vista normal conservó las dos consultas y el
JSON de 1,710 bytes. Esas muestras no demuestran una mejora de latencia en
una petición sin bloqueo.

## Cambios y decisiones

- **A11.** Una carga devuelve 1.25 MB por sucursal y 10.0 MB en alcance global
  solo para expedientes. El volumen crece aunque se mantengan seis sentencias.
  La consulta de referencia por sucursal con límite de 25 filas ilustra el
  beneficio potencial. Se conserva la paginación local durante AT6 porque
  Resumen y Actuaciones comparten listados y aplican búsquedas, relaciones y
  filtros sobre todo el alcance autorizado. Para trasladarlos al servidor
  conviene empezar por Resumen con un contrato aditivo que devuelva filas y
  total exacto, preserve los filtros y enlaces guardados y ordene de forma
  estable con el identificador como desempate.
  [AT6.1 · Implementación y comparación](at6.1-listados-paginados.md)
- **A12.** `DocumentoRepository.listarVisibles` carga la categoría en la
  misma consulta. Conserva las condiciones de sucursal y vínculo, el orden y
  los DTO. La relación por clave foránea es obligatoria en el esquema.
- **A13.** El plan de migración de cuatro unidades pasó de cuatro consultas
  de identidad a una. El primer plan HTTP tardó 288 ms antes y 529 ms después.
  Una sola observación por ejecución y una muestra de cuatro unidades permiten
  comprobar la reducción de sentencias. Para estimar la latencia a escala hace
  falta una muestra mayor. Cada sentencia usa hasta 128 candidatos y agrupa
  ledger, contador y colisiones de correlativo, expediente y proceso. El motor
  vuelve a consultar las claves al reconstruir el plan bajo el cerco.
- **A14.** El alta compuesta comparte las comprobaciones previas y posteriores
  al bloqueo del expediente. Valida que todos los DTO pertenecen al mismo
  expediente y verifica de nuevo la escritura tras guardar y hacer flush.
  Reutiliza el cálculo, guardado y auditoría del alta individual y construye la
  respuesta con las altas de la transacción. Conserva las versiones finales,
  Q350 de cobranza por persona y el rollback conjunto.
- **A15.** Una consulta resuelve el primer hueco desde el contador de la
  sucursal. Busca primero el número inicial con la restricción única existente.
  Recorre los ocupados en orden cuando requiere encontrar un hueco y calcula
  el siguiente número en `bigint` para detectar agotamiento. Los bloqueos y
  reservas vigentes siguen controlando altas, traslados e importaciones. Un salto
  puede resultar de reservas o de un tramo ocupado. La búsqueda parte del
  contador y deja atrás los números consumidos. Ante bajas externas se requiere
  reconciliar el contador con evidencia del mayor número emitido o reservado.
- **A16.** Vista previa reutiliza el presupuesto temporal de Reportes, de
  30 segundos por defecto. El timeout de transacción se propaga a las
  sentencias JDBC. La comprobación monotónica cubre el plazo entre etapas y el
  servicio responde 422 al agotarlo. Conserva la instantánea repetible, el
  conteo exacto, el orden y las páginas numeradas. El navegador conserva su
  cancelación existente. Cuando se corta la conexión HTTP, el plazo acota la
  consulta que siga en ejecución en el servidor. Con un presupuesto de un
  segundo, la referencia respondió HTTP 200 a los 1,597 ms tras liberar
  el bloqueo de la tabla. El código nuevo respondió 422 a los 1,131 ms con
  el bloqueo aún activo. Otra vista devolvió 200 tras liberar el bloqueo.
  La optimización por cursor
  queda pendiente de evidencia con páginas profundas y volúmenes operativos.

## Archivos de AT6

- Documentos y correlativos con `DocumentoRepository.java`,
  `CasoRepository.java` y `CorrelativoService.java`.
- Alta completa y alta de demandados con `RegistroExpedienteService.java`
  y `DemandadoService.java`.
- Planificación H2B con `HistoricalMigrationEngine.java`.
- Vista previa y presupuesto con `ReporteService.java` y
  `LimitesExportacion.java`.
- Verificación con `MedicionAt6PostgresTests.java`,
  `HistoricalDecisionRegistryPostgresTests.java` y `ConcurrenciaTests.java`.
- Informe AT6 y enlace en `auditoria-tecnica.md`.

## Reproducción

- Medición HTTP y planes desde `backend` con
  `mvnw.cmd -o "-Dat6.medicion=true" "-Dtest=MedicionAt6PostgresTests#registraConsultasBytesPlanesYPlazo" "-Dlogging.level.org.hibernate.SQL=WARN" test`.
- Medición H2B con el procedimiento de AT4, variables de laboratorio
  `FFDL_IMPORTACIONES7A_TEST=true` y `FFDL_IMPORTACIONES7B_TEST=true`,
  y 7E y 7F deshabilitadas para recorrer la migración. Seleccionar
  `HistoricalDecisionRegistryPostgresTests` y añadir `-Dat6.h2b.medicion=true`.
  La extensión de conteo se instala en el contenedor de esa ejecución.
- Registros locales bajo `backend/target`. La referencia está en
  `at6-medicion-base.log` y `at6-h2b-base.log`. El resultado está en
  `at6-medicion-final.log` y la repetición comparable de H2B en
  `at6-dirigidas.log`. Los planes incluyen tiempos, búferes y filas observadas.

## Verificación

| Suite | Resultado en AT6 | Referencia AT5 |
| --- | --- | --- |
| Backend · `mvnw.cmd -o verify` | 867 aprobadas, 36 omisiones condicionadas, cero fallos | 866 aprobadas, 35 omisiones |
| Angular | 828 aprobadas, 56 archivos | 828 aprobadas |
| Compilación Angular | Correcta con tres avisos de presupuesto SCSS | Mismos avisos |
| Medición dirigida | Una prueba aprobada, incluido el timeout bajo bloqueo y la recuperación | Nueva |
| Reportes · navegador, exportación, Excel y planes | 12 aprobadas en laboratorio | 12 aprobadas |
| Legacy · persistencia, evaluación y purga | 44 aprobadas | 44 aprobadas |
| Legacy · navegador, bloqueo, deriva y configuración | 29 aprobadas | 29 aprobadas |
| Legacy · HTTP | 8 aprobadas | 8 aprobadas |
| H2B · migración, reserva, rollback y carrera | Una prueba aprobada | Una aprobada |
| H2B · configuración combinada, integrantes y resolución | Una prueba aprobada | Una aprobada |

La revisión de la suite dirigida detectó que el alta individual leía el
DTO antes de autorizar la escritura. Se restauró la comprobación de
autorización antes de acceder al DTO. La repetición aprobó los 126 casos de
`AutorizacionSucursalTests`, incluidos lectores y vista previa de admin.
La suite de concurrencia aprobó 36 casos. La prueba nueva verifica que la
previsión elige el primer hueco de la sucursal y descarta números por debajo
del contador. El caso de medición optativo explica la omisión adicional de
la suite general y se ejecutó por separado.

El laboratorio de Reportes conservó 49,984 filas y 499,860 celdas en el
escenario mixto. El pico fue de 668.2 MiB frente a 664.1 MiB en AT5, con el
mismo límite de 2,304 MiB.

El laboratorio Legacy reutilizó el procedimiento AT4–AT5 con loopback,
PostgreSQL desechable, `tmpfs`, fixtures de solo lectura y TLS temporal.
Se comprobó el retiro de su contenedor.
La ventana de revocación A08 reapareció con las mismas ocho observaciones
del escenario 3E.3. Es una incidencia preexistente.
[AT4 · Problema funcional pendiente](at4-verificacion-suites.md#problema-funcional-pendiente)

El laboratorio H2B reutilizó la verificación previa de puerto local, nombre de
base aleatorio y versión de PostgreSQL. El laboratorio de Reportes emplea el
inicializador de Testcontainers del proyecto. AT6 no agrega índices ni
migraciones y las conexiones de las pruebas se limitaron a sus instancias
sintéticas.

Registros adicionales en `backend/target/at6-backend.log`,
`at6-angular.log`, `at6-angular-build.log`, `at6-reportes.log`,
`at6-h2b-unidades.log` y `at6-legacy-*.log`.
