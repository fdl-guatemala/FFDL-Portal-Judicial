# AT7 · Revocación, fuente vigente para M4 y entrega de Reportes

## A08 · Guardado Legacy frente a revocación concurrente

El laboratorio sintético 3E.3 reprodujo el orden de AT4–AT6. Después de
la última lectura JPA, la cuenta quedó desactivada y el lote seguía
invisible para otra conexión. Al liberar la barrera, la transacción
financiera confirmó el lote y la respuesta fue 201.

| Alternativa evaluada | Alcance y costo |
| --- | --- |
| Bloqueo local del usuario | Reutiliza la coordinación de la aplicación. Una escritura directa o desde otro proceso puede quedar fuera de ese bloqueo. |
| Ampliar el mecanismo financiero con una operación privilegiada | Permitiría asegurar la cuenta desde la transacción financiera. Requeriría una decisión de esquema, revisión de privilegios y otra frontera de confianza. |
| Bloqueo de fila con la conexión principal | Serializa cambios en PostgreSQL conservando las dos identidades técnicas y las restricciones del escritor. Mantiene la transacción principal abierta hasta terminar la financiera. |

Se adoptó la tercera alternativa. La transacción financiera sigue usando
`legacy_writer`, con el mismo bloqueo de lote y las mismas reglas de
vigencia, idempotencia y auditoría. Después del trabajo financiero y
antes de confirmar, la conexión principal toma `FOR SHARE` sobre
`usuarios.id` y revalida sesión, rol y revisión de contexto. Mantiene la
fila bloqueada hasta que termine la transacción financiera. El bloqueo es
compatible con las claves foráneas del escritor y serializa las
actualizaciones de la cuenta. El guardado y el logout reutilizan el
mismo monitor de sesión que protege los cambios de contexto. El monitor
se obtiene de un atributo de la sesión y permanece estable entre
distintas fachadas HTTP.

Si la revocación confirma antes del cerco, se rechaza el guardado. Si el
guardado llega primero al cerco, la revocación de cuenta espera a que
termine, y el logout de la misma sesión se ordena por el monitor HTTP.
Las solicitudes posteriores deben reautenticarse. El alcance de esta
garantía es el de la cuenta en ese PostgreSQL y la sesión local actual.
Una futura topología con sesiones compartidas entre réplicas debe
revisar la coordinación de las sesiones antes de habilitar Legacy.
El bloqueo cubre cambios en la fila de la cuenta. La aplicación protege
el nombre del rol Admin mediante sus controles de catálogo. Cambios
privilegiados directos del catálogo quedan fuera de ese cerco.
La vigencia de la sesión y de la vista se comprueba antes del commit
financiero. El reloj del contenedor puede seguir avanzando entre esa
comprobación y la confirmación.

La conexión principal conserva el bloqueo durante el cierre financiero.
Una eliminación concurrente que espere por claves foráneas y la espera
por el bloqueo de autorización pueden agotar el plazo. La operación
financiera falla cerrada si el cerco no se obtiene. El límite nuevo de
la transacción principal es de 15 segundos y los bloqueos financieros
conservan sus propios límites. Ante una pérdida de respuesta posterior
al commit, el reintento sigue resolviéndose por el identificador del
lote ya existente.

## A09 · Requisitos de seguridad de M4

- `cod_opera` identifica la asistencia financiera del Excel. La búsqueda
  debe reutilizar la normalización de Legacy y comparar el código completo.
  `codcre_mig` conserva su significado histórico. Mantener el literal y
  probar los ceros iniciales al validar el contrato del encabezado.
- `des_cliente` contiene el nombre que puede proponerse en el formulario.
  El lector, el mapeador y la columna de captura existentes lo nombran
  `des_client`. Al implementar M4, verificar el encabezado exacto de
  los archivos autorizados y, si ambos aparecen en el formato aprobado,
  resolver la correspondencia en el lector existente. Ante valores
  contradictorios, bloquear la sugerencia.
- Cada Excel validado sustituye íntegramente al anterior como única fuente
  vigente. La publicación debe ser atómica para que búsqueda y registro
  observen una sola versión. Un código ausente en la nueva versión deja
  de ser elegible. La fuente anterior conserva su trazabilidad y
  retención. Un archivo inválido o una publicación fallida dejan vigente
  la última versión aprobada.
- Reutilizar `legacy_lote`, `legacy_analisis`,
  `legacy_operacion_origen` y `legacy_revision`. `VIGENTE` hoy
  describe el estado de retención de un lote. La versión activa para M4
  requiere definir quién puede publicar y qué verificaciones habilitan
  la publicación.
- Antes de devolver el nombre o la existencia de una asistencia, el
  servidor debe acreditar la sucursal desde una fuente aprobada y
  autorizar al actor sobre el alta y la sucursal de destino. El mínimo
  propuesto es Admin en alcance global y Asistente o Asesor legal de su
  sucursal, según sus permisos de escritura vigentes. La administración
  de lotes mantiene sus permisos propios. En la captura actual la
  modalidad es `UNKNOWN` y la sucursal no está acreditada.
- Solo una fila vigente, elegible y atribuida de forma inequívoca puede
  alimentar una sugerencia. Una asistencia repetida dentro del Excel
  queda ambigua hasta contar con una regla de identidad aprobada. Su
  presencia en distintos lotes tampoco identifica un crédito grupal.
  Conservar bloqueo, caducidad, trazabilidad y purga existentes. Hoy la
  vista temporal dura 30 minutos y el lote tiene 90 días de retención.
  La sustitución como fuente activa no prolonga esos plazos. Evitar
  códigos y nombres en registros de diagnóstico, caches compartidas y
  respuestas que permitan enumerar asistencias fuera de alcance.
- El backend debe resolver una referencia opaca contra la misma fuente
  vigente antes de usarla como procedencia del alta. Si la fuente cambia
  mientras el formulario está abierto, el registro debe tratar la
  sugerencia como obsoleta. Los ajustes manuales se guardan únicamente
  en el expediente y conservan la captura financiera original.
- La distribución individual de importes y la identificación de
  integrantes de grupos siguen pendientes. La confirmación de
  `cod_opera` se refiere al Excel financiero. Las correspondencias
  con identificadores históricos H2B o FoxPro requieren evidencia
  independiente.

## A10 · Revalidación al entregar el reporte

Antes de abrir la respuesta XLSX, se vuelve a comprobar la autorización
efectiva y se compara con el usuario, rol y sucursal de la generación.
Para HTTP se valida además la sesión actual y la revisión de contexto.
Una revocación, caducidad o cambio de alcance impide abrir el adjunto.

`GENERADO` conserva su significado y su contrato en el historial de
exportaciones. La auditoría general registra por separado
`ENTREGAR_REPORTE`, `DENEGAR_ENTREGA` o `FALLAR_ENTREGA`, con el
ID de exportación y el alcance original, sin contenido del reporte ni
valores de filtros. La entrega exitosa acredita que el flujo de salida
aceptó los bytes, sin acreditar que el cliente haya conservado el archivo.
La revalidación y la apertura del flujo son pasos consecutivos.
Una revocación posterior a la comprobación puede coincidir con el
inicio de la respuesta. Los bytes enviados quedan fuera del alcance
del servidor. Un error al auditar después de enviar queda registrado
en el log del servicio.

## Verificación aislada

El procedimiento de AT4 verificó loopback, el puerto exclusivo, PostgreSQL
17, testigos de destino, almacenamiento `tmpfs`, SQL de solo lectura y TLS
temporal. El fixture de persistencia usa ahora la misma separación entre
`legacy_auth` y `legacy_writer` que el laboratorio HTTP. Los privilegios
del fixture se aplican únicamente a su base sintética.

La repetición de referencia queda en `backend/target/at7-legacy-base-*.log`.
Las pruebas concurrentes de Reportes bloquean en PostgreSQL el INSERT de
`GENERADO` una vez generado el Excel. Durante el bloqueo desactivan la
cuenta o cambian su sucursal. En ambos casos la respuesta es 401 sin
adjunto y la auditoría enlaza `DENEGAR_ENTREGA` con la generación
y la sucursal originales.

El ensayo de navegador Legacy verificó los dos órdenes. Si PostgreSQL
confirmó la desactivación antes del cerco, el alta devolvió 401 y las seis
tablas conservaron sus conteos. Si el guardado tomó primero el cerco, se
observó en PostgreSQL que el UPDATE de la cuenta esperaba. El logout
de la misma sesión también esperó. Tras el commit, hubo una sola
transacción y conexión del escritor, un lote y un evento financiero.
El reintento tras reactivar e iniciar otra sesión devolvió 200, conservó
el mismo lote y dejó intacta la retención. La sesión cerrada siguió
denegada incluso después de reactivar la cuenta.

El cambio de Legacy está en `LegacyPreparacionService`,
`LegacyPreparacionAcceso` y su configuración. La coordinación compartida
está en `SesionService`, `SesionFilter` y `VistaPreviaService`. Reportes
reutiliza esos controles desde `ReporteService`, `ExportacionReportes`
y `ReporteController`, con eventos en `AuditoriaExportaciones`.

| Suite | AT7 | Referencia AT6 |
| --- | --- | --- |
| Backend, `mvnw.cmd -o verify` | 870 aprobadas, 36 omisiones condicionadas | 867 aprobadas, 36 omisiones |
| Angular | 828 aprobadas en 56 archivos | 828 aprobadas |
| Legacy · persistencia, evaluación y purga | 44 aprobadas | 44 aprobadas |
| Legacy · navegador, bloqueos, deriva y configuración | 29 aprobadas | 29 aprobadas |
| Legacy · contrato HTTP | 8 aprobadas | 8 aprobadas |
| H2B · migración y perfil combinado | 2 recorridos aprobados | 2 recorridos aprobados |
| Reportes · navegador, exportación, Excel y planes | 12 aprobadas | 12 aprobadas |

Las omisiones de la suite general mantienen las condiciones de AT6.
Las tres pruebas nuevas de Reportes cubren cambio de alcance, desactivación
y cambio de sucursal durante la exportación.
Los registros están en `backend/target/at7-backend-final.log`,
`at7-angular.log`, `at7-legacy-verificado-*.log`,
`at7-legacy-contrato-final-http.log`, `at7-reportes.log`,
`at7-h2b-migracion.log` y `at7-h2b-unidades.log`.
