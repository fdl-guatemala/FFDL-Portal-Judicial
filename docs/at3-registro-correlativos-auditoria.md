# AT3 · Registro, correlativos y auditoría

## A05 · Resultado incierto del alta

Registro y los editores comparten la clasificación de un fallo de escritura.
Una desconexión, un error 5xx o una respuesta que Angular no pudo interpretar
pueden dejar el resultado incierto. Registro también exige que la respuesta
de éxito identifique el expediente de la sucursal enviada y devuelva la
cantidad esperada de demandados. Si esa comprobación falla, conserva el
borrador y bloquea la revisión y el guardado.

El portal indica en qué sucursal revisar los expedientes recientes. La
confirmación explícita existente habilita una revisión nueva después de
verificar la ausencia del alta. Confirmar esa verificación por sí solo no
envía el formulario. Los rechazos conocidos de validación, permisos o
conflicto conservan el flujo habitual. Una coincidencia de nombre,
asistencia financiera o correlativo previsto, por sí sola, no identifica
la solicitud.

El bloqueo cubre el borrador abierto. Una garantía de deduplicación al cerrar
la página, volver a entrar desde otra pestaña o repetir mediante un cliente
HTTP requeriría un identificador de solicitud y un resultado persistido
en la misma transacción. Se difiere esa estructura hasta que se apruebe un
flujo de reintento automático o de recuperación entre sesiones.

## A07 · Límite y saltos de numeración

Cada sucursal conserva su propio contador ascendente. El último correlativo
asignable es **2,147,483,647**. El contador guarda **2,147,483,648** en
`bigint` cuando se agota la sucursal. La previsión y el alta responden con
409 si se agotó la numeración. La previsión no reserva un número. Ante dos
altas simultáneas en el límite, solo una puede consumir el último correlativo.

Un traslado conserva el correlativo del expediente y eleva ambos contadores
como mínimo al número trasladado más uno. Un contador que ya estaba más alto
mantiene ese valor. Por ejemplo, mover el expediente 400 puede saltar hasta
401 en ambas sucursales. Si se mueve el expediente con el número máximo, se
agota la numeración ordinaria de las dos sucursales. También puede haber saltos
al avanzar una reserva administrativa o encontrar números ocupados.

H2B exige un correlativo libre y por debajo del contador de la sucursal en su
plan verificado. El cerco serializa la importación y el alta ordinaria. La
configuración administrativa acepta como máximo **2,147,483,647**. Si se
necesita reservar ese propio número para un histórico, queda pendiente
aprobar cómo declarar deliberadamente agotada la sucursal sin consumirlo
mediante un alta o un traslado. Se mantiene la regla vigente.

Ante una baja realizada fuera del portal, antes de aceptar un histórico
en un hueco se deben confrontar por sucursal los casos vigentes, el contador,
la auditoría de altas y traslados, el origen importado y los respaldos
disponibles. Un hueco por debajo del contador puede representar una reserva
o un número ya consumido. Si la evidencia es insuficiente, se mantiene la
reserva y se deja el caso en revisión. El contador ordinario no se retrocede.

## A26 · Actuaciones sin cambios efectivos

El PUT conserva la autorización, los bloqueos y la comprobación de versión
antes de comparar fecha y descripción. Si coinciden, devuelve la actuación
con su versión, autor y vínculo histórico. Solo un cambio efectivo genera
`MODIFICAR` y sigue auditándose dentro de la transacción. Una versión
distinta de la vigente sigue produciendo 409.

## Verificación del 1 de diciembre de 2026

Las integraciones usan PostgreSQL de Testcontainers. La comprobación de
compatibilidad histórica usa los planificadores y la prueba de concurrencia
que reproduce el cerco con datos sintéticos. Se conserva la configuración
de Legacy y H2B y queda pendiente M4. Se mantuvo el esquema existente.

- `mvnw.cmd -o verify` pasó **332 pruebas dirigidas** sin omisiones en
  PostgreSQL 17.11 desechable. Incluye 35 pruebas de concurrencia y 40 de
  planificación y compatibilidad histórica. Se verificaron la reserva
  frente al alta ordinaria, el límite por sucursal y el traslado de un
  correlativo alto con una reserva mayor en destino.
- Angular aprobó **321 pruebas dirigidas** en 12 archivos. Se comprobaron
  desconexión, 500, 502, 503 y 504, respuesta vacía, rechazo conocido y la
  confirmación explícita de la revisión. La compilación terminó con los
  avisos preexistentes de presupuesto SCSS.
- La primera pasada ampliada detectó tres expectativas de altas individuales
  que todavía asumían costas fijas por Q500 antes de AT2. Se actualizaron
  para verificar Q570 de costas, Q350 de cobranza y Q6,720 de total para
  ese caso. Se conservan las comprobaciones de edición autorizada.

Los cambios de producción están en `ActuacionService.java`,
`api-error.ts` y los componentes de registro y edición que usan ese
clasificador. Los registros locales quedan en
`backend/target/at3-backend-final.log`, `backend/target/at3-angular.log`
y `backend/target/at3-angular-build.log`.
