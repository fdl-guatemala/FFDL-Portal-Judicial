# AT6.1 · Listados paginados de expedientes y actuaciones

## Contratos y experiencia de consulta

- **Resumen de expedientes** usa `GET /api/casos/pagina`. El servidor
  busca por correlativo, expediente, asistencia y nombre de cualquier
  demandado autorizado. Mantiene los filtros de sucursal, estado,
  estado desconocido, tipo de juicio y fechas de traslado inclusivas.
  Una fecha desconocida permanece visible si no hay un límite por
  fecha. La consulta devuelve las etiquetas, demandados, última
  gestión y total de cada expediente de la página.
- **Actuaciones** usa `GET /api/actuaciones/pagina`. Conserva los
  parámetros de los enlaces existentes, incluidos `q`, `casoId`,
  `demandadoId`, `alcance`, `desde`, `hasta`, `orden`, `page`
  y `size`. Angular traduce los dos últimos a `pagina` y `tamano`
  en la petición. La búsqueda incluye descripción, correlativo,
  expediente, sucursal y demandado histórico, sin distinguir
  mayúsculas o acentos. Los enlaces a fichas y el retorno conservan
  sus destinos y parámetros.
- Las opciones avanzadas de Actuaciones usan las rutas
  `/api/actuaciones/referencias/expedientes` y
  `/api/actuaciones/referencias/demandados`. Cargan hasta 50 candidatos
  por página al desplegar los filtros o restaurar un ID guardado.
  El buscador existente también acota estas opciones. El selector
  permite recorrer páginas anteriores y siguientes y conserva una
  referencia elegida si sigue autorizada, aunque esté fuera de esa
  página. La opción «Explorar todo el catálogo» permite elegir otra
  referencia mientras el historial mantiene su búsqueda activa.
  El selector de demandados respeta el expediente filtrado.
- Se conservan las tablas, columnas, filtros, navegación y controles
  nativos. Las búsquedas cubren todos los registros autorizados.
  Las peticiones anteriores se cancelan al cambiar filtros o contexto
  y sus respuestas quedan fuera de la vista. Los arreglos de los
  endpoints anteriores conservan formato y comportamiento para el
  Panel de control, los formularios, las fichas y otros consumidores.

## Seguridad, orden y conteo

Los servicios aplican la sucursal efectiva del servidor. En Actuaciones
se comprueba además que el demandado histórico pertenece al expediente.
Una referencia solicitada por ID usa el mismo alcance que el listado.
Los conteos exactos y la página usan la misma instantánea PostgreSQL de
lectura repetible. Una petición fuera del rango devuelve la última
página efectiva. Los tamaños van de 1 a 50 y la búsqueda admite hasta
255 caracteres según el mismo límite de texto de Reportes.

El orden del Resumen usa una lista cerrada de campos y desempata por ID
ascendente. Conserva el tratamiento numérico, las fechas, los valores
nulos y los rótulos de catálogo. En texto usa la intercalación española
ICU disponible en el PostgreSQL del proyecto y compara numéricamente
los fragmentos de dígitos. Actuaciones desempata por ID en el mismo
sentido de la fecha, como antes.

`PaginacionSql` comparte con Reportes las cláusulas de sucursal,
búsqueda literal, límite y desplazamiento y la validación acotada de
texto. `ListadoExpedientes` reutiliza el DTO de casos y
`TotalFinancieroSql` para respetar saldos y totales desconocidos.
Carga el detalle en bloque solo para los IDs de la página.
`ListadoActuaciones` obtiene expediente y demandado en la consulta
de filas. La cantidad de sentencias no crece por fila en ninguno
de los dos listados. Los filtros del Resumen consultan únicamente
sucursales, estados y tipos de juicio como catálogos.

## Medición

Se reutilizó el escenario AT6 con 16,000 expedientes, 32,000 demandados
y ocho sucursales. Para Actuaciones se añadieron 16,000 actuaciones
sintéticas, la mitad con vínculo histórico. Cada cifra HTTP corresponde
a cinco solicitudes después de un calentamiento, con JSON sin
compresión y MockMvc sobre PostgreSQL 17 desechable.

| Componente anterior | Bytes | SQL | Mediana HTTP |
| --- | ---: | ---: | ---: |
| Expedientes completos | 10,162,076 | 6 | 774 ms |
| Demandados completos | 9,246,683 | 5 | 578 ms |
| Grupos completos | 580,680 | 6 | 188 ms |
| Actuaciones completas | 2,118,165 | 5 | 245 ms |

El flujo anterior de Resumen transfería **19,989,439 bytes** en esas
tres peticiones operativas y ejecutaba **17 sentencias**. Actuaciones
transfería **21,526,924 bytes** y ejecutaba **16 sentencias**. Las
medianas son de endpoints. El navegador combinaba peticiones
secuenciales y paralelas, por lo que esas medianas no representan
una medición de tiempo total en el navegador.

| Consulta nueva | Bytes | SQL total | Mediana HTTP |
| --- | ---: | ---: | ---: |
| Resumen, primera página de 5 | 4,650 | 8 | 85 ms |
| Resumen, primera página de 50 | 46,055 | 8 | 79 ms |
| Actuaciones, primera página de 10 | 2,960 | 6 | 109 ms |
| Actuaciones, primera página de 50 | 13,682 | 6 | 105 ms |
| Referencias de expedientes, 50 opciones | 3,432 | 6 | 48 ms |
| Referencias de demandados, 50 opciones | 2,614 | 6 | 62 ms |
| Expedientes, búsqueda y orden por número de expediente | 975 | 8 | 188 ms |
| Actuaciones, búsqueda sin acento | 2,460 | 6 | 305 ms |

Las cifras SQL suman las sentencias preparadas por Hibernate y las
sentencias directas observadas en `JdbcTemplate`. Los catálogos
iniciales del Resumen añaden tres peticiones, 623 bytes y nueve
sentencias. Se excluyen los catálogos del total anterior y del
comparativo de las páginas. El servidor carga las referencias de
Actuaciones aparte solo cuando hacen falta.

La repetición del contrato anterior en la misma ejecución registró
1,008 ms para expedientes y 300 ms para actuaciones. La variación
frente a la referencia inicial refleja la carga local. El
`EXPLAIN (ANALYZE, BUFFERS)` de las proyecciones de primera página
midió 8.486 ms en expedientes y 43.822 ms en actuaciones.
Las consultas mantienen su costo en sentencias al subir de 5 o 10
a 50 filas. En búsqueda de actuaciones se ensayó `translate` para
eliminar las marcas Unicode y se midieron 1,503 ms. La versión final
normaliza el término una vez y elimina las marcas de cada fila con
una expresión regular.

## Límites

Un conteo exacto y las búsquedas por subcadena pueden recorrer todo el
alcance autorizado. Las páginas profundas mantienen desplazamiento
para conservar los enlaces numerados. Cada página es coherente en su
petición y puede desplazarse si cambian los registros entre peticiones.
El orden por texto y por
demandados cuesta más que el orden inicial por correlativo. La prueba
sintética mide los endpoints y sus planes, sin estimar una latencia
operativa ni la concurrencia de producción.

El orden de texto usa `es-x-icu`, verificada en PostgreSQL 17 del
laboratorio. Una distribución de PostgreSQL compilada sin ICU requiere
revisar esa ordenación antes de usar los nuevos listados. Las rutas
anteriores siguen disponibles para los consumidores que necesitan
arreglos completos.

## Reproducción

Desde `backend`, ejecutar
`mvnw.cmd -o "-Dat6.medicion=true" "-Dtest=MedicionAt6PostgresTests#mideListadosA11" "-Dlogging.level.org.hibernate.SQL=WARN" test`.
El escenario instala datos sintéticos mediante el inicializador
aislado de Testcontainers. Las tablas documentan la referencia
anterior y la repetición de ambos contratos con los permisos actuales
en `target/at61-medicion-esquema-actual.log`.

## Verificación

- La suite general de backend terminó con 875 pruebas aprobadas y
  37 omisiones condicionadas, sin fallos ni errores, sobre el
  esquema y los permisos actuales. Registro en
  `target/at61-general-esquema-actual.log`.
- Angular aprobó 829 pruebas y compiló con los tres avisos SCSS
  preexistentes. Las pruebas cubren navegación, enlaces de retorno,
  opciones paginadas, búsquedas, permisos y descarte de respuestas
  de un contexto anterior.
- Con los permisos actuales de la aplicación aprobaron cinco
  pruebas dirigidas en PostgreSQL. Cubren búsquedas y filtros,
  desempate, aislamiento entre sucursales, revisión de vista
  previa y revocación concurrente de una entrega.
- Legacy aprobó 81 pruebas sintéticas. El laboratorio conservó los
  resultados de la revocación, el rollback y la idempotencia de AT7.
- H2B aprobó los dos recorridos aislados de migración y del perfil
  combinado.
- Reportes aprobó 11 pruebas de exportación, Excel y planes. El ensayo
  de navegador aprobó por separado con el arnés corregido. El arnés
  espera que Chrome libere su archivo temporal en Windows y confirma
  el origen y el destino visible del arrastre con el botón presionado.
  Conserva la comprobación final de orden. Registros en
  `target/at61-reportes-esquema-actual.log` y
  `target/at61-reportes-navegador-cierre2.log`.

La prueba concurrente de revocación de Reportes usa una barrera justo
después de generar el libro. El fixture cambia la cuenta en PostgreSQL
antes de liberar la entrega. La verificación conserva el rechazo sin
adjunto y la auditoría del resultado. El escenario de volumen usa
la conexión administrativa del contenedor para preparar los datos y
la conexión de la aplicación para medir las peticiones.
