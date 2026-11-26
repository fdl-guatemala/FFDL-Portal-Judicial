# Integración legacy — Entrega 1

> Contrato actualizado por [Entrega 1.1](LEGACY-ENTREGA1.1.md): cod_opera numérico,
> codcre_mig opcional, formatos de fecha, coma decimal y comprobación financiera
> opcional. Las restricciones provisionales descritas abajo son históricas donde
> difieran de esa revisión.

## Alcance y diagnóstico

El backend es un monolito modular por dominio (`com.ffdl.webjudicial`). No existía
un lector Excel ni una dependencia XLSX. Este módulo agrega Apache POI `poi-ooxml`
6.0.0 para interpretar el formato, sin cambiar versiones existentes. Referencias:
[distribución oficial](https://poi.apache.org/download.html) y
[lectura de hojas y tipos de celda](https://poi.apache.org/components/spreadsheet/quick-guide.html).

No hay controladores HTTP, repositorios, entidades, transacciones, credenciales,
escrituras SQL ni cambios al sistema legacy. No se modifican frontend, permisos,
tablas o migraciones. El sondeo solo se registra cuando `enabled=true`.
`dry-run=false` impide arrancar el módulo activo: esta entrega no tiene modo de escritura.

## Contrato provisional de exportación

No se recibió un Excel real ni diccionario legacy. Para evitar aceptar silenciosamente
archivos incompletos, el contrato inicial es estricto y debe verificarse con una muestra:

- Solo `.xlsx`, una hoja, encabezados en la primera fila, sin celdas combinadas.
  Los encabezados se normalizan con espacios exteriores y mayúsculas/minúsculas.
  No dependen de su posición; los duplicados son error. Columnas adicionales generan
  una advertencia sin reproducir su nombre libre en el reporte.
- Se requieren las 20 columnas enumeradas en `LegacyValidator.COLUMNS`.
  Requerir la columna no significa exigir un valor en todas sus filas.
- `cod_opera` y `codcre_mig` deben tener texto no vacío. No se elige ninguno como
  identificador canónico ni se supone que sean equivalentes. Repetir cualquiera,
  ignorando espacios exteriores y diferencias de caja, invalida **todas** las filas
  afectadas, incluyendo las F. `cod_regist` no se usa para identificar créditos.
  Los códigos numéricos se rechazan para evitar pérdida de ceros iniciales o precisión.
- `en_ejecuc`: solo `V` o `F` tras quitar espacios exteriores. Minúsculas, blancos,
  booleanos y otros valores son inválidos. No se convierten valores desconocidos.
- Importes: `mon_aproba`, `cap_vencid`, `cap_mora`, `int_mora`, `mor_actual`,
  `total_mora`, `monto_cuot`. Se validan individualmente como decimales con punto,
  sin separadores de miles, monedas ni notación exponencial en texto. Las celdas
  numéricas Excel se convierten con `BigDecimal.valueOf`, sin sumas ni redondeos.
  Se admiten signos y no se impone escala porque no se proporcionó esa regla.
  Un blanco produce `AMOUNT_MISSING`; cero es válido y no produce esa advertencia.
- `fch_ultpag` y `fch_evento`: fecha ISO estricta `yyyy-MM-dd` en texto o fecha Excel
  con formato de fecha y sin fracción horaria. Se respeta el calendario 1900/1904;
  se rechaza el día ficticio 60 del calendario 1900. Ausencia: advertencia.
  No se interpreta automáticamente `dd/MM/yyyy` ni una fecha con hora.
- Los demás campos se leen sin deducir su semántica. En particular, `dmor_actua`
  y `diapag_cuo` no se tratan como dinero ni se derivan de otros campos.
- Fórmulas, errores Excel y booleanos no se evalúan ni se convierten: invalidan la fila.
  Se omiten filas completamente vacías. Una exportación sin filas es error de archivo.
- Límites: 20 MiB comprimidos, 100 MiB descomprimidos, 1.000 entradas ZIP y
  50.000 filas de datos. Se conservan las protecciones ZIP de POI.

El resultado `LegacyReport` separa total de filas, elegibles, excluidas e inválidas.
Las categorías son excluyentes: una fila V o F con errores cuenta como inválida.
Cada incidencia incluye fila Excel (empieza en 1), columna conocida, gravedad y código;
fila 0 indica un problema estructural del archivo. No incluye datos personales,
identificadores de crédito, importes, nombres de archivo ni rutas. Un archivo
ilegible o sin estructura válida no permite contar filas confiablemente: total 0
y error de archivo, nunca un éxito. Las advertencias no invalidan por sí solas.

## Activación y desactivación

Por defecto en `application.properties`:

```properties
legacy.import.enabled=false
legacy.import.dry-run=true
legacy.import.directory=
legacy.import.poll-interval=60s
legacy.import.stability-window=120s
```

Para activar, configurar externamente (argumentos Spring Boot, sin editar `.env`):

```text
--legacy.import.enabled=true
--legacy.import.dry-run=true
--legacy.import.directory=C:/exportaciones-legacy
--legacy.import.poll-interval=60s
--legacy.import.stability-window=120s
```

Usar un directorio dedicado con permiso de lectura y enumeración. No se crea la carpeta.
No se necesita permiso de escritura sobre ella. Directorio inaccesible: reporte
`DIRECTORY_UNAVAILABLE`, sin exponer rutas. Los intervalos deben ser positivos.
Desactivar con `--legacy.import.enabled=false` y reiniciar. No hay recarga dinámica.

El scanner comprueba archivos `.xlsx` directamente en esa carpeta, sin recursión,
ignorando `~$` y enlaces simbólicos de archivo. Requiere dos observaciones estables,
la ventana completa sin cambios y antigüedad suficiente del archivo. Comprueba
tamaño, modificación e identidad antes/después de leer y analizar. Un archivo
cambiante se pospone. Nunca mueve, renombra ni elimina originales.

La estabilidad por tiempo/metadatos es una precaución, no una prueba de que un productor
terminó: una copia pausada más tiempo que la ventana podría parecer estable.
**Publicar un nombre temporal sin extensión `.xlsx` y renombrarlo al completar** es
el protocolo recomendado de entrega del archivo. Ajustar la ventana a las copias reales.
No se puede detectar que un archivo XLSX válido perdió filas antes de ser exportado
sin un total esperado o marcador de finalización; eso queda pendiente.

Se conserva SHA-256 por ruta en memoria: el mismo contenido no se analiza de nuevo
en los siguientes sondeos; si cambia, se vuelve a validar tras estabilizarse.
Un reinicio, otra instancia o una copia en otra ruta puede analizarlo de nuevo,
sin consecuencias persistentes. No hay idempotencia durable ni deduplicación entre archivos.
Se limita la enumeración a 1.000 archivos por sondeo; excederlos es error operativo
y requiere reducir/organizar la carpeta. Los reportes solo viven en memoria.

## Uso interno y compatibilidad futura

`LegacyExcelReader.read(byte[])` devuelve un reporte sin efectos secundarios.
Permite adaptar posteriormente una carga manual, sin añadir hoy un endpoint ni
alterar seguridad. `LegacyValidator.validate(...)` acepta filas independientes
de Excel; una futura fuente MySQL de solo lectura podría adaptar sus resultados
a ese contrato. No se implementa MySQL ni persistencia.

`LegacyDirectoryScanner.lastReports()` expone los resultados del último sondeo,
con errores por fila. Un sondeo sin archivos nuevos devuelve lista vacía. Los logs
solo contienen contadores, no excepciones ni contenido de archivos. No se crea una
pantalla, descarga de reporte o repositorio de resultados en esta entrega.

## Pruebas y validación

Desde `backend`, con JDK 25 y acceso a Maven Central:

```powershell
.\mvnw.cmd '-Dtest=LegacyImportTests' verify
```

Las pruebas generan XLSX sintéticos y carpetas temporales; no usan PostgreSQL,
el sistema legacy ni migraciones. Verifican V/F, datos faltantes, cero frente a
ausencia, duplicados, importes y fechas, encabezados desordenados/incompletos,
corrupción, fórmulas, estabilidad, reprocesamiento, desactivación, rechazo del
modo escritura y arranque sin DataSource/JPA. El fichero de entrada se compara
byte a byte después del sondeo y se comprueba que no aparecen nuevos archivos.

La suite global existente inicializa PostgreSQL con scripts SQL/migraciones
aislados. Por la restricción de esta entrega no se ejecuta dicha suite ni se
afirma que pasa. No se debe lanzar el servidor de desarrollo para estas pruebas.

Resultado ejecutado el 17 de noviembre de 2026: `-Dtest=LegacyImportTests verify`,
17 pruebas, 0 fallos, 0 errores, 0 omitidas; compilación y empaquetado JAR correctos.
El wrapper falló antes de iniciar Maven (`Cannot start maven from wrapper`);
se utilizó directamente la distribución local Maven 3.10.0 de su caché, con JDK 25
y el repositorio Maven del usuario. Maven emitió advertencias HTTP 401 al consultar
metadatos de repositorios de Flyway/Redgate; no impidieron `BUILD SUCCESS`.
No se usaron datos reales ni se verificó una exportación del sistema legacy.

## Recuperación y Entrega 2

La desactivación basta para detener el módulo. Para revertir código de esta entrega,
retirar únicamente la dependencia POI añadida, el bloque `legacy.import.*`, los
paquetes nuevos `legacy` de main/test y este documento, revisando antes cambios
posteriores. No hace falta restaurar datos, ejecutar SQL ni manipular originales.
No usar `git reset`, `stash` ni restauraciones globales que descarten cambios locales.

Antes de Entrega 2: confirmar con exportación anonimizada el esquema obligatorio,
identificador canónico y posibles claves compuestas, significado/tipos de todos
los campos, escala monetaria, formatos de fechas, nulos, volúmenes y protocolo de
finalización. Definir deduplicación entre archivos y durable, almacenamiento y
consulta segura de reportes, política de reintentos, concurrencia entre instancias
y las reglas explícitas de correspondencia con datos judiciales. Cualquier
persistencia, migración, endpoint o acceso MySQL requiere su propia entrega.
