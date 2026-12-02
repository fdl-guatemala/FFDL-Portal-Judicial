# Configuracion aislada de pruebas

Requisitos: JDK 25, Docker en ejecucion y acceso inicial a Maven Central/Docker Hub.
No se necesitan variables de PostgreSQL, JWT ni credenciales de desarrollo.

Desde `backend`:

```powershell
.\mvnw.cmd test
```

En IntelliJ: recargar el proyecto Maven tras cambiar el POM. Ejecutar los tests
de `src/test/java` con JUnit, o el objetivo Maven `test`. Usar el modulo backend
y JDK 25. No es necesario seleccionar un perfil ni configurar una BD local.
El procesamiento Maven de recursos de test debe estar habilitado: copia el
esquema consolidado `../database/schema.sql` y los catálogos `data.sql` a
`test-db` en el classpath. Las pruebas de migraciones conservan sus fixtures
históricos por separado.
Si el runner de IntelliJ no copia estos recursos, delegar la ejecucion a Maven.

El classpath de pruebas tiene configuracion independiente y un inicializador
registrado en `META-INF/spring.factories`, utilizado por los contextos Spring Boot
tambien fuera de Maven. Fuerza el perfil exclusivo `test`, conexion y credenciales
del contenedor y desactiva AdminBootstrap, DevSeed, Flyway y SQL init de Spring.
Una guarda previa a crear los beans rechaza cambios de conexion o reactivaciones.
La URL de reserva apunta a un puerto cerrado, nunca a la configuracion local.

Testcontainers 2.0.5 (version gestionada por Spring Boot) crea PostgreSQL 17 Alpine
con puerto aleatorio, credenciales efimeras y sin montar volumenes existentes.
El esquema se inicializa una vez por contenedor con el SQL de produccion sin
modificarlo. Hibernate solo valida. No hay H2 ni fallback a una BD externa.
Si Docker, la imagen o el script no estan disponibles, los contextos fallan;
las pruebas no se omiten automaticamente.

Se comparte un contenedor nuevo por JVM para la suite; no se reutiliza entre
ejecuciones y se elimina al cerrar la JVM (Testcontainers/Ryuk tambien realiza
limpieza). Las pruebas de integracion existentes mantienen transacciones con
rollback. JUnit se ejecuta sin paralelismo para evitar interferencias entre
contextos y fixtures. Las futuras pruebas que escriban deben conservar rollback.
Las pruebas unitarias puras usan mocks y no arrancan Docker.

Todos los cambios de infraestructura y dependencias son de alcance `test`;
no afectan al artefacto de produccion, Docker Compose ni sus datos/volumenes.

## Reportes consolidados en R5.3

`GET /api/reportes/catalogo` conserva `entidades` y agrega `modalidades`,
`consolidados` y `operadoresNulos`. Cada perfil publica las rutas aprobadas,
el origen y la ruta de cada campo, su clave canónica y sus alias. Una ruta
opcional hace anulables sus campos aunque la columna de origen sea obligatoria.
`mismoExpediente` marca la asociación directa que el plan valida por ID de
demandado e ID de expediente.

El `modo` opcional por hoja toma los valores `independiente` (predeterminado)
y `consolidada`. Los operadores `esNulo` y `noEsNulo` del perfil consolidado
comprueban nulidad SQL y admiten `valor` omitido o explícitamente nulo. El
catálogo independiente conserva sus operadores. Una solicitud inválida recibe
400. En `modalidades`, `ejecutable` indica disponibilidad de vista previa y
`exportable` indica disponibilidad de Excel. Ambas capacidades están
habilitadas para `consolidada`. Las hojas mixtas reutilizan el mismo plan de
la vista previa para contar y leer en una sola instantánea de lectura
repetible. Se conservan el orden solicitado, el presupuesto de R3 y el
empaquetado completo en memoria. Los encabezados consolidados se califican
con el origen, por ejemplo «Documento · Nombre» y «Demandado · Nombre».

La vista previa utiliza el mismo origen y filtros para conteo y página dentro
de una transacción de lectura repetible. El plan usa solo expresiones de
catálogo, valores parametrizados y orden con nulos al final y desempate por
PK principal. Las asociaciones opcionales conservan valores nulos. Una
actuación o documento con demandado de otro caso queda excluido como en R2.

El contrato admite libros mixtos de entidades principales distintas. Se conserva
una hoja por principal y el máximo de cinco. Para repetir una principal habría
que aprobar identidades de hoja independientes de la entidad, nombres Excel
únicos sin distinguir mayúsculas y su representación en auditoría. Los nombres
actuales de hojas se conservan. Cada evento nuevo guarda en el JSON existente
`modo` y `entidadesRelacionadas` por hoja. Se registran los orígenes de
campos usados en columnas, filtros u orden, excluyendo la entidad principal
y las uniones técnicas. Los eventos históricos se leen como independientes
con una lista vacía y el registro almacenado conserva su forma original.
Se audita antes de abrir la respuesta de descarga. Los fallos de generación
o de auditoría rechazan el libro completo.

### Verificación de `uq_casos_grupo` en el entorno objetivo

Para verificar la ruta Grupo → Expediente, ejecutar con un usuario de lectura
en la base objetivo la siguiente consulta de metadatos.

```sql
BEGIN TRANSACTION READ ONLY;
SELECT pg_get_constraintdef(c.oid) AS definicion
FROM pg_constraint c
JOIN pg_index i ON i.indexrelid = c.conindid AND i.indrelid = c.conrelid
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attname = 'grupo_id'
WHERE c.conrelid = 'casos'::regclass
  AND c.conname = 'uq_casos_grupo'
  AND c.contype = 'u' AND c.convalidated AND c.conkey = ARRAY[a.attnum]
  AND i.indisunique AND i.indisvalid AND i.indisready AND i.indislive
  AND i.indpred IS NULL AND i.indexprs IS NULL;
ROLLBACK;
```

Usar el mismo `search_path` que la aplicación. Debe devolver una fila con
`UNIQUE (grupo_id)`. El servicio comprueba la restricción y el índice en la
misma transacción, con un bloqueo de lectura sobre la tabla. Si la unicidad
requerida falta o difiere, responde 503 para la consulta basada en Grupos y
rechaza el libro completo si incluye esa hoja. La prueba
`VistaPreviaTests.postgresqlImpideVincularUnGrupoADosCasosInclusoEnSucursalesDistintas`
comprueba también el rechazo de un vínculo duplicado en PostgreSQL aislado.

### Planes de ejecución de R5.2

`PlanReportePostgresTests` ejecuta `EXPLAIN (ANALYZE, BUFFERS)` sobre los
planes reales de conteo y página. Usa datos sintéticos con rollback en
PostgreSQL 17, con 8 sucursales, 16.000 expedientes, 8.000 grupos,
32.000 demandados y 32.000 documentos.

| Escenario | Filas filtradas | Conteo | Página de 25 |
| --- | ---: | ---: | ---: |
| Documentos por sucursal | 2.000 | 16,9 ms | 22,7 ms |
| Documentos global | 16.000 | 56,7 ms | 56,9 ms |
| Grupos global | 8.000 | 3,1 ms | 12,4 ms |

Una medición local con búferes calientes. Para documentos por sucursal,
PostgreSQL utilizó el índice existente `uq_caso_sucursal_correlativo` y
`demandados_pkey`. En el alcance global eligió barridos, uniones hash y
ordenamiento top-N. Para Grupos pudo omitir la unión de expedientes en
el conteo. No se incorporaron índices con esta evidencia. Los planes
completos figuran en el XML Surefire de `PlanReportePostgresTests`.

### Medición de exportaciones de R5.3

Desde `backend`, con Docker y Java 25:

```powershell
.\mvnw.cmd '-Dtest=ExportacionConsolidadaPostgresTests' '-Dreportes.r53.perf=true' '-DargLine=-Xmx2304m' verify
```

La prueba mide el servicio real con PostgreSQL 17 de Testcontainers,
incluidos conteo, lectura, generación XLSX y auditoría. Realiza un
calentamiento corto y muestrea el heap cada 10 ms. La salida se consume
sin guardar archivos. El informe Surefire conserva los bytes y tiempos.
Las tres variantes devuelven 49.984 filas en dos hojas. La comparación
equivalente mantiene las mismas columnas y el libro mixto agrega dos
columnas relacionadas en Documentos. Otra prueba confirma un cambio
concurrente después del primer conteo y comprueba que ambas hojas del
libro mantienen el valor de la instantánea original.

Resultados de la verificación final con 2.304 MiB de heap máximo. El pico
mide heap total observado durante cada exportación. Las celdas incluyen
los encabezados.

| Modalidad | Celdas | Tiempo | Heap pico | Bytes XLSX |
| --- | ---: | ---: | ---: | ---: |
| Independiente | 449.874 | 8,94 s | 545,5 MiB | 1.514.863 |
| Consolidada equivalente | 449.874 | 12,09 s | 597,1 MiB | 1.514.910 |
| Mixta cerca del límite | 499.860 | 11,79 s | 625,6 MiB | 1.693.670 |

La corrida anterior registró 9,24 s, 8,45 s y 9,53 s respectivamente.
El tamaño del XLSX equivalente fue prácticamente igual en ambas
corridas. La diferencia de tiempos varió entre ejecuciones. Estas cifras
son mediciones locales sintéticas y deben contrastarse con el volumen y
la distribución del entorno objetivo.
