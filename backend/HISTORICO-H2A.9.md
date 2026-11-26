# H2A.9 — Compatibilidad de valores históricos NULL

19/11/2026. Implementación de código y migración **solo en PostgreSQL local**
autorizadas en el requerimiento adjunto. Los importadores permanecen exclusivamente
en DRY-RUN. No se importaron expedientes, demandados ni actuaciones reales,
no se crearon catálogos, no se modificaron Excel, EnEjecucion o secretos,
no se ejecutaron macros, commits, push, despliegues ni H2B.
Se leyeron AGENTS.md y frontend/AGENTS.md, Git, contratos, consultas y pruebas;
se conservaron los cambios locales previos mediante copias exactas.

## Contrato implementado

| Campo | Modelo/API | Comportamiento |
|---|---|---|
| Cancelado | Boolean nullable en JPA; Boolean en CasoDto | TRUE=Sí, FALSE=No, NULL=Sin información |
| Transacción | Boolean nullable en JPA; Boolean en CasoDto | Mismos tres valores, sin coalescencia a false |
| Estado judicial | Relación opcional, FK/DTO nullable, ya existentes | NULL representa desconocido; no crea un estado ficticio |

Los nuevos expedientes normales conservan sus defaults Java/formulario:
demanda presentada=true, cancelado=false, transacción=false. Omitir las dos
marcas en una creación conserva false; enviar NULL explícito conserva NULL.
No se debilitaron validaciones de fechas, referencias positivas, catálogos
proporcionados, sucursal o correlativo. Estado ya era opcional en el contrato
real y en el formulario: no se eliminó un requisito obligatorio existente.

`CasoActualizacionDto` conserva el JSON plano anterior y registra presencia de
cancelado, transaccion y estadoId utilizando el mismo contexto Jackson. No
añade un formato HTTP nuevo ni recibe metadatos de presencia confiados al cliente.
Se reutiliza en alta/edición; `RegistroCompletoEntradaDto` conserva también la
presencia en el registro completo, con su JSON anidado anterior y validación
en cascada. Los DTO y las firmas internas anteriores siguen disponibles.

En edición HTTP: propiedad omitida conserva el valor anterior; NULL explícito
limpia la marca o deja estado desconocido; TRUE/FALSE conserva la decisión.
Los permisos se comprueban antes de inspeccionar el DTO. Permanecen autorización
por rol/sucursal, bloqueos, validación de relaciones, @Version, auditoría y
confirmaciones existentes. Los llamadores internos anteriores conservan su
semántica; los nuevos llamadores que necesiten limpiar una propiedad deben
indicar su presencia explícitamente, igual que el adaptador HTTP.

La auditoría conserva NULL en LinkedHashMap/JSONB y registra actor, valor anterior
y nuevo en la misma transacción. Se probaron NULL→TRUE, TRUE→NULL, NULL→FALSE y
FALSE→NULL. No se sustituyó un autor histórico desconocido por el importador.
Las consultas de casos no hacen un inner join que excluya estado NULL; la lista
y el resumen siguen incluyéndolos. NULL se distingue de FALSE en filtros SQL.

## Migración local, respaldo y restauración

Se enumeraron todos los archivos de migración: el mayor número era **007**;
se creó `database/migrations/008_marcas_historicas_nullable.sql`. Hay dos archivos
004 previos; no se renumeraron ni alteraron. PostgreSQL no tiene tabla Flyway o
de historial de migraciones: no se inventó un historial aplicado. Se contrastó
el esquema efectivo y se dejó recibo independiente de la operación 008.

Destino verificado: contenedor existente `webjudicial-dev-db-1`, proyecto
`webjudicial-dev`, imagen postgres:17-alpine, healthy, PostgreSQL 17.11,
**webjudicial en 127.0.0.1:5433**, usuario técnico webjudicial. No se intervino
el PostgreSQL nativo de Windows en 5432, MySQL u otros proyectos.

El respaldo completo custom de pg_dump está fuera del repositorio:

```text
C:/Users/Practicante2026/Documents/FFDL-backups/historico-h2a9-20261119/webjudicial-before-h2a9.dump
```

Tamaño: **42 901 bytes**. SHA-256:
`421C89B3DDDFFB298804A764B525636B112C28F8D94F72FC713540E833E7063C`.
Es un respaldo de la base, no de los roles globales del clúster; estos no se
modificaron. Contiene datos de autenticación y debe mantenerse privado.

Se comprobó su índice con pg_restore y después **se restauró completo** en un
PostgreSQL 17 aislado de Testcontainers. La restauración reprodujo las huellas
de las **16 tablas** del origen. Se aplicó allí la migración y se verificaron
nuevamente datos, restricciones e índices. Otra prueba sintética comprobó
TRUE/FALSE existentes, NULL nuevos, FK, UNIQUE, repetición de la migración y
rechazo de una reversión NOT NULL mientras existan NULL legítimos. El manifiesto
válido es `table-fingerprints-validated.json`, junto al respaldo.

Solo después de la restauración, migración aislada y pruebas relacionadas
aprobadas se ejecutó 008, a las **13:12:05 Guatemala / 19:12:05 UTC**.
Se usó `tools/Apply-HistoricalNullLocal.ps1` con autorización expresa y `-Apply`.
El script comprueba destino/puerto, SQL idéntico al probado, informe de
restauración sin omisiones y huellas actuales iguales al respaldo; se detiene
ante diferencias. El SQL usa transacción, lock_timeout 5 s y statement_timeout 30 s.

Cambios aplicados: DROP NOT NULL y DROP DEFAULT de **cancelado** y **transaccion**.
Estado_id ya era nullable y no se alteró. No hubo DML. Las 16 tablas conservaron
sus datos y se verificó que los únicos cambios de columnas fueron los dos
autorizados. Permanecen tres sucursales (694/695/696), siete roles, cuatro estados,
un administrador activo y cero casos/demandados/grupos/actuaciones/documentos.
Los controles de integridad observados siguen sin incidencias.

Recibo privado: `h2a9-application-receipt.json`, en el directorio del respaldo.
Incluye fecha, destino, contenedor, huellas de SQL/respaldo y conservación de datos.
SHA-256 del SQL aplicado:
`B57D87870AD19F7A2EDA775875F7FF09B8A0BE87CD4831A5E7B197075E30F357`.
No se activó Flyway, SQL init ni ddl-auto update/create. Para instalaciones
nuevas también hace falta aplicar las migraciones controladas: no se reescribió
el esquema base ni la migración histórica 003 para ocultar la transición.

Para comprobar o recuperar el respaldo, restaurar primero en **otra instancia
aislada vacía** usando `pg_restore --exit-on-error --no-owner --no-privileges`
con usuario/base aislados. El test `MarcasHistoricasMigrationTests` realiza esa
restauración real al recibir propiedades `h2a9.backup` y `h2a9.manifest` con
las rutas privadas anteriores. No usar --clean, recrear o sobrescribir la base
local poblada automáticamente. Una restauración sobre datos posteriores requiere
revisión y nueva autorización; la recuperación ensayada fue exclusivamente aislada.

## Angular

Se mantuvo la disposición y los estilos existentes, consultando los marcos
Figma oficiales [Formulario 25:100](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA?node-id=25-100),
[Detalle 1:107](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA?node-id=1-107)
y [Resumen 97:2](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA?node-id=97-2).
La adaptación funcional añade selectores Sí/No/Sin información al editor para
las dos marcas, reutilizando la apariencia de campos actual; no rediseña la página.

Los modelos aceptan boolean|null; el editor conserva NULL al abrir, editar,
guardar y cargar la respuesta. Una respuesta antigua sin propiedad transaccion
se trata como desconocida, nunca false. El formulario nuevo conserva checkboxes,
defaults y validaciones habituales. La edición de estado permite «Sin información»;
el resumen puede filtrar esos casos y la tabla no les atribuye color de cancelado.
Las vistas y recuperación de datos muestran el texto de ausencia explícito.

Se verificó el build real en Chrome headless con **API sintética local que
rechaza escrituras**: 1440 y 390 píxeles, sin desbordamiento horizontal,
etiquetas asociadas, tres opciones, selección de NULL y navegación por teclado.
Se inspeccionaron las capturas `target/h2a9-browser/editor-1440.png` y
`editor-390.png`; el informe es `verification.json`. No se usó una sesión real
del administrador ni una API conectada a la base para esta comprobación visual.

## Importadores y elegibilidad

Los importadores siguen desactivados por defecto y sin escrituras. No se cambió
EnEjecucion ni su exigencia de cod_opera. H1/H1.1/H1.2 y las regresiones históricas
continúan verificadas. Fecha de actualización histórica, traslado opcional,
código de crédito opcional, fechas y autores originales, reparto igualitario,
centavos y edictos 0.00 con inferencia conservan las reglas aprobadas.

El planificador solo reconoce compatibilidad NULL cuando recibe evidencia del
esquema actual ligada a la misma captura verificada de catálogos. Una captura
antigua, ausente o con otra huella no acredita esa compatibilidad. La ausencia
auténtica de estado se conserva NULL; un valor explícito no desaparece para
forzar esta regla. Ninguna de estas condiciones autoriza escritura.

DRY-RUN completo repetido del Excel original, captura actual posterior a 008
del **19/11/2026 13:12:55 Guatemala / 19:12:55 UTC**, menor de cinco minutos al
iniciar ambas ejecuciones:

| Resultado | Cantidad |
|---|---:|
| Expedientes | 41 |
| Origen validado; pendientes de otras condiciones | 30 |
| Incidencias particulares en revisión | 11 |
| READY reales | 0 |
| Bloqueos técnicos individuales | 0 |
| Demanda presentada TRUE / fechas válidas | 41 / 41 |
| Cancelado TRUE / FALSE / NULL | 6 / 0 / 35 |
| Transacción TRUE / FALSE / NULL | 0 / 0 / 41 |
| Estado actual desconocido preservado como NULL | 41 |
| Actuaciones vinculadas / pendientes | 250 / 125 |
| Fichas sin asociación | 13 |
| Demandados identificados / totales individuales completos | 51 / 50 |

Desaparecen las causas de incompatibilidad NULL y de decisión de estado solo
por estar ausente. **No desaparecen** catálogos sin correspondencia, otras marcas
no aprobadas, relación con grupos, actor autenticado, inventario de idempotencia
y contrato revisado de persistencia. Por eso ningún caso pasa a READY únicamente
por admitir NULL. Los once casos conservan incidencias en filas 6/12/19/22/23/24/
29/30/31/36/38, hoja 1; siguen los cuatro totales discrepantes en revisión.

[Matriz individual H2A.9](docs/historico-h2a.9/resultado-final/matriz-h2a9.csv)
y [elegibilidad efectiva](docs/historico-h2a.9/resultado-final/eligibilidad.csv).
Los informes base H2A.8 se conservan como evidencia de forma/origen;
para compatibilidad actual usar matriz H2A.9 y contrato-nullable-verificado.csv.
Las causas efectivas por expediente están en decisiones-h2a8.csv, generado
nuevamente a partir de la evaluación actual (el nombre se conserva por compatibilidad).

Todos los resultados repetidos coincidieron byte a byte. Normalización,
distribución financiera, actuaciones, fechas y propuestas originales de catálogo
coincidieron con H2A.8. SHA-256 del Excel intacto:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Prueba de conservación: `docs/historico-h2a.9/resultado-final/verificaciones.txt`.

## Pruebas ejecutadas y fallos

| Ejecución | Resultado |
|---|---|
| Backend relacionadas finales, verify | **287 aprobadas**, cero fallos, errores u omitidas |
| Restauración completa + migración aislada | Dos pruebas ejecutadas y aprobadas, incluidas en las 287 |
| Angular relacionadas | **224 aprobadas**, diez archivos |
| Angular build | Correcto; advertencias de presupuesto SCSS en archivos no modificados |
| Chrome con API sintética | Correcto en 1440/390, teclado y NULL; cero escrituras |
| Backend global final | 729 ejecutadas: 8 fallos, 17 errores, 1 omitida; 703 aprobadas |
| Angular global final | 737 ejecutadas: 736 aprobadas y un fallo previo de login |

La omisión global es exclusivamente la restauración externa, condicionada a
la ruta del respaldo: **sí se ejecutó y aprobó** en la selección anterior con
esas propiedades. No se omiten las pruebas nuevas de API, autorización,
concurrencia, validaciones, JSON, auditoría o esquema sintético.

Comando de referencia backend: Maven verify offline con
`-Dapp.documentos.storage-path=target/h2a9-test-storage`. La ruta se suministró
solo al proceso de pruebas porque faltaba esa propiedad en la configuración
previa; no se modificó configuración real. Sin esa propiedad, la primera
referencia no arrancó 397 pruebas por configuración de documentos.
Referencia comparable con la propiedad: 710 pruebas, ocho fallos y 19 errores.
Los **ocho fallos y 17 errores finales ya estaban en esa referencia**, en las
mismas pruebas y causas; dos errores de carga de LegacyImportConfig no se
reprodujeron. Detalle individual:
[comparación de pruebas globales](docs/historico-h2a.9/pruebas-globales.csv).

Fallos previos agrupados: AutorizacionSucursalTests (seis fallos y 15 errores:
contratos de documentos/categoría, casos de grupos y expectativas anteriores de
registro), VersionesModulosTests (dos fallos de contratos HTTP),
MigracionVersionesModulosTests (dos errores de categoria_id obligatorio en
documentos). El fallo Angular de `login.spec.ts` esperaba un elemento de menú
ausente y se reprodujo antes y después. No se alteraron esas pruebas ni sus
módulos para ocultarlos.

La primera ejecución global posterior detectó una regresión propia: la
sobrecarga de servicio leía un DTO nulo antes de autorizar, afectando once
pruebas de denegación. Se corrigió autorizando primero y se agregó
CasoNullAuthorizationTests. Las once volvieron a pasar en la ejecución global
final. También apareció una vez ConcurrentModificationException al invalidar
MockHttpSession simultáneamente, en código de sesión no modificado; no volvió
a reproducirse en la ejecución final. Se conserva ese registro como riesgo
intermitente, sin afirmar que la ausencia final pruebe su resolución.

Se actualizaron solo dos expectativas anteriores por cambios explícitos de
contrato aprobados: la tabla ahora muestra Sin información con tono neutral
para estado NULL; el test de incompatibilidad JPA de H2A.8 ahora verifica Boolean
y conservación de NULL. No se redujeron aserciones para hacer pasar defectos.

Logs: `target/h2a9-related-corrected.log`, `h2a9-global-corrected.log`,
`h2a9-frontend-related-final.log`, `h2a9-frontend-global-final.log` y
`h2a9-frontend-build-final.log`. Se conservaron también las referencias previas.
Todas las pruebas con escrituras usaron instancias aisladas y datos sintéticos,
salvo la restauración privada del respaldo en otra instancia aislada.

## Archivos y reversión

[Manifiesto de archivos modificados y huellas anteriores/nuevas](docs/historico-h2a.9/archivos-modificados.csv).
Se modificaron modelo Caso, controladores y servicios de casos/registro,
planificador histórico y evidencia de esquema, inicializador aislado y recursos
de pruebas, contratos Angular, campos/editor/vistas/filtro y pruebas relacionadas.
No se cambiaron CasoDto, DB_judicial.sql, migraciones previas, seguridad,
consultas financieras generales, archivos .env o EnEjecucion.

Nuevos: DTO de presencia y entrada completa; pruebas CasoEntradaDto,
CasoNullAuthorization, MarcasHistoricasNullHttp, MarcasHistoricasMigration y
HistoricalNullableCompatibility; historical-null.spec.ts; migración 008;
Apply-HistoricalNullLocal.ps1, HistoricalH2a9Preview.java y
check-historical-null-browser.mjs; este informe y reportes anonimizados.

Para revertir código **sin perder cambios anteriores**, usar exclusivamente las
copias previas de `target/h2a9-before/`, conservadas además fuera del repositorio
en el directorio privado `code-before`. El manifiesto identifica cada origen.
Comparar primero las huellas finales para detectar modificaciones posteriores;
no sobrescribirlas sin revisión. Restaurar solo esos archivos y retirar solo
los archivos nuevos enumerados. No usar reset, stash, clean ni restauración
global del repositorio, que contiene numerosos cambios previos sin seguimiento.

La reversión SQL no se ejecutó. Antes de restaurar NOT NULL, consultar si existe
NULL en cualquiera de las dos columnas. Si hay NULL, **detenerse** y conservarlos;
no COALESCE a false ni eliminar registros. Si no hay NULL, tras revisión y
autorización se pueden restaurar NOT NULL y DEFAULT false en ambas columnas,
en transacción y con tiempos de bloqueo acotados. Estado_id no se revierte,
pues ya era opcional. No ejecutar una versión antigua con boolean primitivo
contra datos que contengan NULL.

Riesgos y pendientes antes de H2B: resolver los 25 fallos/errores globales
preexistentes y la intermitencia de sesión; confirmar catálogos y otras marcas,
resolver las once incidencias y 13 fichas; preparar contrato/auditoría/ledger,
actor autenticado, idempotencia, reversión por lote y correlativos transaccionales.
El éxito de estas pruebas no autoriza importar datos reales. La autenticación
del administrador real no se ensayó con sus credenciales; se conservó íntegra
su fila y se verificó el flujo HTTP con usuarios sintéticos aislados.
