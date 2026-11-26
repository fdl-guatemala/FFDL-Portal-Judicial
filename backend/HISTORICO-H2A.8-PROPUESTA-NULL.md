# Propuesta de compatibilidad de Cancelado y Transacción — NO APLICADA

H2A.8, 19/11/2026. No es una migración ejecutable ni autorización para cambiar
el esquema. PostgreSQL se consultó exclusivamente en READ ONLY.

La regla histórica aprobada conserva TRUE ante evidencia afirmativa, FALSE
ante evidencia negativa verificable y NULL si no hay información suficiente.
La simulación ya la aplica; la persistencia actual todavía no la soporta.

| Capa | Contrato actual | Adaptación necesaria, pendiente de revisión |
|---|---|---|
| `Caso` JPA | boolean primitivo, `nullable=false` en ambos campos | Boolean nullable; getters sin unboxing; conservar NULL explícito |
| `CasoDto` | Boolean nullable, sin `@NotNull` | Conservar tipo; distinguir en edición campo omitido de NULL explícito |
| `casos` PostgreSQL | ambos NOT NULL DEFAULT false | Permitir NULL y retirar defaults en ambos campos; no actualizar filas existentes |
| `CasoService.copiar` | setters solo si DTO no es NULL | Ruta histórica explícita que acepte NULL y conserve las demás validaciones; edición con presencia de campo, sin confundir omisión y borrado |
| Lectura/DTO | getters primitivos | Serializar y devolver NULL sin convertirlo a false |
| Auditoría | LinkedHashMap/JSONB admiten valores NULL; comparación usa Objects.equals | Conservar NULL en ambos snapshots; probar NULL→FALSE, FALSE→NULL y ausencia de cambios, en la misma transacción de negocio |
| Angular modelo | cancelado:boolean; transaccion?:boolean | Tipos boolean\|null, representación de «Sin información» y edición ternaria |
| Angular formularios | controles `nonNullable`; creación false; edición `transaccion ?? false` | Eliminar coalescencia para datos históricos; no usar checkbox binario para forzar desconocidos a false |

Objetivo SQL futuro: `ALTER TABLE public.casos ALTER COLUMN cancelado DROP NOT
NULL, ALTER COLUMN cancelado DROP DEFAULT, ALTER COLUMN transaccion DROP NOT
NULL, ALTER COLUMN transaccion DROP DEFAULT`, dentro de una migración revisada,
transacción controlada y con respaldo previo. **No se creó archivo en migrations
ni se ejecutó esta instrucción.** No se modifica demanda_presentada ni otros flags.

Los booleanos actuales se conservarían exactamente; no rellenar ni inferir
retroactivamente valores. Cambiar tipos puede afectar consumidores API, filtros,
plantillas, exportaciones y estadísticas: deben probarse antes de desplegar una
versión que lea NULL. Una versión antigua con boolean primitivo no es compatible
con nuevas filas NULL. Coordinar lectores/backend/frontend antes de habilitarlas.

Para solicitudes de edición hace falta presencia explícita por propiedad usando
el mecanismo Jackson existente o un contrato específico revisado: omitir conserva
valor, enviar NULL conserva desconocido explícito, enviar true/false expresa una
decisión. Un Boolean por sí solo no distingue omisión de NULL. No introducir
defaults ni dependencias adicionales para resolverlo.

Pruebas necesarias antes de aplicar: Testcontainers PostgreSQL aislado con
valores TRUE/FALSE previos y posteriores NULL; create/update/read con tres
valores y omisión; auditoría JSONB; permisos/sucursal y @Version intactos;
formularios y round-trip JSON; filtros y estadísticas; compatibilidad de clientes;
reversión con presencia de NULL. En H2A.8 se ejecutaron solo las pruebas
sintéticas indicadas en el informe principal, no esta migración ni su suite futura.

Recuperación futura: no se puede restaurar NOT NULL mientras existan NULL.
Comprobar primero su ausencia en ambos campos. Si existen, detener la reversión
y decidir restauración desde respaldo o corrección autorizada: jamás COALESCE a
false para hacer pasar una restricción. Si no existen, restaurar NOT NULL y los
defaults anteriores dentro de una transacción revisada. Mantener auditoría de
la operación y no revertir datos posteriores de otros usuarios.

Hasta aprobar y validar la adaptación, los 35 cancelados NULL y las 41
transacciones NULL permanecen preparados en memoria con incompatibilidad de
persistencia explícita. No es una decisión de negocio pendiente: la decisión
está aprobada; falta implementar su compatibilidad técnica en otra entrega.
