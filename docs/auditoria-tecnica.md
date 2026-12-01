# Auditoría técnica del Portal Judicial

Esta auditoría conserva la línea base de A01–A26. La clasificación vigente,
la evidencia de cierre y los requisitos de despliegue están en
[AT8 · Cierre de la auditoría técnica](at8-cierre-auditoria.md).

**Fecha** 30 de noviembre de 2026, Guatemala. **Referencia** `19b5a5f` y los cambios locales de M1, M2 y M3 presentes al iniciar la revisión. Legacy, H2B y Reportes se revisaron sobre la implementación disponible. El alcance de este documento es diagnóstico.

## Resumen ejecutivo

La prioridad es cerrar la edición de metadatos internos de archivos, acordar la matriz efectiva de permisos de catálogos, unificar los importes que ve el usuario y reducir el riesgo de reenviar un alta ya confirmada. La revisión detectó riesgos de seguridad por inspección del código y diferencias financieras demostrables mediante sus reglas y fixtures. No se confirmó exposición de archivos fuera del alcance autorizado en un entorno desplegado. Los hallazgos incluyen seis de gravedad alta, 16 media y cuatro baja. No se acreditó un hallazgo crítico.

El diseño actual ya tiene piezas que conviene conservar. Spring Boot autoriza por sucursal, la asignación ordinaria de correlativos participa en la transacción del expediente, H2B vuelve a verificar su plan bajo bloqueo y Reportes usa columnas permitidas, parámetros JDBC y un presupuesto de exportación. Los cambios recomendados se concentran en los límites de cada módulo y en los contratos entre capas.

### Método y trazabilidad

- Lectura de `AGENTS.md`, `frontend/AGENTS.md`, fuentes Java y Angular, SQL, contratos, documentación de entregas y tests. Comparación con `git diff` y `git show HEAD` para separar el árbol de trabajo de la línea base.
- TypeScript con `tsc --noEmit --noUnusedLocals --noUnusedParameters` para producción y pruebas. Inventario de tamaños y búsqueda de ventanas iguales de seis líneas normalizadas con al menos 175 caracteres, en archivos diferentes. Las 16 ventanas Java y 43 Angular son candidatos solapados, no un conteo de defectos. Se revisaron las coincidencias que afectan comportamiento o mantenimiento.
- Revisión léxica de imports Java y revisión de referencias bytecode con `jdeps`. Este alcance encuentra usos directos. La carga reflexiva y la autoconfiguración se evalúan aparte.
- Compilación y pruebas con las dependencias ya instaladas. Los datos de integración proceden de PostgreSQL desechable. El alcance no incluye datos reales, carga de producción, un escaneo CVE en línea ni una revisión de los controles del proxy o de la infraestructura desplegada.
- Referencias abreviadas en las ubicaciones. `B/` corresponde a `backend/src/main/java/com/ffdl/webjudicial/`, `F/` a `frontend/src/app/`, y `T/` a `backend/src/test/java/com/ffdl/webjudicial/`. Los rangos se refieren a la versión del archivo revisada.

## Prioridad 1 · Seguridad, integridad e importes

La ejecución posterior de AT1 se documenta por separado. Las líneas y los
resultados de esta auditoría corresponden al estado anterior a AT1.
[AT1 · Documentos y permisos de catálogos](at1-documentos-permisos.md)

La implementación posterior de A03, A04 y A20 se registra en
[AT2 · Cálculo financiero](at2-calculo-financiero.md).

La implementación posterior de A05, A07 y A26 se registra en
[AT3 · Registro, correlativos y auditoría](at3-registro-correlativos-auditoria.md).

La verificación y los cambios de A24 y A25 se registran en
[AT4 · Contratos y estabilidad de las pruebas](at4-verificacion-suites.md).

Los cambios y las decisiones de conservación de A17–A19 y A21–A23 se
registran en [AT5 · Consolidación técnica](at5-consolidacion-tecnica.md).

Las mediciones sintéticas, optimizaciones y decisiones de A11–A16 están en
[AT6 · Rendimiento](at6-rendimiento.md).

A11 se resolvió posteriormente en
[AT6.1 · Listados paginados](at6.1-listados-paginados.md).

La resolución de A08 y A10 y los requisitos confirmados para A09 están en
[AT7 · Revocación, M4 y entrega de Reportes](at7-seguridad.md).

### A01 · Alta · Metadatos internos de archivos modificables

- **Ubicación** `B/documentos/dto/DocumentoDto.java:8–18`, `B/documentos/service/DocumentoService.java:106–110, 155–181, 216–219`, `B/documentos/controller/DocumentoController.java:44–67`, `B/documentos/service/DocumentoStorageService.java:48–55, 103–112`, `database/DB_judicial.sql:156–172`.
- **Evidencia** El PUT acepta y persiste `ruta`, `tipo` y `tamanoBytes`. El GET devuelve `ruta`. La descarga autoriza la fila de documento, pero abre el UUID que esa fila referencia en un almacenamiento compartido. Comprobar el formato del UUID protege la ruta del filesystem y deja abierta la reasignación de un objeto conocido entre registros. El tipo persistido también se usa directamente al servir en línea. Es un riesgo estático confirmado en el contrato preexistente. El impacto efectivo depende del acceso al identificador del objeto y de cómo se sirve el contenido.
- **Propuesta** Usar un DTO de actualización de metadatos públicos. Mantener inmutables el identificador de almacenamiento, el tipo detectado y el tamaño. Reutilizar `DocumentoStorageService` para resolver objetos generados por el servidor y comprobar el vínculo autorizado. Revisar el servicio en línea con la lista de tipos admitidos.
- **Riesgo** Alto. Clientes antiguos pueden enviar campos de transporte en PUT y puede haber rutas históricas sin UUID. Probar carga, lectura, edición y aislamiento entre sucursales antes de retirar campos de respuesta.

### A02 · Alta · Permisos de catálogos más amplios que la política escrita

- **Ubicación** `AGENTS.md:157–158`, `B/config/SecurityConfig.java:102–113`, `B/auth/security/AccesoExpedientes.java:45–59`, `F/core/services/permissions.ts:25–43`, `T/auth/SolicitudesPresentacionTests.java:103–119`.
- **Evidencia** AGENTS reserva la escritura de catálogos a Admin. HTTP y Angular permiten creación o edición de algunos catálogos a Asistente y Asesor legal, incluidos juzgados, oficiales, categorías de documentos y tipos. Parte de la suite afirma esa capacidad. Es una discrepancia preexistente y consistente entre varias capas, no evidencia de que Angular por sí solo eluda el backend.
- **Propuesta** Acordar una matriz por recurso y operación. Implementar la decisión en `AccesoExpedientes` y sus matchers, reflejarla en `permissions.ts` y compartir casos de prueba parametrizados entre HTTP y las capacidades visibles.
- **Riesgo** Alto. Endurecer sin validar la excepción funcional podría cortar el flujo operativo y ampliar permisos podría modificar catálogos globales desde una sucursal.

### A03 · Alta · La vista previa de costas difiere del valor persistido

- **Ubicación** `F/features/casos/registro/importe-calculado.ts:14–26`, `F/features/casos/registro/demandado-form.ts:77–88`, `F/features/casos/registro/registro-form.ts:121–137`, `B/demandados/service/DemandadoService.java:115–129`, `B/demandados/service/CalculoFinanciero.java:37–48`, `T/auth/DemandadoServiceTests.java:133–139`.
- **Evidencia** Angular anticipa el mayor entre Q500 y 10 % del saldo. Si el usuario no toca costas, el payload envía `null` y el alta real aplica Q500. Con capital Q5,000.10 y los demás conceptos editables en cero, la previsión de costas es Q500.01 y el servidor registra Q500.00. M1 conserva esa diferencia de HEAD. La prueba de servicio que espera Q500.01 falla en la suite.
- **Propuesta** Acordar cuál es la regla vigente para el alta ordinaria, diferenciarla de cualquier regla histórica y alinear `CalculoFinanciero` con la vista previa y las pruebas de contrato. Mantener la edición de importes explícitos y cubrir bases por encima del umbral.
- **Riesgo** Alto. Cambiar la función Java global puede modificar H2B y la interpretación de históricos. Priorizar el contrato de alta y conservar los importes ya registrados.

### A04 · Alta · El resumen y la ficha usan definiciones distintas de total

- **Ubicación** `B/casos/repository/CasoRepository.java:16–32`, `B/demandados/dto/DemandadoDto.java:25–26`, `B/demandados/service/CalculoFinanciero.java:51–55`, `F/features/casos/case-summary.ts:109–113, 153–160`, `T/auth/AutorizacionSucursalTests.java:853–875, 928–948`.
- **Evidencia** El SQL suma componentes y convierte desconocidos en cero. El DTO usa el saldo almacenado y devuelve total desconocido si falta saldo o costas. El fixture con capital Q100, saldo histórico Q777 y costas Q33 da Q810 en la ficha. Con los demás conceptos en cero, el SQL del resumen da Q133. Es una divergencia preexistente que M1 hace más visible al combinar cifras nuevas e históricas.
- **Propuesta** Definir el significado del total por expediente, incluida la regla si uno de varios demandados tiene saldo desconocido. Usar el mismo criterio de `CalculoFinanciero.total` en el agregado SQL y una prueba que compare ficha, resumen y datos exportados con históricos divergentes y nulos.
- **Riesgo** Alto. Cambian totales visibles y ordenamientos. Resolver explícitamente si un total parcial puede mostrarse y preservar la distinción entre cero y dato desconocido.

### A05 · Alta · Alta incierta y reenvío tras errores 5xx

- **Ubicación** `F/features/casos/registro/registro.ts:323–359`, `F/features/casos/edicion/record-editor.ts:475–487`, `F/features/actuaciones/actuacion-editor.ts:280–298`, `B/casos/service/RegistroExpedienteService.java:32–58`, `database/DB_judicial.sql:67–107`.
- **Evidencia** Registro bloquea el reenvío si el estado es 0. Una respuesta 502 o 504 deja el formulario listo para volver a confirmar. Si el servidor confirmó la primera transacción y se pierde la respuesta por un intermediario, la segunda alta puede recibir otro correlativo válido. La clave única del correlativo no identifica el mismo trámite. Los editores ya tratan los 5xx como resultado incierto. El riesgo existía antes de M3.
- **Propuesta** Reutilizar el tratamiento de incertidumbre de los editores en Registro y consultar el resultado por sucursal antes de permitir otro envío. Si negocio requiere reintentos seguros ante pérdida de respuesta, evaluar un identificador de solicitud con recibo y tomar como referencia el patrón de H2B.
- **Riesgo** Medio. Tratar todos los 5xx como inciertos puede añadir una comprobación a fallos que sí revirtieron. Evitar inferir confirmación por coincidencias de nombre o número de referencia.

### A06 · Media · El archivo queda fuera de la transacción SQL

- **Ubicación** `B/documentos/service/DocumentoService.java:77–105, 141–151`, `B/documentos/service/DocumentoStorageService.java:34–45`, `B/auth/service/SesionService.java:63–75`.
- **Evidencia** La carga crea el archivo antes de persistir. El `catch` elimina el archivo si falla el cuerpo del método. Un fallo de commit después del retorno o una detención del proceso puede dejar una copia sin fila. La E/S ocurre después de bloquear relaciones. Es un riesgo preexistente inferido del límite transaccional.
- **Propuesta** Reusar `DocumentoStorageService` y el patrón local de `TransactionSynchronization` para compensar un rollback, y medir el tiempo bajo bloqueo. Preparar una conciliación conservadora para fallos de proceso si se confirma la necesidad operativa.
- **Riesgo** Medio. La limpieza debe comprobar la propiedad del archivo y el estado de la transacción. Verificar primero el fallo de commit inducido en un entorno desechable.

### A07 · Media · El historial del contador tiene límites y el traslado puede saltar un rango

- **Ubicación** `B/correlativos/service/CorrelativoService.java:40–68, 84–100`, `B/casos/service/CasoService.java:206–238`, `B/historico/service/HistoricalMigrationEngine.java:221–237`, `database/proposals/014_importaciones_motor_h2b_laboratorio.sql:65–79`, `T/concurrencia/ConcurrenciaTests.java:244–272`.
- **Evidencia** M3 bloquea ambos contadores y los avanza si un correlativo trasladado supera su mínimo. Se verificó un traslado de 400 con ambos siguientes en 401. Un traslado legítimo con un correlativo muy alto puede hacer un salto similar. La protección ordinaria cubre asignaciones consumidas y el contador nunca retrocede por API. H2B admite históricos verificados por debajo del mínimo cuando la fila está libre. Un borrado directo fuera del portal puede volver indistinguible una ausencia histórica de una fila eliminada.
- **Propuesta** Confirmar la política de saltos y preservar la reserva explícita de H2B. Reutilizar el cerco y la comprobación del plan. Incluir una conciliación con la auditoría antes de importar sobre una base con bajas externas conocidas y probar el límite de enteros y el traslado con un correlativo atípico.
- **Riesgo** Alto si se reordena el bloqueo o se reabren números consumidos. Las altas simultáneas y la espera ante el cerco pasaron. El salto de rango es un efecto nuevo de M3, no una colisión reproducida.

### A08 · Media · Revocación de autorización y guardado Legacy pueden cruzarse

- **Ubicación** `B/legacy/service/LegacyPreparacionService.java:39–95`, `B/legacy/service/LegacyPreparacionAcceso.java:28–51`, `B/legacy/config/LegacyPreparacionConexionConfig.java:19–75`, `database/proposals/012_legacy_bloqueo_lote.sql:44–67`.
- **Evidencia** El guardado JDBC revalida al Admin en una transacción JPA independiente antes de retornar. El propio servicio documenta la ventana entre esa lectura y el commit financiero. El bloqueo de lote mantiene idempotencia del guardado y no serializa la revocación del usuario. Es un riesgo preexistente del laboratorio y no un fallo reproducido en esta auditoría.
- **Propuesta** Antes de habilitarlo fuera del laboratorio, acordar la garantía requerida para la revocación. Reutilizar el control de sesión y el bloqueo de lote, y someter a prueba un cerco de autorización en el mismo destino transaccional si se exige revocación estricta.
- **Riesgo** Alto si el cambio confunde el usuario técnico de escritura con la identidad efectiva o ensancha permisos de tablas. Conservar la separación de roles de base de datos.

### A09 · Alta para M4 · Legacy aún carece de un criterio de admisión al autocompletado

- **Ubicación** `database/migrations/009_legacy_preparacion_financiera.sql:16–29, 68–117, 193–201`, `B/legacy/service/LegacyPreviewService.java:104–125`, `B/legacy/repository/LegacyPreparacionRepository.java:84–112, 144–169`, `B/demandados/service/DemandadoService.java:141–145`, `backend/docs/historico-h2a.3/MATRIZ-FUENTES.md:48–61`.
- **Evidencia** La captura se identifica por lote, análisis y fila. Modalidad está restringida a `UNKNOWN`, la sucursal no está acreditada y la revisión se escribe bloqueada. No se verificó equivalencia de `cod_opera` y asistencia financiera. Repetidos entre lotes no son evidencia de pertenencia grupal. Tampoco existe índice por código normalizado ni endpoint de búsqueda persistente. El alta manual fija `MANUAL` y guarda una referencia suministrada por el cliente. Limitaciones preexistentes, relevantes para la futura integración.
- **Propuesta** Reutilizar las tablas, la normalización del código y la vigencia para una consulta exacta de solo lectura. Acreditar sucursal, modalidad y atribución individual antes de sugerir. Resolver la referencia opaca en el backend antes de darle valor probatorio y guardar las correcciones solo en el expediente. Medir el plan de consulta antes de proponer un índice.
- **Riesgo** Alto. Un índice equivocado puede consolidar claves ambiguas. Una ampliación de permisos sin sucursal acreditada expone datos financieros. Mantener expiración, marca de bloqueo y captura original.

### A10 · Media · Autorización de exportación anclada al inicio de la generación

- **Ubicación** `B/reportes/service/ExportacionReportes.java:43–73`, `B/reportes/service/ReporteService.java:104–118`, `F/features/reportes/reportes.ts:88–109, 275–307`.
- **Evidencia** Se revalida la identidad al entrar a la transacción de generación, que tiene un plazo. Después se registra `GENERADO` y se abre la entrega con el alcance inicial. No hay una nueva revalidación visible entre generación y entrega. Si la política exige revocación inmediata durante una descarga, hay una ventana preexistente. La cancelación Angular limita entregas de UI y no equivale a una política del servidor.
- **Propuesta** Acordar si la autorización debe permanecer válida hasta iniciar la entrega. En ese caso reutilizar `autorizarExportacion` después de generar y antes de abrir el flujo, con una prueba de revocación después de iniciar la generación. Conservar la distinción entre generar y entregar.
- **Riesgo** Medio. Rechazar un reporte válido que ya consumió recursos es aceptable solo si la política lo exige. Cambiar el significado de la auditoría puede afectar análisis existentes.

## Prioridad 2 · Consultas, escalabilidad y fronteras

### A11 · Media · Listados completos usados para paginar y relacionar en el navegador

- **Ubicación** `F/core/services/casos-consulta-api.ts:15–32`, `F/features/casos/case-summary.ts:41–60, 132–181`, `F/features/actuaciones/actuaciones-consulta.ts:99–125`, `F/features/actuaciones/actuaciones-list.ts:107–136`, `B/casos/service/CasoService.java:70–84`.
- **Evidencia** Resumen carga casos, catálogos, demandados y en ocasiones grupos. Actuaciones pide tres listados completos y resuelve relaciones con mapas. Se evita una petición HTTP por fila, pero paginar en Angular no limita el volumen inicial, y el listado de casos también calcula agregados que Actuaciones usa solo para referencias. Se observa en el contrato, sin medición de tiempos o volumen real de producción.
- **Propuesta** Medir bytes, conteos y latencia. Si lo justifican, añadir una consulta paginada y acotada por sucursal para la primera vista que supere el umbral. Reutilizar filtros y presentación Angular, y el desempate estable de `PlanReporte` como referencia para el contrato.
- **Riesgo** Medio. La paginación del servidor debe conservar búsqueda global dentro del alcance, filtros y URLs guardadas. Los mapas actuales son adecuados para una carga completa pequeña.

### A12 · Media · Lectura perezosa de categorías en documentos

- **Ubicación** `B/documentos/repository/DocumentoRepository.java:10–17`, `B/documentos/entity/Documento.java:47–52`, `B/documentos/service/DocumentoService.java:48–53, 216–219`.
- **Evidencia** El listado hace join del caso para autorización y luego obtiene el nombre de una categoría `LAZY` en cada DTO. Es candidato a una selección adicional por categoría distinta no cargada en el contexto, que puede acercarse a N+1. El catálogo compartido reduce el peor caso cuando varias filas repiten categoría. Este hallazgo es de estructura y no equivale a una medición de N+1 en producción.
- **Propuesta** Medir el número real de SELECT con distintos tamaños, y usar una proyección o una carga explícita acotada a la consulta visible si se confirma. Reutilizar `DocumentoDto` y mantener su filtro de pertenencia y sucursal.
- **Riesgo** Bajo a medio. Una carga prematura global degradaría otros usos. Separar este trabajo de corregir fixtures con asociación nula.

### A13 · Media · Preparación H2B ejecuta consultas por unidad mientras conserva el cerco

- **Ubicación** `B/historico/service/HistoricalMigrationEngine.java:104–132, 170–252, 378–385`, `database/proposals/014_importaciones_motor_h2b_laboratorio.sql:65–79`.
- **Evidencia** `prepare` itera casos y para cada candidato comprueba presencia en el ledger, correlativo, contador y otros identificadores mediante llamadas separadas. Durante la ejecución se repite la preparación tras obtener el cerco de tablas. El resultado es un patrón análogo a N+1 y un costo proporcional a filas bajo bloqueo. La segunda preparación es una defensa de integridad deliberada.
- **Propuesta** Reusar `JdbcTemplate` del motor y consultar por lotes solo los contadores y claves de los candidatos. Mantener la reevaluación del plan dentro del mismo bloqueo. Comparar códigos de bloqueo, recibos y latencia con las pruebas de `HistoricalDecisionRegistryPostgresTests`.
- **Riesgo** Alto. Un resultado precalculado fuera del cerco, o una clave de agrupación incompleta, puede permitir colisiones o cambiar precedencia de bloqueos. El TTL y los límites actuales no sustituyen la revalidación.

### A14 · Media · Registro completo repite consultas de autorización y de respuesta

- **Ubicación** `B/casos/service/RegistroExpedienteService.java:32–58`, `B/demandados/service/DemandadoService.java:48–60`, `B/casos/service/RelacionesExpediente.java:30–64`.
- **Evidencia** El alta compuesta invoca el camino completo de creación por cada demandado. Cada invocación comprueba el caso, toma el bloqueo y revalida. Al final vuelve a consultar caso y demandados para construir la respuesta con versiones finales. Existe una razón de seguridad y flush. El costo puede crecer con el número de personas del grupo.
- **Propuesta** Contar SQL para 1, 10 y 50 demandados. Si predomina la repetición, reutilizar el cálculo, persistencia y auditoría de `DemandadoService` tras una autorización y un bloqueo compartidos por el mismo caso dentro de la transacción. Conservar el camino individual y las versiones finales de respuesta.
- **Riesgo** Alto. Un método que permita saltarse las comprobaciones desde otro flujo introduciría una vía de escritura fuera de alcance. Cubrir rollback de lote y concurrencia antes de modificar.

### A15 · Media · Búsqueda del primer correlativo libre consulta candidato por candidato

- **Ubicación** `B/correlativos/service/CorrelativoService.java:34–45, 64–68`, `B/casos/service/CasoService.java:128–136, 332–341`, `B/casos/repository/CasoRepository.java:34–35`.
- **Evidencia** `primeroLibre` consulta existencia en bucle y el alta vuelve a verificar la unicidad del número asignado. La asignación ya tenía este patrón en HEAD. M3 lo reutiliza correctamente para consistencia, pero lo expone también a consultas de previsión. Rangos densos pueden multiplicar viajes a la base. La restricción única sigue siendo la última garantía.
- **Propuesta** Medir primero la longitud de los tramos ocupados y el número de consultas. Si hay impacto, resolver el primer hueco en la base con una sola consulta indexada preservando el contador y el cerco. Mantener la traducción de conflicto de la restricción única.
- **Riesgo** Medio. Es fácil cambiar sin querer el límite, los huecos o el comportamiento con datos QA. Usar los tests de no reutilización y de H2B.

### A16 · Media · Previsualización de Reportes sin el mismo presupuesto de exportación

- **Ubicación** `B/reportes/service/ReporteService.java:51–78, 114–146`, `B/reportes/service/PlanReporte.java:26–32`, `B/reportes/service/ConsultaReporte.java:82–133`, `T/reportes/service/PlanReportePostgresTests.java:65–91, 124–144`.
- **Evidencia** La vista cuenta todas las filas y usa `OFFSET`, bajo una transacción consistente, pero carece del timeout explícito del método de exportación. Un filtro amplio o una página profunda puede prolongar consultas. Las pruebas de plan sintéticas comprueban conteos y `EXPLAIN ANALYZE`, no un SLO de producción.
- **Propuesta** Reutilizar las capacidades de presupuesto y cancelación del módulo para la previsualización, medir conteo y página profunda, y evaluar paginación por cursor solo si la evidencia lo justifica. Mantener estabilidad de orden, conversión por tipo y snapshot de conteo y página.
- **Riesgo** Medio. El conteo exacto y las páginas numeradas son contratos visibles. Introducir límites requiere un estado explícito de rechazo, no un total truncado silencioso.

### A17 · Baja · Configuración redundante de concurrencia de Reportes

- **Ubicación** `B/reportes/dto/LimitesReportes.java:12–18`, `B/reportes/service/ExportacionReportes.java:33–55`, `B/reportes/service/LimitesExportacion.java:35–46`.
- **Evidencia** El límite por usuario se declara y valida en 1. El semáforo solo usa el límite global, configurado también con máximo 1. Con los límites actuales se cumple la restricción individual por derivación. Si se relajara el cupo global, el parámetro por usuario parecería efectivo sin ser aplicado. La prueba sintética cercana a 500.000 celdas observó un pico de 635,5 MiB, por lo que aumentar el cupo merece medición con el heap de despliegue.
- **Propuesta** Mantener un único límite efectivo documentado o, si el requisito evoluciona, probar ambos límites antes de aumentar el global. Reutilizar el semáforo existente. Considerar su alcance por proceso si se despliegan varias réplicas.
- **Riesgo** Bajo con el despliegue actual. Eliminar configuración puede afectar contratos del catálogo. Aumentar cupos toca capacidad y memoria.

## Prioridad 3 · Duplicación, responsabilidades y pruebas

### A18 · Media · Flujo de edición y lectura de fichas replicado

- **Ubicación** `F/features/casos/case-detail.ts:183–228`, `F/features/casos/edicion/record-editor.ts:145–211, 284–317, 401–552`, `F/features/actuaciones/actuacion-editor.ts:228–345, 350–377`, `F/components/confirm-dialog/confirm-dialog.ts:1–25`.
- **Evidencia** La ficha y el editor repiten resolución de caso desde demandado y comprobación de alcance. Los editores también repiten puente de diálogo, gestión de pérdida de respuesta y manejo de versión. `RecordEditor` reúne 580 líneas y maneja navegación, dos formularios, catálogos, grupos, borrador y recuperación.
- **Propuesta** Consolidar primero una consulta de relación y pertenencia con `FichaApi`. Mover a `ConfirmDialog` solo el comportamiento común de confirmación si la interfaz requerida coincide. Mantener las reglas de edición, recuperación y navegación en cada funcionalidad.
- **Riesgo** Medio. Unificar estados globalmente puede perder cancelación por sesión, permitir borradores cruzados o debilitar la verificación de versión. Usar los tests existentes de conflictos y cambios de contexto.

### A19 · Media · Catálogos repiten flujo de consulta y escritura

- **Ubicación** `F/features/juzgados/juzgados-page.ts:31–103`, `F/features/oficiales/oficiales-page.ts:31–103`, `F/features/tipos-garantia/tipos-garantia-page.ts:31–103`, `F/features/tipos-juicio/tipos-juicio-page.ts:31–103`, `B/tiposgarantia/service/TipoGarantiaService.java:49–65`, `B/tiposjuicio/service/TipoJuicioService.java:49–65`.
- **Evidencia** La comparación estática detectó ventanas idénticas de filtro, estado de navegación, recarga y render, y métodos Java casi idénticos para actualizar y auditar nombre. Ya existen piezas de condición, referencias, cabecera y persistencia de listado. La repetición de controladores HTTP cortos es legible y no exige herencia.
- **Propuesta** Extraer primero únicamente carga, error y cancelación de listados con las piezas existentes, y usar `CatalogoCondicion` y `CatalogoReferencias` como puntos comunes de backend. Preservar rutas, etiquetas y autorización de cada catálogo.
- **Riesgo** Medio. Un CRUD genérico puede ocultar referencias distintas, reglas de borrado o ETag. Acordar las políticas de A02 antes de consolidar cambios de escritura.

### A20 · Media · Validadores monetarios y de identidad dispersos

- **Ubicación** `F/features/casos/registro/registro-form.ts:9–35, 121–142`, `F/features/casos/registro/importe-calculado.ts:14–38`, `F/features/casos/edicion/edicion-form.ts:5–29, 94–123`, `F/features/actuaciones/actuacion-form.ts:3–15`, `B/demandados/service/CalculoFinanciero.java:15–29`, `B/casos/dto/DemandadoRegistroDto.java:9–18`, `F/features/casos/registro/registro.spec.ts:57–89`.
- **Evidencia** El patrón de importe y la conversión a centavos aparecen en varias funciones de Angular. La comprobación de versión también se reimplementa. El payload incluye `montoDemanda`, que el DTO de entrada declara de solo lectura y Spring Boot recalcula. Un test titulado «sin IDs, versiones ni derivados» exige ese valor en el JSON. M1 añade Q350 en el servidor y en la vista previa, y ambas constantes coinciden.
- **Propuesta** Compartir dentro de Angular un parser de importe y una comprobación de versión que acepten el mismo rango. Reutilizar `money` y los tests de centavos. Dejar `montoDemanda` en la presentación y retirarlo del payload cuando se confirme el contrato. Mantener las validaciones Java y cubrir nulo histórico, cero y valor máximo.
- **Riesgo** Medio. Sumar cadenas o convertir ausencia a cero sin respetar la diferencia de alta y edición alteraría cifras. Mantener al backend como autoridad y diagnosticar A03 por separado.

### A21 · Media · Motor y controlador históricos concentran demasiadas decisiones

- **Ubicación** `B/historico/service/HistoricalMigrationEngine.java:76–152, 170–291, 389–458`, `B/historico/controller/HistoricalPreviewController.java:84–109, 221–344, 409–436`, `F/features/importaciones/excel-abogado.ts:41–149, 300–467`, `B/reportes/service/ConsultaReporte.java:57–151`.
- **Evidencia** El controlador histórico tiene 480 líneas y concentra carga, acceso, revisión, simulación y recibos. El motor tiene 499 y mezcla consultas de elegibilidad, escritura, auditoría y reconciliación. La pantalla Angular de Excel tiene 467 y coordina varias etapas. En Reportes, los DTO y catálogo ya separan los contratos. El tamaño señala concentración de responsabilidades y por sí solo no prueba un defecto.
- **Propuesta** Extraer solo tareas con límites claros. Aislar la lectura de claves candidatas de A13 en el motor y separar en Angular la coordinación de recibos de la selección de archivo, reutilizando `analisis-historico-api.ts` y los componentes de revisión actuales.
- **Riesgo** Alto. Mover métodos anotados puede cambiar el proxy de transacciones, el orden de bloqueos o la recuperación de recibos. Refactorizar con pruebas de integración antes y después.

### A22 · Baja · Métodos e imports sin uso o exclusivos de pruebas

- **Ubicación** `F/features/casos/registro/registro.ts:232–237`, `F/features/dashboard/control-panel.ts:3`, `F/core/services/session.spec.ts:7`, `F/features/auxiliary/integration-routes.spec.ts:14`, `F/features/casos/case-summary.spec.ts:9`, `B/historico/service/HistoricalWorkbookReader.java:11`, `B/documentos/service/DocumentoService.java:57–74, 76–105`, `B/actuaciones/repository/ActuacionRepository.java:28`, `B/documentos/repository/DocumentoRepository.java:20`.
- **Evidencia** TypeScript confirma cinco símbolos distintos sin lectura. La revisión léxica identifica el import Java de `DateTimeParseException`. La creación de documentos por DTO y los dos listados sin alcance solo tienen llamadas de pruebas en este repositorio. Son código de apoyo de pruebas, aunque exponen caminos que el HTTP normal no usa. El método `clearGroup` ya carecía de llamadores antes de M3.
- **Propuesta** Quitar los imports y el método privado en una refactorización puntual. Reemplazar las llamadas de prueba a listados sin alcance con repositorios o fixtures de prueba apropiados. Adoptar fixtures multipart o de persistencia para el camino de documentos que se desea probar antes de retirar la sobrecarga.
- **Riesgo** Bajo para imports y método privado. Medio para helpers Java de interfaz pública si hay consumidores fuera del monorepo.

### A23 · Baja · Dependencias candidatas a reducir y documentación de autenticación antigua

- **Ubicación** `backend/pom.xml:52–78, 95–99`, `backend/src/main/resources/application.properties:12–17`, `B/auth/security/SesionFilter.java:38–75`, `B/auth/service/SesionService.java:78–97`, `T/auth/AuthSecurityTests.java:100, 188–207`.
- **Evidencia** `jdeps` encontró 0 referencias OAuth2 JWT o Nimbus en bytecode productivo y 10 en pruebas. Los tests negativos usan Nimbus para generar tokens. Flyway está deshabilitado en la configuración por defecto y las pruebas instalan SQL de forma explícita. Esto identifica candidatos y no demuestra que los starters carezcan de efectos por autoconfiguración o por perfiles externos.
- **Propuesta** Evaluar mover el soporte de generación JWT a alcance de prueba tras verificar arranque y comportamiento de sesiones. Revisar por separado Flyway con los perfiles y procedimientos aprobados. Mantener Actuator y Micrometer donde se usan métricas. Actualizar documentación que aún describa JWT como mecanismo activo.
- **Riesgo** Medio. Una dependencia indirecta puede afectar la configuración del bean o la detección de errores aunque no tenga imports. Verificar el classpath completo antes de retirar.

### A24 · Media · Pruebas esperadas de documentos y roles quedan fuera del contrato actual

- **Ubicación** `T/auth/AutorizacionSucursalTests.java:148–168, 350–362, 393–410, 1090–1110`, `T/concurrencia/VersionesModulosTests.java:253–297`, `T/concurrencia/MigracionVersionesModulosTests.java:37–54`, `F/features/auth/login.spec.ts:270–277`, `F/components/sidebar/sidebar.ts:109–124, 193–198`.
- **Evidencia** Hay fixtures de documentos con FK informada y asociación nula en el mismo contexto. Otros tests envían JSON a POST multipart, omiten categoría requerida en PUT o construyen datos para migración 002 con un esquema posterior que exige categoría. El test Angular espera el enlace directo de roles y el menú usa una entrada de Usuarios y roles. Son fallos conocidos previos a M1–M3. Reparar la suite no implica relajar el contrato.
- **Propuesta** Actualizar fixtures y expectativas HTTP con `DocumentoController` y contratos reales como referencia. Conservar las pruebas parametrizadas de sucursal y versión y eliminar solo escenarios idénticos en intención y frontera comprobada. Acordar el acceso y la navegación de Roles antes de actualizar la aserción.
- **Riesgo** Medio. Cambiar solo expectativas puede ocultar un fallo de permisos o una ausencia de enlace funcional. La suite necesita demostrar el comportamiento solicitado antes de quitar cobertura.

### A25 · Media · Pruebas de extremo a extremo con activación separada y timeout sensible a carga

- **Ubicación** `F/features/catalogos/catalogos-shell.spec.ts:32–48`, `T/legacy/LegacyPreparacionHttpTests.java:78–83`, `T/historico/HistoricalDecisionRegistryPostgresTests.java:39–71`, `T/reportes/ReportesNavegadorTests.java:25–28`, `T/reportes/service/ExportacionConsolidadaPostgresTests.java:113–136`.
- **Evidencia** La prueba de catálogos excedió 5 s en la suite y pasó al repetir el archivo aislado, con **4 de 4** aprobadas. Código y prueba de catálogos coinciden con HEAD. Las integraciones Legacy HTTP, H2B por perfiles y Reportes de navegador o carga tienen puertas adicionales. La suite común no basta para afirmar cobertura de esos modos.
- **Propuesta** Reutilizar el inicializador PostgreSQL aislado y los marcadores de laboratorio en trabajos separados y documentados. Mejorar el sincronismo de `RouterTestingHarness` y mocks asincrónicos antes de ampliar el tiempo límite. Mantener fixtures sintéticos pequeños en la suite normal.
- **Riesgo** Medio. Activar perfiles de laboratorio sin validar destino o convertir timeouts en omisiones puede ocultar fallos. Separar ejecución de carga y regresión de contrato.

### A26 · Baja · Edición sin cambios en actuaciones genera un evento indistinguible de una modificación

- **Ubicación** `B/actuaciones/service/ActuacionService.java:73–94, 99–108`, `B/demandados/service/DemandadoService.java:91–99`, `B/auditoria/service/ValoresAuditoria.java:11–18`, `F/features/actuaciones/actuacion-editor.ts:157–165, 228–232`.
- **Evidencia** Angular no envía un PUT sin cambios. Un cliente HTTP directo puede enviar fecha y descripción idénticas. El servicio siempre registra `MODIFICAR` tras validar versión. En demandados se usa comparación de instantáneas. Es una diferencia preexistente que M2 conserva.
- **Propuesta** Acordar si un intento sin cambios debe auditarse como intento o no generar modificación. Si se trata de cambios efectivos, reutilizar la comparación de `ValoresAuditoria` y añadir una prueba de PUT directo sin cambios.
- **Riesgo** Bajo a medio. Cambiar el evento altera el significado del historial y puede impactar consumidores que cuenten intentos.

## Duplicaciones que conviene conservar

| Caso | Motivo |
|---|---|
| Validar en Angular, Spring Boot y PostgreSQL | Angular ofrece feedback temprano. Spring Boot protege la operación. PostgreSQL resuelve la concurrencia. Reducir divergencias de contrato sin retirar barreras. |
| Comprobar autorización y relaciones antes y después de bloquear | Las comprobaciones cumplen funciones distintas en flujos mutables. Medir el costo y conservar la lectura posterior al bloqueo. |
| Calcular la previsión de M3 y volver a buscar el número al guardar | Comparten `primeroLibre`. La previsión es orientativa y el alta está protegida por la transacción y la clave única. |
| Preparar el plan H2B dos veces | La simulación informa al usuario. La ejecución revalida disponibilidad, autorización y evidencia bajo cerco. Concentrar consultas preservando esa segunda lectura. |
| Contar y leer filas de exportación bajo el mismo snapshot | Permite rechazar antes de reservar memoria y mantener conteos coherentes. El cursor, los límites y la escritura de celdas como texto reducen riesgos. |
| Consultas de vínculo histórico en actuaciones y documentos | El concepto de pertenencia es común. Su alcance de escritura y las relaciones históricas difieren. Conservar consultas de dominio legibles y probar la equivalencia donde corresponde. |
| Encadenamientos Spring Security principal y Legacy | El módulo Legacy tiene un contrato más restringido y puertas de laboratorio. Conservar la separación. Reutilizar elementos puntuales de sesión y CSRF cuando su comportamiento coincida. |

## Revisión explícita de entregas

| Entrega | Resultado de la revisión |
|---|---|
| **M1 · Cobranza** | Se verifica Q350 en los caminos de alta y conservación del importe en edición. Las diferencias de costas y total agregado son anteriores a M1. Cobertura pendiente de coherencia entre vista previa y respuesta con saldo superior al umbral, y entre ficha y resumen histórico. |
| **M2 · Actuaciones** | El alta asigna el expediente y la edición preserva el vínculo histórico. El parámetro de consulta individual mantiene su historial. El listado filtra vínculos directos y la ficha agrega los del expediente. La etiqueta de exportación cambió con M2 y conserva la clave técnica y sus valores. Validar compatibilidad si un consumidor externo lee el encabezado visible. |
| **M3 · Correlativos** | Previsión sin reserva y alta independiente por sucursal. Pasaron no reutilización ordinaria, traslados y concurrencia. El salto por un traslado alto es nuevo y debe aceptarse como política. Queda el límite operativo de una baja externa descrito en A07. |
| **Legacy** | Se revisaron almacenamiento, retención, idempotencia y permisos de laboratorio. El bloqueo de modalidad y sucursal sigue vigente. A08 y A09 deben resolverse antes de incorporar autocompletado con datos reales. |
| **H2B** | El camino de reserva exige número histórico libre, verificado y por debajo del contador. El cerco compartido serializa las escrituras relevantes. La mejora prioritaria de rendimiento conserva la reevaluación del plan. |
| **Reportes** | El catálogo limita columnas y el SQL parametriza valores. El caso consolidado de actuaciones conserva dos filas cuando un expediente tiene varios demandados, y filtra el vínculo histórico sin multiplicar el del expediente. La exposición principal está en la vista previa costosa y en la política de revocación durante la exportación. |

## Orden propuesto

1. Corregir el contrato de archivos de A01 y acordar la matriz de permisos de A02. Usar pruebas específicas de aislamiento, versión y descarga.
2. Resolver A03–A05 con ejemplos funcionales aceptados, preservar históricos y tratar los reintentos inciertos como parte del contrato.
3. Mantener M4 condicionado a la evidencia de identidad y sucursal. Medir las consultas de A11–A16 y priorizar la que más afecte a la operación antes de modificar repositorios.
4. Alinear la suite con los contratos de documentos, roles y costas. Consolidar validadores y catálogos en cambios separados para facilitar el diagnóstico. Mantener explícitas las verificaciones que se ejecutan solo en laboratorio.

## Ejecuciones y resultados

| Ejecución | Resultado y clasificación |
|---|---|
| `mvnw.cmd -o verify` con H2B 7A, 7B y 7E | **891 pruebas**. 833 aprobadas, 7 fallos, 17 errores y 34 omitidas. Las 24 incidencias coinciden con la línea base documentada. Quince errores corresponden a fixtures de documento con categoría nula en JPA, dos a fixtures de la migración 002, seis fallos a contratos de documentos y uno a costas. [Línea base](importaciones-h2b-cierre.md#suite-general-y-defectos-corregidos) |
| Caminos relevantes dentro de Maven | 16 pruebas de Solicitudes de presentación, 32 de Concurrencia y H2B 7A–7E pasaron. También pasaron 21 pruebas de importación Legacy y seis de vista previa. Ocho pruebas de Legacy HTTP se omitieron porque requieren un laboratorio específico. |
| Laboratorio adicional de H2B 7F y Reportes R5.3 | **3 de 3** aprobadas. El escenario más grande exportó 49.984 filas y 499.860 celdas en 10.719 ms. Usó un pico observado de 635,5 MiB con heap máximo de 2.304 MiB. Es una medida sintética, con la memoria indicada para la prueba. |
| Planes de Reportes con PostgreSQL sintético | Dos pruebas aprobadas. `EXPLAIN ANALYZE` obtuvo 18.897 y 16.940 ms para conteo y página de documentos de sucursal, 59.722 y 66.415 ms para documentos globales, y 3.708 y 14.153 ms para grupos globales. Son observaciones de esa ejecución sintética, no un objetivo ni una medida de producción. |
| Angular `ng build` | Correcto. Advertencias por presupuestos SCSS preexistentes en detalle de caso, usuarios y listado de actuaciones. |
| Angular `ng test --watch=false` | **822 pruebas**, 820 aprobadas. Persiste la aserción del menú de Roles y hubo un timeout de catálogos de 5 s. En repetición aislada, el archivo de catálogos pasó **4 de 4**. Se clasifica como indicio de fragilidad bajo carga, sin evidencia de regresión de M1–M3. |
| Análisis estático | Cinco alertas TS6133 distintas, incluida una función privada sin uso. Un import Java candidato confirmado por búsqueda. `jdeps` concluyó correctamente en producción y pruebas. Las coincidencias léxicas requieren revisión humana y los resultados de autoconfiguración quedan fuera de `jdeps`. |

Logs locales `backend/target/auditoria-verify.log`, `backend/target/auditoria-laboratorios.log` y `backend/target/auditoria-jdeps-*.txt`. Los artefactos generados son locales. La auditoría no modificó código funcional, instaló dependencias, activó Legacy ni aplicó migraciones a la base habitual. Se conservaron los cambios de trabajo que ya existían.
