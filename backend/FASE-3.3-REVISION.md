# webJudicial — Fase 3.3: revisión de reglas de expedientes

Fecha: 30 de octubre de 2026.

**Estado: propuesta pendiente de confirmación institucional.** Este documento
recoge el análisis solicitado para revisión; no establece reglas definitivas ni
autoriza su implementación. No se han modificado las validaciones de la fase 3.3.

## Alcance de la revisión

Se revisaron la entidad `Caso`, su DTO, servicio, controlador, repositorio,
pruebas y relación con el catálogo de estados. Los campos de seguimiento son:
`estadoId`, `demandaPresentada`, `fechaPresentacionDemanda`,
`fechaTrasladoJuridico`, `conLugar`, `cancelado`, `desistido`, `archivado`
y `actualizadoEn`.

## Comportamiento existente

- `fechaTrasladoJuridico` es obligatoria en el DTO y en la base de datos. No se
  valida su relación cronológica con otras fechas.
- `estadoId` es opcional; cuando se informa, el servicio verifica su existencia.
- `Estado.esFinal` existe, pero no controla cierres, ediciones ni transiciones.
- No hay validaciones cruzadas de presentación, fechas e indicadores dentro de
  la creación o actualización de casos.
- La fase 3.1 ya impide reasignar un demandado si cualquiera de los dos casos
  tiene demanda presentada o fecha de presentación registrada. Esa regla se
  conserva y no equivale a una validación general al guardar un caso.
- `actualizadoEn` es de solo lectura en el DTO y Hibernate lo actualiza mediante
  `@UpdateTimestamp`.
- Las escrituras de casos son transaccionales. Se auditan la creación y las
  modificaciones efectivas con el actor autenticado por JWT y los valores
  anteriores/nuevos. Se conserva `TRASLADO` para cambios de sucursal, sin duplicar
  el evento como modificación. Si falla la auditoría, se revierte la operación.
  `actualizadoEn` sigue siendo automático y no genera cambios de auditoría por sí solo.
- Se conservan las validaciones de correlativo único por sucursal, grupo único
  por caso, existencia de relaciones y aislamiento por sucursal.
- Las pruebas cubren traslados, permisos y relaciones. Falta cubrir las reglas
  de seguimiento propuestas cuando se confirmen.

## Reglas propuestas para revisión

Estas propuestas son opciones de validación técnica, no reglas jurídicas
asumidas. Las filas que requieren confirmación no se implementarán sin respuesta.

| Regla propuesta | Justificación | Comportamiento esperado | ¿Requiere confirmación? |
| --- | --- | --- | --- |
| `demandaPresentada` debe coincidir con la existencia de fecha de presentación. | Evitar información contradictoria. | Rechazar `true` sin fecha y `false` con fecha; HTTP 400. | Sí. |
| No exigir todavía presentación posterior al traslado jurídico. | Podrían existir expedientes trasladados después de presentar demanda. | Conservar la ausencia de esa restricción. | Recomendación pendiente de confirmación. |
| Controlar fechas futuras de traslado y presentación. | Distinguir hechos registrados de planificación. | Rechazarlas únicamente si la institución lo exige. | Sí. |
| `conLugar=true` requiere demanda presentada. | Posible dependencia entre hitos. | Rechazar combinaciones incompatibles; HTTP 400. | Sí. |
| No tratar `cancelado`, `desistido` y `archivado` como mutuamente excluyentes. | Pueden describir aspectos distintos. | No agregar exclusiones automáticas. | Recomendación pendiente de confirmación. |
| Mantener `estadoId` independiente de los indicadores. | No se ha confirmado una correspondencia institucional. | No modificar automáticamente el estado al editar indicadores. | Recomendación pendiente de confirmación. |
| No bloquear automáticamente cambios por `esFinal`. | La finalidad del catálogo no define por sí sola permisos de edición o reapertura. | Conservar los permisos existentes; no introducir bloqueos. | Recomendación pendiente de confirmación. |
| Auditar creación y cambios efectivos de los campos de seguimiento. | Trazabilidad del seguimiento. | Registrar actor autenticado y valores anteriores/nuevos dentro de la misma transacción; rollback si falla la auditoría. | No: solicitado para la fase 3.3. |
| Mantener `actualizadoEn` automático. | Evitar fechas de actualización proporcionadas por el cliente. | Conservar el comportamiento actual. | No. |

## Decisiones pendientes de FFDL

1. **Fechas y presentación:** ¿se aprueba la equivalencia entre booleano y fecha?
   ¿Se permite una fecha de presentación anterior al traslado jurídico?
   ¿Se permiten fechas futuras en alguno de estos campos?
2. **Indicadores:** ¿`conLugar` exige demanda presentada? ¿Qué combinaciones de
   `cancelado`, `desistido` y `archivado` son válidas?
3. **Estados y reversión:** ¿qué transiciones permite FFDL y cómo se relacionan
   con los indicadores? ¿Un estado final bloquea cambios o permite reapertura?

## Condiciones de implementación tras la confirmación

- Aplicar las reglas definitivas en la capa Service, reutilizando la arquitectura.
- Mantener los permisos por rol y sucursal y las funcionalidades de las fases
  1, 2, 3.1 y 3.2.
- No modificar el esquema SQL sin autorización.
- No implementar almacenamiento de documentos ni agregar dependencias innecesarias.
- Garantizar auditoría transaccional y ausencia de modificaciones parciales ante errores.
- Agregar pruebas unitarias y de integración y ejecutar las pruebas después de implementar.
- Documentar como definitivas únicamente las reglas confirmadas.

## Referencias del proyecto

- [Entidad Caso](src/main/java/com/ffdl/webjudicial/casos/entity/Caso.java)
- [CasoDto](src/main/java/com/ffdl/webjudicial/casos/dto/CasoDto.java)
- [CasoService](src/main/java/com/ffdl/webjudicial/casos/service/CasoService.java)
- [CasoController](src/main/java/com/ffdl/webjudicial/casos/controller/CasoController.java)
- [CasoRepository](src/main/java/com/ffdl/webjudicial/casos/repository/CasoRepository.java)
- [Entidad Estado](src/main/java/com/ffdl/webjudicial/estados/entity/Estado.java)
- [EstadoService](src/main/java/com/ffdl/webjudicial/estados/service/EstadoService.java)
- [Pruebas unitarias de casos](src/test/java/com/ffdl/webjudicial/auth/CasoServiceTests.java)
- [Pruebas de integración y aislamiento](src/test/java/com/ffdl/webjudicial/auth/AutorizacionSucursalTests.java)
