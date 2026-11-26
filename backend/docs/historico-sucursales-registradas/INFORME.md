# Registro autorizado de sucursales y ejecución H1.2 con catálogo real

17 de noviembre de 2026. Se crearon exclusivamente las tres sucursales autorizadas
y se ejecutó H1.2 en DRY-RUN. Los códigos son **internos del Portal Judicial**,
no códigos oficiales de la institución.

## Destino y forma de registro

PostgreSQL local `webjudicial`, usuario `webjudicial`, `127.0.0.1:5433`, contenedor
`webjudicial-dev-db-1` del proyecto Compose `webjudicial-dev`. Se verificaron
identidad del contenedor, etiquetas del proyecto y publicación solo en loopback.
Antes de actuar existían cero sucursales, casos y actuaciones.

Se revisaron DTO, entidad y servicio actuales: código no vacío/único de hasta
10 caracteres, nombre no vacío de hasta 100. Los tres valores autorizados cumplen
esas validaciones. No se modificaron modelo, validaciones ni esquema.

Se utilizó **SQL transaccional**, alternativa expresamente autorizada. La API
requiere sesión Admin y no hay credenciales del administrador disponibles en la
configuración revisada. No se intentaron contraseñas, no se creó un usuario temporal,
no se alteró la cuenta Admin y no se afirmó haber autenticado esa cuenta.

La transacción revisada en [registro-controlado.sql](registro-controlado.sql)
bloqueó la tabla para evitar altas concurrentes, comprobó destino, ausencia de
sucursales/nombres/códigos y estado operativo esperado, insertó las tres filas y
comprobó el resultado antes de COMMIT. Las restricciones originales permanecieron
activas. No se reiniciaron secuencias ni se impusieron IDs manualmente.

**No repetir el script:** sus guardas rechazan cualquier catálogo no vacío.

## Catálogo registrado

| ID asignado por PostgreSQL | Nombre | Código interno | Expedientes del Excel |
|---|---|---|---:|
| 694 | Guatemala | GUA | 22 |
| 695 | Mazatenango | MAZ | 15 |
| 696 | Quetzaltenango | QUE | 4 |
| **Total** | **3 sucursales** | **3 códigos distintos** | **41** |

La validación final confirmó exactamente tres registros, sin nombres ni códigos
duplicados, incluso al comparar caja/espacios exteriores. La numeración de IDs
continúa la secuencia existente; no se supuso que los IDs empezarían en 1.
El Admin ID 2 y los siete roles/cuatro estados conservados no se modificaron.

Se exportó el catálogo desde PostgreSQL bajo una conexión de solo lectura:
[catalogo-real.csv](catalogo-real.csv). No es una propuesta ficticia.

## H1.2 con datos de referencia reales

Se recompilaron las fuentes vigentes del lector/planificador con Java 25 y POI
local y se ejecutaron sin modificarlas. El libro fue
`Reporte de procesos judiciales.xlsm`, desde Descargas, en solo lectura.
No se ejecutaron macros, fórmulas ni SQL desde el planificador.

Snapshot del Excel:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Plan generado:
`b05bf61e5596f3d6b83e1479f103fdecd0aeb37c9c4d81eb2b1f1ee85a19d61b`.

El catálogo de H1.2 vincula cada nombre aprobado con una referencia SHA-256 basada
en la identidad de esta base/tabla y el ID real de sucursal. La correspondencia
puede revisarse en [referencias-catalogo.csv](referencias-catalogo.csv), junto con
los fingerprints del catálogo/inventario. No se dedujeron sucursales de nombres
de personas u hojas.

También se consultó en modo de solo lectura la ocupación real de casos:
[ocupacion-real.csv](ocupacion-real.csv). Está vacío, con cabecera, porque no hay
casos persistidos. El inventario cubre explícitamente las tres sucursales y guarda
su instante de captura en [captura-inventario-epoch.txt](captura-inventario-epoch.txt).
La ocupación vacía es un resultado observado, no una suposición. Su validez queda
limitada al instante de captura; revalidar antes de cualquier futura escritura.

No se suministraron correspondencias manuales confirmadas. Se pasó un auxiliar
vacío; no se inventaron asignaciones para resolver las fichas pendientes.

### Correlativos por sucursal

| Sucursal | Expedientes | Históricos conservados | Nuevos propuestos |
|---|---:|---:|---|
| Guatemala (694) | 22 | 22 | Ninguno |
| Mazatenango (695) | 15 | 14 | **1**, para hoja 1, fila 5 |
| Quetzaltenango (696) | 4 | 4 | Ninguno |
| **Total** | **41** | **40** | **1 propuesta** |

Los 40 históricos se conservan sin colisión detectada dentro de sus sucursales
y frente al inventario capturado. No se publican sus valores individuales.
El correlativo de la fila 5 estaba representado como fecha y no se reinterpretó
su serial como correlativo. El plan propone el primer entero positivo libre de
Mazatenango, considerando todos los históricos válidos reservados del lote.

**La propuesta 1 no se insertó en casos ni en contadores PostgreSQL**, no sustituye
el dato del Excel y no se usó para vincular ninguna ficha. El reparto es independiente
por sucursal. La continuidad definitiva MAX + 1 y su transacción siguen fuera de
esta entrega, reservadas a H2 autorizado.

### Expedientes, fichas y actuaciones

| Resultado | Cantidad |
|---|---:|
| Expedientes reconocidos | 41 |
| Fichas reconocidas | 49 |
| Fichas vinculadas internamente | 36 |
| Fichas pendientes | 13 |
| Filas de actuación | 376 |
| Actuaciones con fecha válida | 368 |
| Actuaciones válidas vinculadas | 250 |
| Pendientes por asociación, con fecha válida | 117 |
| Pendientes por fecha | 8 |
| Actuaciones pendientes, total | 125 |
| Excluida de evaluación por descripción ausente | 1 |

Conciliación: **368 = 250 + 117 + 1**; **376 = 250 + 125 + 1**.
Las sucursales del resumen ya tienen correspondencia real, pero eso no agrega
identificadores originales o sucursal a las fichas ni resuelve vínculos por sí solo.
No se promovieron actuaciones basándose en el correlativo propuesto.

## Incidencias pendientes

Se conservaron como procedencia H1/H1.1 **190 WARNING y 11 ERROR**, sin ocultar
problemas de origen por haber generado un plan nuevo:

| Causa de origen | Cantidad | Impacto |
|---|---:|---|
| DATE_INVALID | 8 | ERROR bloqueante |
| DESCRIPTION_MISSING_OR_INVALID | 1 | ERROR bloqueante |
| IDENTIFIER_TYPE_AMBIGUOUS | 2 | ERROR bloqueante |
| AUTHOR_AND_ACTION_SCOPE_UNRESOLVED | 49 | WARNING bloqueante |
| DATABASE_IDENTITY_UNRESOLVED | 1 | WARNING bloqueante de origen |
| ACTION_ASSOCIATION_UNRESOLVED | 119 | WARNING revisión |
| CASE_WITHOUT_VERIFIED_SHEET | 5 | WARNING revisión |
| ORPHAN_OR_UNRESOLVED_SHEET | 13 | WARNING revisión |
| SUMMARY_ROW_WITHOUT_CASE_EVIDENCE | 2 | WARNING informativo |
| MACROS_NOT_EXECUTED | 1 | WARNING informativo |

La identidad original con correlativo inválido sigue figurando como incidencia;
la propuesta no borra ese dato histórico ni equivale a crear un caso. Los nombres
de incidencias H1 no implican que se consultaran o vincularan casos existentes:
la tabla casos permanece vacía.

Las decisiones nuevas de H1.2 son 40 `PRESERVED`, una `PROPOSED` con inventario
verificado y una fórmula en `REVIEW`. La fórmula de hoja 1, fila 19, columna 6
referencia hoja 25, fila 3, columna 2, etiquetada como **número de proceso**.
Persiste `FORMULA_TARGET_NOT_LITERAL_EXPEDIENTE`: no aceptar ese valor como
expediente sin una equivalencia explícita y evidencia suficiente. Esto mantiene
una ficha/cinco actuaciones pendientes, además de las 12 fichas anteriores.

Los conteos de incidencias no son casos únicos y pueden superponerse. Las 250
actuaciones válidas siguen siendo válidas internamente en DRY-RUN, no listas para
insertar sin revisar autoría, alcance y demás condiciones judiciales.

## Artefactos y validaciones

- [h12-catalogo-real.csv](h12-catalogo-real.csv): reporte completo anonimizado con
  coordenadas, hashes de origen, estados, causas, propuesta y snapshots.
- [correspondencias-plantilla.csv](correspondencias-plantilla.csv): plantilla nueva
  para las 13 fichas pendientes, ligada al nuevo catálogo; no está completada ni aplicada.
- Catálogo, inventario y captura indicados arriba, procedentes de SELECT/COPY TO
  STDOUT de solo lectura.
- Script de alta puntual con sus guardas, sin DDL y separado de migraciones.

La comparación binaria antes/después confirmó **Excel idéntico**. La consulta
final confirmó exactamente tres sucursales y **cero casos, actuaciones, demandados,
grupos, documentos y filas de correlativos_sucursal**. No se crearon usuarios.

No se modificó código productivo ni importadores. El ejecutor temporal está en
`backend/target/legacy-review/RunRegisteredBranches.java`, sin contraseñas ni datos
personales. No se volvió a ejecutar JUnit/Maven: esta tarea registró los tres datos
autorizados y ejecutó H1.2 real sin cambios de implementación. No se afirma una
nueva ejecución de la suite de pruebas.

Los códigos y nombres de sucursal son los autorizados expresamente. No se
exportan nombres de demandados, números judiciales, fechas, fórmulas o importes.
Los cambios locales previos se conservaron. No se modificaron modelo, validaciones,
esquema, Excel, frontend, contraseñas o configuración. No se inició H2, no se
importaron expedientes/actuaciones y no hubo commits, push o despliegues.

Pendiente: revisar/confirmar las correspondencias manuales de fichas, las ocho
fechas, la descripción ausente, la semántica expediente/proceso y la autoría/alcance.
Una eventual retirada de las tres sucursales requeriría nueva autorización y
comprobar ausencia de dependencias, sin CASCADE; no se ejecutó ninguna reversión.
