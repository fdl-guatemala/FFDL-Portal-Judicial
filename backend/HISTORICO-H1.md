# Migración histórica — H1

## Alcance y contrato revisado

Módulo `com.ffdl.webjudicial.historico`, independiente del importador periódico
`legacy` de EnEjecucion. Usa la dependencia POI existente sin actualizarla ni
añadir dependencias. Lee bytes OOXML `.xlsx`/`.xlsm` exclusivamente en memoria.
No hay repositorios, entidades nuevas, endpoints, sondeo automático, transacciones,
acceso a PostgreSQL, ejecución de macros ni evaluador de fórmulas.

Se revisaron `Caso`, `Demandado`, `Actuacion` y `ActuacionDto`:

- Caso se identifica lógicamente por sucursal + correlativo. `noExpediente` y
  `noProceso` son campos separados de hasta 50 caracteres; ninguno debe confundirse
  automáticamente con el correlativo físico ni con el otro número.
- La fecha de traslado jurídico del caso es obligatoria. Este lector no inventa
  fechas faltantes ni crea casos que no cumplan ese contrato.
- Actuación requiere caso, fecha y descripción. El autor original y el alcance
  general/individual no se pueden deducir de nombres de hojas o demandados.
- Los importes de Demandado son individuales. H1 no toma fórmulas financieras,
  suma saldos, reparte montos ni modifica sus valores.

## Lectura y asociaciones

La inspección del ejemplo permitió confirmar el resumen y las tablas de ficha:

- Resumen: se reconoce por encabezados `Correlativo fisico`, `No.De expediente`,
  `Sucursal`, `ultima gestion`, normalizando acentos, espacios y puntuación.
  `fecha de actualizacion` y `No. De Proceso` se reconocen cuando existen.
- Fichas: encabezados `FECHA` y `GESTIONES`, `DESCRIPCION` o el formato observado
  en la última hoja: `ACCIONES REALIZADAS`. Se buscan en las primeras 21 filas.
  Se permiten celdas combinadas; se toma el valor del ancla, sin expandirlo ni
  multiplicar descripciones en filas adyacentes.
- Los encabezados determinan las columnas, no su posición. Encabezados repetidos,
  múltiples resúmenes y hojas desconocidas se reportan sin adivinar su estructura.
- Las filas de resumen sin identificadores ni información de última gestión o
  actualización se reportan como filas sin evidencia de expediente; no se convierten
  totales financieros o filas vacías de plantilla en casos.
- Las fórmulas de última gestión/actualización solo se interpretan si son una
  referencia directa a una celda de una ficha reconocida, por ejemplo
  `'Ficha 001'!$H$3`. Se verifica hoja, coordenada, contenido no vacío y unicidad
  del destino. No se evalúan fórmulas, cachés, nombres definidos, expresiones,
  funciones ni vínculos externos. No se siguen hipervínculos ni se consulta la red.
- Una referencia estructural explícita sirve para vincular la fila del resumen
  con su ficha dentro del libro, incluso con los identificadores anonimizados.
  Esto **no equivale a identificar un caso existente en PostgreSQL**.
- Si dos referencias de una fila señalan fichas distintas, una referencia no es
  válida, varias filas reclaman una ficha, hay casos duplicados o identificadores
  verificables contradictorios, se bloquea esa asociación.
- Los identificadores de ficha solo se contrastan con los del mismo tipo en el
  resumen. El proceso de la ficha se conserva aparte del expediente del resumen.
  No se comparan ambos como si fueran equivalentes. No se usan nombres de personas
  ni números extraídos del nombre de la hoja como clave o fallback.
- Duplicados: sucursal + correlativo y sucursal + expediente cuando hay datos;
  si la sucursal falta, se agrupan conservadoramente los identificadores repetidos
  con sucursal vacía para revisión, sin elegir un ganador.
- Las fichas no vinculadas se inspeccionan igualmente. Sus filas generan incidencias
  de asociación pendiente, pero no entran en el conteo de actuaciones válidas.
- Solo la tabla de gestiones produce actuaciones; ni la columna última gestión del
  resumen ni los campos de última gestión en la cabecera de ficha se agregan otra vez.
  La numeración y las fórmulas auxiliares fuera de fecha/descripción se ignoran.

Los códigos numéricos enteros se conservan mediante lectura decimal OOXML exacta;
se rechazan formatos visuales ambiguos, negativos y más de 15 dígitos. No se usa
double para normalizar identificadores. Las fórmulas en identificadores no son
valores verificables y se reportan como pendientes/error, no se usa su caché.

## Fechas y actuaciones

Se aceptan fechas Excel nativas con formato de fecha, sin componente horario,
respetando calendario 1900/1904 y rechazando el día ficticio 60 del calendario 1900.
Se admite texto ISO estricto. Para textos con barras y año de cuatro dígitos:
si ambos componentes pueden ser mes y son distintos, se reporta `DATE_AMBIGUOUS`;
si solo una interpretación es posible se valida esa fecha. No se presupone que
el control histórico tenga la convención mes/día del archivo periódico EnEjecucion.
Meses sin día/año, fechas imposibles o formatos desconocidos son `DATE_INVALID`.
Blancos son `DATE_MISSING`. No se inventa el día primero de un mes.

Las actuaciones sin descripción textual, con fecha incompleta/ambigua o fórmulas
en esos campos producen errores con coordenadas. Una actuación válida en H1
significa fecha y descripción válidas con asociación interna verificable; todavía
no significa que pueda insertarse conforme a autor, alcance y entidades del sistema.

## Configuración y reporte

```properties
historical.migration.enabled=false
historical.migration.dry-run=true
```

La configuración desactivada no crea el bean. Activar `enabled=true` solo habilita
el lector interno; no importa archivos automáticamente. Activar el módulo con
`dry-run=false` impide su arranque. No existe un método de escritura.

Uso interno:

```java
HistoricalReport report = reader.read(bytes, "control-abogado-origen-estable");
```

El namespace de origen es obligatorio, estable y lo debe definir quien proporciona
el archivo; no se infiere del nombre de una persona. El reporte conserva:

- SHA-256 del archivo (`snapshot`).
- Expedientes detectados, identificadores separados, ubicación de resumen y ficha
  vinculada cuando corresponda.
- Actuaciones válidas, fecha, descripción, caso de origen y coordenada.
- Incidencias con gravedad, código, número ordinal de hoja y fila Excel (desde 1;
  hoja/fila 0 corresponde a archivo).

No se imprimen nombres de hojas, que pueden contener nombres personales. Los
datos interpretados del reporte son sensibles: no registrarlo con `toString` ni
en logs. El lector no emite logs. Solo los contadores/códigos se utilizaron en
la revisión del ejemplo. No se guarda el archivo de ejemplo en el repositorio.

Límites protectores: 20 MiB comprimidos, 100 MiB descomprimidos, 5.000 entradas
ZIP únicas, 200 hojas y 10.000 filas por hoja. Archivo corrupto o fuera de límites:
error de archivo; nunca se presenta como migración exitosa.

## Preparación de idempotencia

`sourceId`: SHA-256 de namespace estable + identificador interno de hoja OOXML +
fila Excel. Se conserva al modificar el contenido de esa fila. `fingerprint` de
actuación: SHA-256 de fecha interpretada + descripción. `snapshot`: versión binaria
del archivo. No son IDs de PostgreSQL ni crean una tabla de correspondencias.

No se promete deduplicación durable: insertar/eliminar filas o recrear hojas puede
cambiar localizadores. Copiar libros con el mismo namespace exige revisión. Una
futura conciliación debe considerar caso, sourceId, fingerprint y cambios del libro;
no deduplicar globalmente solo por fecha/descripción ni por hash de contenido.

## Validación ejecutada

17 de noviembre de 2026, JDK 25, Maven local 3.10.0:

```text
-Dtest=HistoricalMigrationTests,LegacyImportTests verify
```

Resultado final: **31 pruebas aprobadas** (10 H1 y 21 legacy), 0 fallos, 0 errores,
0 omitidas. Compilación y empaquetado JAR correctos, `BUILD SUCCESS`.
Maven emitió advertencias HTTP 401 al consultar metadatos de repositorios de
Flyway/Redgate; no impidieron la verificación. No se alteraron repositorios ni
credenciales para resolver esas advertencias.

Pruebas sintéticas de H1: referencias y coordenadas, ficha huérfana sin unión por
nombre, fechas ambiguas/incompletas, fórmulas sin caché ni evaluación, duplicados,
varios propietarios, conflicto de procesos, referencias vacías, descripción ausente,
encabezado alternativo observado, origen/snapshot/fingerprint, configuración
desactivada y bloqueo de escritura. El fixture XLSM contiene un proyecto VBA inerte
sintético: comprueba que el contenedor macro se lee, no que una macro funcional se
ejecute. También se corrieron las 21 regresiones de EnEjecucion.

La primera ejecución detectó un fallo del fixture huérfano: `setCellValue` no
eliminaba su fórmula previa en POI. Se corrigió con `setBlank` antes de escribir
texto y se repitió la verificación. No era una asociación por nombre del lector.
No se ejecutó la suite global, pues sus contextos inicializan scripts SQL y
migraciones en Testcontainers; no se ejecutaron migraciones en esta entrega.

### Resultado del archivo proporcionado

`ejemploExcelAbogado.xlsm`: 50 hojas, una resumen y 49 fichas reconocidas.

| Concepto | Resultado |
|---|---:|
| Filas de expediente detectadas | 41 |
| Fichas vinculadas internamente | 37 |
| Fichas huérfanas o sin correspondencia verificable | 12 |
| Actuaciones válidas con vínculo interno | 255 |
| Advertencias | 223 |
| Errores | 9 |

Errores: ocho fechas inválidas/incompletas y una descripción ausente.
Advertencias: 114 filas de actuación con asociación no resuelta, 49 fichas con
autor/alcance pendiente, cuatro expedientes sin ficha verificable, 41 identidades
de base de datos no resueltas, 12 fichas huérfanas, dos filas de resumen sin
evidencia de expediente y un aviso de macros no ejecutadas. Los conteos de
incidencias pueden referirse a la misma fila; no son categorías excluyentes.

La lectura Java y comparación de bytes antes/después confirmó original intacto.
SHA-256 observado:
`35c1268e7c65acad18243fe3de7d81bc8d1ce9d5ab0aa66b4522cb57f83c78e6`.
El original estaba abierto por otro proceso y `Get-FileHash` no pudo abrirlo;
la verificación de integridad se realizó con la lectura Java de solo lectura.
El análisis local no arrancó Spring Boot ni se conectó a PostgreSQL.

## Riesgos y pendientes

La anonimización impide validar todos los identificadores contra el libro real;
no asumir que las 41 filas son casos migrables. Requieren resolución de sucursal,
correlativo, fecha de traslado, campos que excedan contratos y correspondencia con
las entidades existentes. No se crean IDs ni se infiere que el dueño del archivo
sea el autor de cada actuación. No se asocia una actuación a un demandado por su
nombre ni se supone que todas sean generales.

Resolver con el responsable histórico las 12 fichas sin enlace, cuatro expedientes
sin ficha, fechas incompletas, autoría, alcance, formatos regionales, identificadores
duplicados entre sucursales desconocidas, límites de campos y estabilidad de origen.
Los enlaces que apunten a expresiones/hipervínculos en otros archivos quedan fuera
del contrato soportado y deben revisarse, no seguirse automáticamente.

## Archivos y reversión exclusiva de H1

Nuevos:

- `src/main/java/com/ffdl/webjudicial/historico/config/HistoricalMigrationConfig.java`
- `src/main/java/com/ffdl/webjudicial/historico/dto/HistoricalReport.java`
- `src/main/java/com/ffdl/webjudicial/historico/service/HistoricalWorkbookReader.java`
- `src/test/java/com/ffdl/webjudicial/historico/HistoricalMigrationTests.java`
- Este documento.

Modificado: `src/main/resources/application.properties`, únicamente el bloque
`historical.migration.*`, conservando todos los ajustes previos.

Para desactivar, `historical.migration.enabled=false` y reiniciar. Para revertir
exclusivamente H1, revisar cambios posteriores y retirar los paquetes `historico`
de main/test, este documento y solo las dos propiedades `historical.migration.*`.
Conservar `legacy`, su dependencia POI, configuración y todos los cambios locales
anteriores. El material de inspección temporal quedó en `target/legacy-review/`.
No usar reset, stash ni restauración global. No hace falta recuperar datos ni SQL.
