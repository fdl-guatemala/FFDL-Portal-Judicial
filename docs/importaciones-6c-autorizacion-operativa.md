# Importaciones 6C — Paquete de autorización operativa

**Estado:** pendiente de revisión y firma.  
**Objeto:** registro de decisiones sobre correspondencias históricas del Excel del abogado en webJudicial.

La firma para **implementar** autoriza el desarrollo y las pruebas aisladas del registro y su auditoría, con la función desactivada por defecto. La firma posterior para **habilitar** autoriza un entorno, unos roles y un alcance explícitos. H2B y la escritura de expedientes quedan fuera de ambas decisiones.

## Decisiones funcionales confirmadas

- Admin real y activo tiene alcance global. Asistente y Asesor legal podrán analizar, revisar, aprobar, rechazar y revocar por rol y sucursal vigente, verificada en el servidor. La simulación de roles queda excluida. «Revisión de migración» y los informes históricos quedan reservados a Admin.
- El servidor puede analizar el archivo mixto completo. Antes de devolver resultados, filtra expedientes, actuaciones, referencias, incidencias, evidencias, totales y páginas. Las celdas sin sucursal acreditada quedan reservadas a Admin para revisión y excluidas de la confirmación.
- Cada grupo corresponde al SHA-256 del Excel, tipo de catálogo y valor original exacto, incluidos espacios, mayúsculas y acentos. Cada decisión exige un destino por ID y la confirmación de una lista cerrada y contada de celdas autorizadas. Las celdas de otras sucursales y las ambiguas quedan fuera. Una coincidencia literal es evidencia de cotejo.
- El diseño funcional permite que la misma persona prepare y confirme explícitamente su propuesta. La aceptación de autoaprobación por Seguridad sigue pendiente. La revocación afecta al grupo aprobado completo, conserva su historial y exige una nueva decisión para otro alcance. Se propone exigir autoridad sobre todo el grupo al revocar y remitir a Admin los casos de alcance parcial, sujeto a aprobación de Seguridad.

## Evidencia de laboratorio y verificación operativa

| Entrega | Demostrado | Pendiente para operar |
| --- | --- | --- |
| 5F y 5I | Libros mixtos sintéticos en PostgreSQL 17. Admin global, roles restringidos a su sucursal, indeterminados reservados a Admin, conteos y páginas filtrados y separación por sesión. El laboratorio ejercitó cambios de sucursal y pérdida de autorización. La ampliación por rol sigue desactivada por defecto. | Acreditar las correspondencias de sucursales en el destino y verificar la autorización efectiva, su revocación y el aislamiento bajo la configuración que se propone habilitar. |
| 6A | Agrupación de solo lectura y simulación Angular. La confirmación vuelve a consultar el detalle y excluye evidencia insuficiente. Pasaron 23 pruebas de Importaciones. | Acreditar la continuidad además del cotejo. Validar el registro atómico de decisiones, los reintentos y las revocaciones. |
| 6B | PostgreSQL 17.11 desechable. Revisión transaccional ante DML, `COPY` y `TRUNCATE`, con rollback y dos escritores concurrentes. Las revisiones detectaron cambios revertidos y recreaciones idénticas. Tras `pg_restore`, una generación en el host bloqueó la evidencia antigua pese a la igualdad de revisión y huellas. El volcado judicial conservó esquema, datos y secuencias. | Aprobar la autoridad de generación, la cobertura, los privilegios y la recuperación. Se ensayaron 250 ms de espera por bloqueo. Su adopción queda pendiente. |

Fuentes del repositorio. [Pruebas de sucursal y grupos](../backend/src/test/java/com/ffdl/webjudicial/historico/HistoricalBranchScopePostgresTests.java), [pruebas Angular](../frontend/src/app/features/importaciones/importaciones.spec.ts), [prototipo SQL](../database/tests/importaciones_6b_prototipo.sql) y [ejecutor 6B](../database/tests/importaciones_6b_laboratorio.ps1).

## Privilegios y parámetros por aprobar

| Identidad técnica propuesta | Permisos mínimos |
| --- | --- |
| Lectura y cotejo | `CONNECT`, `USAGE` y `SELECT` sobre las fuentes imprescindibles. Lectura de historial por el servicio con filtro de alcance. Sin DML ni acceso directo de usuarios finales a PostgreSQL. |
| Servicio de decisiones | Lectura de la revisión y del catálogo, `EXECUTE` de funciones acotadas y escritura limitada al registro, sus celdas y la auditoría en una sola transacción. Concesiones sobre secuencias solo si se requieren. Sin DML judicial ni de catálogo, DDL o capacidad de borrar historial. |
| Continuidad | Roles `NOLOGIN` separados. El rol del disparador lee la revisión y actualiza solo el contador. El rol de bloqueo tiene `MAINTAIN` exclusivamente sobre los catálogos cubiertos y expone una función de lista cerrada, con `search_path` fijo y ejecución revocada a `PUBLIC`. Las cuentas de aplicación no pueden asumir estos roles. |
| Mantenimiento | DBA con acceso privilegiado temporal y auditado. Inventario de propietarios, superusuarios, roles de carga o replicación y quienes puedan cambiar disparadores, contadores, concesiones o el destino. |

DBA debe aprobar el modo `SHARE` bajo `READ COMMITTED`, el orden de adquisición si intervienen varios catálogos, `lock_timeout`, `statement_timeout`, el límite total de transacción y el tiempo de inactividad. Debe definir el comportamiento ante contención, timeouts y reintentos. La cobertura inicial propuesta incluye `juzgados`, `oficiales`, `estados`, `tipos_juicio` y `tipos_garantia`. Verificar DML, `COPY`, `TRUNCATE`, replicación y vías de mantenimiento sobre el esquema que se habilitaría. [Bloqueos](https://www.postgresql.org/docs/17/sql-lock.html) y [límites de ejecución](https://www.postgresql.org/docs/17/runtime-config-client.html).

## Restauración, generación y revalidación

1. Suspender admisión de decisiones y revalidaciones. Drenar o cancelar las transacciones en curso y aislar el destino anterior. Aplicar este cierre también ante una conmutación o mantenimiento que pueda romper la continuidad.
2. Verificar identidad del destino, versión, esquema, propietarios, privilegios, disparadores habilitados y estado de las revisiones. Registrar alcance y resultado de la intervención.
3. Rotar la generación en una autoridad separada del respaldo y vincularla al destino verificado. Registrar el cambio y comprobar que todas las instancias usan la generación nueva. Mantener el cierre ante una autoridad ausente, un destino sin acreditar o una verificación fallida.
4. Marcar la evidencia de la generación anterior como no aplicable y conservar su historial según la política aprobada. Antes de una nueva decisión, obtener evidencia actual y confirmar nuevamente el destino y el conjunto de celdas. Dentro de la transacción, bloquear el catálogo, comparar generación, revisión y huellas vigentes, revalidar sesión y alcance y persistir junto con auditoría. Ante discrepancia, abortar.

**Riesgo residual.** Las operaciones privilegiadas pueden omitir disparadores o alterar el contador. Una restauración que reutilice indebidamente la generación puede parecer válida. El contador invalida el catálogo completo y puede obligar a repetir cotejos tras cambios ajenos a la fila. DBA y Seguridad deben aceptar estos límites, supervisar las vías privilegiadas y verificar que la suspensión y la rotación coordinan con operaciones en curso.

## Cotejo de sucursales H1.2

| Referencia histórica | Código esperado | ID esperado | Vigencia |
| --- | --- | --- | --- |
| Guatemala | GUA | 694 | Pendiente |
| Mazatenango | MAZ | 695 | Pendiente |
| Quetzaltenango | QUE | 696 | Pendiente |

DBA debe cotejar por ID y por código en el catálogo autorizado de destino con una consulta de solo lectura. Se requieren tres pares únicos y concordantes con los nombres esperados, con evidencia fechada en UTC y destino identificado. Registrar cualquier ausencia, cambio o conflicto. El propietario debe confirmar el alcance de la correspondencia para cada archivo autorizado. [Captura histórica H1.2](../backend/docs/historico-sucursales-registradas/INFORME.md#catálogo-registrado).

## Matriz para revisión y firma

Completar el nombre y la firma por cada responsabilidad. Registrar **Aceptar** o **Rechazar**, la fecha, las condiciones y el identificador de la evidencia firmada. Los espacios quedan pendientes.

| Etapa y decisión | Responsable por función | Aceptar / Rechazar | Fecha | Condiciones | Evidencia | Nombre y firma |
| --- | --- | --- | --- | --- | --- | --- |
| Implementación · roles, autoaprobación, revocación de grupos y de permisos en solicitudes en curso, visibilidad del historial | Seguridad | ___ | ___ | ___ | ___ | ___ |
| Implementación · contenido de auditoría y evidencia, acceso, conservación, respaldo y eliminación | Seguridad | ___ | ___ | ___ | ___ | ___ |
| Implementación · privilegios, bloqueos, límites, disparadores y diseño de generación externa | DBA | ___ | ___ | ___ | ___ | ___ |
| Habilitación · vigencia de los códigos e IDs de H1.2 | DBA | ___ | ___ | ___ | ___ | ___ |
| Habilitación · alcance de las correspondencias por archivo | Propietario del sistema | ___ | ___ | ___ | ___ | ___ |
| Habilitación · restauración ensayada, rotación y suspensión verificadas en el entorno autorizado | DBA | ___ | ___ | ___ | ___ | ___ |
| Habilitación · control de acceso, auditoría, conservación y activación por entorno y roles | Seguridad | ___ | ___ | ___ | ___ | ___ |

**Criterio de implementación.** Cerrar las tres decisiones de diseño de la matriz. Definir la evidencia mínima con actor real, fecha UTC, acción, motivo, estado anterior y nuevo, SHA-256 del archivo, tipo, referencia al literal exacto, destino, celdas, generación, revisión y versión de huellas. Reutilizar la auditoría transaccional existente donde proceda y reservar valores sensibles y coordenadas al repositorio protegido de evidencia. Acordar plazos distintos para decisiones, evidencia, auditoría y respaldos, con acceso por rol y sucursal y sin volcar datos personales en logs. [Auditoría existente](proteccion-servicios.md#eventos-y-trazabilidad-de-las-operaciones).

**Criterio de habilitación.** Exigir firmas operativas independientes. Demostrar aislamiento por sucursal, reintentos idempotentes, revocación del grupo entero con historial, rollback de decisión y auditoría, y bloqueo por evidencia obsoleta o restauración. Adjuntar el cotejo de sucursales, los privilegios efectivos y el procedimiento probado de suspensión y recuperación. Registrar versión, entorno y alcance autorizado en el acta de habilitación.
