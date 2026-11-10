# Cambios solicitados durante la presentación

## Implementación

- `montoDemanda` es un resultado de solo lectura. Spring Boot suma capital,
  gastos administrativos, mora, gastos de cobranza, edictos y costas procesales
  con `BigDecimal`, validación de rango y escala de dos decimales. Se ignora el
  monto enviado por el cliente. Se conserva el rechazo de entradas con más de
  dos decimales; el total monetario usa la política HALF_UP existente.
- Costas procesales: Q500 solo al crear si no se proporcionó un importe. Son
  editables; Q0 y cantidades explícitas válidas se respetan. Desaparece el 10 %.
- Angular muestra la vista previa con centavos enteros (`BigInt`), sin sumar
  saldoSistema ni metadatos. El servidor confirma y persiste los resultados.
- Una edición sin cambios financieros conserva los importes históricos y sus
  derivados, incluso cuando un valor derivado sea desconocido. Si se cambia
  cualquiera de los seis conceptos, se recalculan saldo y monto de demanda.
  Una base histórica desconocida no se convierte en cero: se exige su corrección
  explícita. No se ejecutó ningún recálculo masivo.
- Correlativos automáticos por sucursal: inicio provisional **actual 350,
  siguiente 351**, interpretando el ejemplo solicitado. Cada sucursal puede
  configurar su siguiente valor desde `/sucursales/correlativos`, exclusivamente
  como Admin y con confirmación. El enlace aparece en el registro de expedientes.
- El contador se inicializa y bloquea dentro de la transacción que crea el caso.
  Busca el primer número libre desde su valor configurado; nunca usa MAX+1.
  Un QA con correlativo 990001 no desplaza el inicio operativo a ese rango.
  Se conserva la restricción UNIQUE `(sucursal_id, correlativo)`.
- Configurar expresamente un número ocupado produce 409 y explica el conflicto.
  La configuración lleva la precondición `anterior` para detectar cambios de otro
  administrador, y su auditoría se registra en la misma transacción.
- Al crear, el correlativo del cliente no decide la numeración. Los casos
  existentes no se renumeran. Los traslados conservan correlativo, identificadores
  judiciales y relaciones, incluido el nuevo juzgado; mantienen sus permisos y
  bloqueos anteriores. Un conflicto de destino se rechaza, no se renumera.
- Juzgados: catálogo global consultable mediante API, con creación para Admin,
  Asistente y Asesor legal. No se añaden PUT ni DELETE. Registro y edición de casos
  seleccionan `juzgadoId` desde datos reales. La ficha muestra su nombre.
- `demandaPresentada`: true por defecto al crear; false explícito se respeta.
  No se inventa una fecha de presentación. Los booleanos omitidos al editar
  conservan su valor existente; al crear se utilizan los valores iniciales.
- `noProceso` es independiente de `noExpediente`, nullable y sin UNIQUE.
  Aparece en registro, edición y ficha. Omitirlo en una petición antigua no lo
  borra; un null explícito permite limpiarlo. Se conserva el texto histórico de
  juzgado como dato de solo lectura; la relación nueva no lo sobrescribe.
- Se reutiliza `cancelado`, sin otra columna equivalente, y se agrega `transaccion`.
  Aparecen debajo de Con lugar en formularios y ficha. Ambos empiezan en false;
  editarlos no modifica automáticamente el estado judicial del caso.
- Origen de datos desaparece del registro habitual. La creación web fuerza
  MANUAL y la edición conserva origen y referencia existentes. El repositorio no
  contiene importadores operativos Excel/FoxPro: no se inventó una ruta de
  importación ni se aceptan etiquetas EXCEL/FOXPRO del cliente web. Los futuros
  importadores deberán asignar esos valores desde su contexto confiable.

## Migración 003: objetivo y compatibilidad

Archivo: `database/migrations/003_solicitudes_presentacion.sql`.
No se modificaron 001/002. El 9 de noviembre de 2026 se aplicó 003 únicamente
en PostgreSQL local, con autorización expresa; no se aplicó en producción.
Flyway sigue deshabilitado y Hibernate sigue usando validate.

Cambios:

1. Tabla juzgados: ID identity y nombre varchar(150), no vacío y único.
2. `casos.juzgado_id` nullable con FK, `no_proceso` nullable varchar(50), y
   `transaccion` boolean not null default false.
3. Demanda presentada pasa a default true para INSERT futuros.
4. Costas procesales pasa a default Q500 para INSERT futuros.
5. Tabla correlativos_sucursal, una fila por sucursal, siguiente bigint con rango
   de control. No se inicializan contadores mediante un máximo histórico.
6. Catálogo y asociación de juzgados existentes por coincidencia exacta, manteniendo
   íntegramente `casos.juzgado`. No se unifican variantes por espacios, mayúsculas,
   acentos ni abreviaturas. Los textos vacíos conservan su columna y FK null.

La migración no cambia correlativos, importes, fechas, estados ni versiones
existentes. Las asociaciones nuevas se prueban conservando el contenido anterior.
No se elimina ninguna columna antigua. El script es incremental y transaccional;
no es un comando para repetir automáticamente ni para recrear una base.

Esta versión del backend necesita el esquema posterior a 003: validate detectará
la ausencia de sus tablas/columnas. Los clientes deben actualizar su contrato:
costas es entrada, montoDemanda y el texto juzgado son salidas; los nuevos casos
no necesitan enviar correlativo y utilizan juzgadoId.

## Revisión antes de aplicar a una base existente

Se requiere revisión y autorización expresa antes de ejecutar el script.

- Identificar la base y comprobar sus respaldos, versión de esquema y ausencia de
  objetos de una aplicación parcial de 003. No repetir 001/002 sobre el SQL base
  actual: `DB_judicial.sql` ya contiene sus columnas version.
- Revisar los números históricos y los registros QA por sucursal. El 350 es
  provisional; el responsable debe confirmar el siguiente operativo para cada
  sucursal. Se puede ajustar desde la pantalla Admin sin cambiar código.
- Revisar los textos de juzgado y sus variantes. No corregir ni agrupar nombres
  ambiguos como parte de esta migración.
- Preparar un respaldo y recuperación verificados y coordinar la detención de
  escritores durante la aplicación manual y el cambio de versión.
- Aplicar 003 únicamente a la base identificada, con ejecución detenida ante el
  primer error. No iniciar este backend contra el esquema anterior.

Consultas de revisión, solo lectura (no fueron ejecutadas sobre la base local):

```sql
SELECT current_database(), current_schema();
SELECT s.id, s.codigo, s.nombre, c.correlativo
FROM sucursales s LEFT JOIN casos c ON c.sucursal_id=s.id
ORDER BY s.id, c.correlativo;
SELECT juzgado, count(*) FROM casos GROUP BY juzgado ORDER BY juzgado;
SELECT table_name, column_name FROM information_schema.columns
WHERE table_schema=current_schema()
  AND table_name IN ('casos','demandados','juzgados','correlativos_sucursal')
ORDER BY table_name, ordinal_position;
```

## Riesgos y recuperación

El backfill y los ALTER requieren bloqueos: se usa lock_timeout de 5 segundos
para no esperar indefinidamente; un conflicto aborta la transacción. Las variantes
de nombres permanecen separadas y requieren decisión humana si se desea unirlas.
El valor provisional puede no ser el operativo real; Admin debe revisarlo.
Los índices y la FK protegen integridad; un traslado concurrente o una escritura
externa pueden producir 409, conservando los datos anteriores.

Si falla antes de COMMIT: ejecutar ROLLBACK en la sesión manual, comprobar el
esquema y corregir la causa antes de reintentar. La prueba de conflicto previo
verifica que no queda una tabla o relación parcialmente creada.

Si ya hubo COMMIT: no borrar tablas/columnas ni revertir automáticamente. Detener
escritores y conservar las nuevas estructuras y datos mientras se revisa una
corrección incremental. Restaurar un respaldo exige autorización y un plan que
preserve cualquier escritura posterior. No volver a habilitar escritores de una
versión anterior que aplicara el cálculo descartado del 10 % o números manuales.

Validación posterior: comprobar coincidencias exactas de juzgados, preservación de
texto/fechas/importes/correlativos históricos, defaults, FK y UNIQUE. Probar con
cuentas autorizadas en el entorno de validación antes de habilitar escritores.

## Pruebas y compilaciones

- `./mvnw verify`: 467 pruebas, sin fallos, errores ni omisiones. Incluye unitarias,
  HTTP real, autorización, auditoría, rollback, concurrencia y migraciones en
  PostgreSQL 17 aislado por Testcontainers.
- Migración 003: prueba éxito y conflicto con rollback; conserva snapshots
  históricos y distingue nombres de juzgado por mayúsculas y espacios.
- Dos creaciones simultáneas asignan números distintos. La auditoría fallida
  revierte tanto la configuración como el consumo del contador.
- `pnpm test --watch=false`: 618 pruebas aprobadas, sin omisiones.
- `pnpm build`: compilación de producción correcta. La advertencia de estilos de
  actuaciones-list.scss (4,14 kB frente a 4 kB) ya existía; no se modificó ese SCSS.
- `git diff --check`: correcto.

Se adaptaron las expectativas de las pruebas que implementaban el 10 %, el monto
manual y el correlativo manual. No se desactivaron pruebas ni se aumentaron sus
tiempos. Se hicieron explícitas las condiciones de fixtures de casos históricos
sin demanda presentada y se amplió su limpieza a contadores del contenedor.

## Diseño y validación visual

Se consultaron contexto y render de los marcos oficiales Figma `25:100`, `1:107`
y `26:89` mediante la guía figma-design-to-code. Se conservaron Inter local,
logotipo y colores, las tarjetas, Formularios compartidos y ConfirmDialog.
Se adaptó el formulario a los atributos nuevos sin posicionamiento absoluto.
Juzgados incorpora una quinta pestaña; el prototipo original muestra cuatro.
La configuración de correlativos usa el mismo estilo institucional de formulario.

Chromium verificó 22 capturas de registro, revisión, ficha, edición del caso,
edición financiera, Juzgados, configuración y confirmación/error de correlativos,
a 1440, 768 y 390 px. Cero infracciones en las reglas predeterminadas de axe,
cero desbordamientos y cero errores JavaScript. Se comprobó el cambio visible
Q6500→Q6750 y su retorno a Q6500, la consulta de nombres reales del contrato y los
nuevos atributos independientes. El total readonly tiene fondo amarillo claro.

La comprobación visual utiliza respuestas HTTP interceptadas únicamente en el
navegador de prueba, sin sustituir las consultas reales de la aplicación. La
persistencia, seguridad y transacciones se verificaron con PostgreSQL aislado.
Capturas y resultados temporales: `/tmp/ffdl-presentacion-visual/`.

## Preservación y pendientes

Se conservaron todos los cambios locales previos, incluidos los de catálogos y
vista previa, la eliminación de .env.example, el permiso ejecutable de backend/mvnw
y los package.json/pnpm-lock.yaml de la raíz sin seguimiento. Sus hashes se
verificaron. No se modificaron .env, secretos ni versiones de dependencias.
No se realizaron commits, push ni despliegues. La aplicación local autorizada
de 003 se documenta a continuación.

Quedan pendientes la revisión/autorización de 003 para otros entornos y la
confirmación del contador operativo real por sucursal. Los importadores
Excel/FoxPro no forman parte de esta
entrega y permanecen pendientes. Los históricos no se recalculan masivamente ni
se corrigen automáticamente sus nombres ambiguos.

## Aplicación local autorizada de 003 — 9 de noviembre de 2026

- Destino: base `webjudicial`, esquema `public`, contenedor local
  `webjudicial-dev-db-1`, puerto del host `127.0.0.1:5433`. No había otras
  conexiones a la base antes de la intervención ni objetos parciales de 003.
- Respaldo completo en formato custom de PostgreSQL:
  `/tmp/ffdl-migracion003-20261109-133817/webjudicial-antes-003.dump`.
  Directorio con permisos 700 y archivo con permisos 600. SHA-256:
  `7dd49ab304cca973c91e80f3ed5999ba72df6691c6e42c9ea12e1ed282045a23`.
  El respaldo está en almacenamiento temporal: debe conservarse una copia en
  una ubicación segura y persistente antes de limpiar `/tmp` o reiniciar.
- Se restauró el respaldo y se ensayó la migración en un PostgreSQL temporal
  aislado, sin red ni volúmenes persistentes. El contenedor de validación se
  detuvo al terminar.
- Se aplicó el script existente una sola vez, con `ON_ERROR_STOP` y su
  transacción original. Resultado: COMMIT, 16 juzgados y 17 asociaciones exactas;
  cero contadores inicializados y cero asociaciones incorrectas.
- Las huellas y cantidades de las 13 tablas originales coinciden antes y
  después, excluyendo únicamente las tres columnas nuevas de casos. Se
  conservaron los 17 expedientes, importes, correlativos, fechas y versiones.
  Se verificaron defaults, claves foráneas y restricciones UNIQUE.
- El backend arrancó correctamente con Hibernate `validate`, conexiones de
  solo lectura, bootstrap y semillas deshabilitados. Se detuvo únicamente ese
  proceso de comprobación; el backend habitual debe iniciarse desde el entorno
  de desarrollo. No se ejecutaron pruebas destructivas sobre esta base.
- Las evidencias de respaldo, restauración, comparación y arranque están en
  el mismo directorio temporal. Esta intervención no modifica código ni
  configuración; solo actualiza este documento y el esquema local autorizado.

## Archivos modificados o añadidos en esta solicitud

- `backend/pom.xml`
- `backend/src/main/java/com/ffdl/webjudicial/casos/dto/CasoDto.java`
- `backend/src/main/java/com/ffdl/webjudicial/casos/dto/DemandadoRegistroDto.java`
- `backend/src/main/java/com/ffdl/webjudicial/casos/entity/Caso.java`
- `backend/src/main/java/com/ffdl/webjudicial/casos/service/CasoService.java`
- `backend/src/main/java/com/ffdl/webjudicial/catalogos/CatalogoIntegridadHandler.java`
- `backend/src/main/java/com/ffdl/webjudicial/config/SecurityConfig.java`
- `backend/src/main/java/com/ffdl/webjudicial/correlativos/controller/CorrelativoController.java`
- `backend/src/main/java/com/ffdl/webjudicial/correlativos/dto/CorrelativoDto.java`
- `backend/src/main/java/com/ffdl/webjudicial/correlativos/entity/CorrelativoSucursal.java`
- `backend/src/main/java/com/ffdl/webjudicial/correlativos/repository/CorrelativoRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/correlativos/service/CorrelativoService.java`
- `backend/src/main/java/com/ffdl/webjudicial/demandados/dto/DemandadoDto.java`
- `backend/src/main/java/com/ffdl/webjudicial/demandados/entity/Demandado.java`
- `backend/src/main/java/com/ffdl/webjudicial/demandados/service/CalculoFinanciero.java`
- `backend/src/main/java/com/ffdl/webjudicial/demandados/service/DemandadoService.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/controller/JuzgadoController.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/dto/JuzgadoDto.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/entity/Juzgado.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/repository/JuzgadoRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/service/JuzgadoService.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/AutorizacionSucursalTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CalculoFinancieroTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CasoServiceTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosTransaccionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/DemandadoServiceTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/ProteccionServiciosTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/SolicitudesPresentacionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/concurrencia/ConcurrenciaTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/concurrencia/MigracionPresentacionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/support/IsolatedPostgresInitializer.java`
- `database/migrations/003_solicitudes_presentacion.sql`
- `docs/solicitudes-presentacion.md`
- `frontend/src/app/app.routes.ts`
- `frontend/src/app/components/sidebar/sidebar.ts`
- `frontend/src/app/core/models/edicion-api.ts`
- `frontend/src/app/core/models/expediente-api.ts`
- `frontend/src/app/core/models/prototype.ts`
- `frontend/src/app/core/models/registro-api.ts`
- `frontend/src/app/core/services/permissions.ts`
- `frontend/src/app/core/services/registro-api.spec.ts`
- `frontend/src/app/core/services/registro-catalogos.ts`
- `frontend/src/app/core/services/session.ts`
- `frontend/src/app/features/casos/case-detail.html`
- `frontend/src/app/features/casos/case-detail.ts`
- `frontend/src/app/features/casos/case-summary.spec.ts`
- `frontend/src/app/features/casos/case-summary.ts`
- `frontend/src/app/features/casos/casos.config.ts`
- `frontend/src/app/features/casos/edicion/edicion-form.ts`
- `frontend/src/app/features/casos/edicion/record-editor.html`
- `frontend/src/app/features/casos/edicion/record-editor.scss`
- `frontend/src/app/features/casos/edicion/record-editor.spec.ts`
- `frontend/src/app/features/casos/edicion/record-editor.ts`
- `frontend/src/app/features/casos/registro/demandado-form.ts`
- `frontend/src/app/features/casos/registro/importe-calculado.spec.ts`
- `frontend/src/app/features/casos/registro/importe-calculado.ts`
- `frontend/src/app/features/casos/registro/registro-form.ts`
- `frontend/src/app/features/casos/registro/registro.html`
- `frontend/src/app/features/casos/registro/registro.spec.ts`
- `frontend/src/app/features/casos/registro/registro.testing.ts`
- `frontend/src/app/features/casos/registro/registro.ts`
- `frontend/src/app/features/catalogos/catalogo-editor.ts`
- `frontend/src/app/features/catalogos/catalogos-header.ts`
- `frontend/src/app/features/juzgados/juzgados-page.html`
- `frontend/src/app/features/juzgados/juzgados-page.scss`
- `frontend/src/app/features/juzgados/juzgados-page.ts`
- `frontend/src/app/features/juzgados/juzgados.routes.ts`
- `frontend/src/app/features/juzgados/juzgados.spec.ts`
- `frontend/src/app/features/sucursales/correlativos.spec.ts`
- `frontend/src/app/features/sucursales/correlativos.ts`
- `frontend/src/app/features/sucursales/sucursales.routes.ts`
- `frontend/src/app/mocks/data.ts`
