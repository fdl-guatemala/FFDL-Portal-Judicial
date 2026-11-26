# H2A.1 — fecha de traslado jurídico opcional

Estado posterior: la implementación autorizada y la migración local se completaron.
Ver [informe H2A.1](HISTORICO-H2A.1.md). El diagnóstico y la simulación siguientes
conservan la evidencia de la fase de requisitos anterior a esa implementación.

Decisión de negocio confirmada el 17 de noviembre de 2026. Alcance de esta entrega:
actualizar requisitos, verificar compatibilidad y simular el impacto. **No se aplican
cambios al backend, frontend o esquema; no se habilitan escrituras ni se inicia H2B.**

Esta decisión sustituye, para este campo, la obligatoriedad documentada previamente
en AGENTS.md y H2A. La revisión de esos contratos e instrucciones deberá acompañar
la implementación posterior; la decisión explícita del usuario es la regla vigente.
Los informes H2A existentes se conservan como evidencia del comportamiento anterior.

## Reglas confirmadas y criterios de aceptación

1. `fechaTrasladoJuridico` es opcional: conservar las fechas válidas del Excel,
   sin alterar día, mes o año.
2. Si la celda está ausente o vacía, el candidato será `NULL`, no una fecha estimada.
   Su ausencia no es error ni causa de revisión bloqueante por sí sola. Puede
   registrarse como información `ABSENT_NULL_ALLOWED` para trazabilidad.
3. No generar fechas artificiales: ni fecha actual, importación, actualización,
   fecha mínima ni otro valor centinela. No agregar DEFAULT en PostgreSQL.
4. No usar `fechaPresentacionDemanda` como sustituto, aunque sea válida. Ambos
   campos conservan significado, origen y validación independientes.
5. Permitir completar la fecha posteriormente con los permisos, auditoría y
   control de concurrencia existentes. No cambiar autoría, sucursal ni correlativo.
6. No bloquear ni degradar un expediente únicamente por ausencia de esta fecha.
   Los demás bloqueos y requisitos siguen vigentes; una fecha opcional no autoriza
   importaciones ni convierte por sí sola un registro en READY.
7. Opcional no significa aceptar cualquier contenido: una fecha presente inválida,
   ambigua o una fórmula no verificable debe seguir su validación/revisión actual.
   No convertir contenido inválido a NULL para ocultarlo. Marcadores textuales
   adicionales de ausencia requieren una regla explícita; esta decisión confirma
   las celdas realmente ausentes o vacías, no todo texto que parezca vacío.

## Compatibilidad comprobada hoy

| Capa / archivo | Estado actual | Cambio necesario, todavía no aplicado |
|---|---|---|
| `casos/entity/Caso.java` | `LocalDate` admite null en Java, pero `@Column(nullable=false)` declara obligatoriedad JPA. Constructor/setter no inventan fechas. | Declarar columna nullable. Conservar tipo LocalDate, nombre y relaciones. |
| `casos/dto/CasoDto.java` | `@NotNull LocalDate fechaTrasladoJuridico` rechaza null en Bean Validation. | Retirar únicamente `@NotNull` de este campo; conservar la validación de formato para fechas presentes. |
| `casos/service/CasoService.java` | Copia la fecha sin sustituirla, pero en `valores()` llama a `dto.fechaTrasladoJuridico().toString()`. Con null, la auditoría falla con NullPointerException. | Serializar la fecha de forma segura con null, igual que fechaPresentacionDemanda. Auditar null → fecha sin duplicar eventos. Revisar altas y actualizaciones. |
| `historico/service/HistoricalBatchPlanner.java` | Spec `REQUIRED_DATE`; una ausencia genera REVIEW / REQUIRED_VALUE_MISSING. No es un BLOCKED de campo. | Tratar esta fecha como opcional, por ejemplo Spec `DATE`. Ausencia informativa, conservando rechazo de fechas presentes inválidas y la distinción de los demás obligatorios. |
| PostgreSQL local `public.casos.fecha_traslado_juridico` | `date`, `is_nullable=NO`, sin DEFAULT. El DDL base también tiene `date not null`. | Migración incremental revisada para retirar NOT NULL; alinear después el DDL de instalaciones nuevas. No usar ddl-auto=update. |
| Angular, revisión solo de lectura | Contrato `fechaTrasladoJuridico: string`, registro con Validators.required, configuración de casos required=true y prueba de tipo string. | Pendiente para implementación coordinada: contrato `string \| null`, formulario opcional, serialización null y validación de fecha presente; presentación y filtros seguros ante null. No se modificó frontend. |

La revisión de PostgreSQL se ejecutó en una transacción `BEGIN READ ONLY` sobre
el contenedor `webjudicial-dev-db-1`, proyecto Compose de este repositorio, publicado
en `127.0.0.1:5433`, base `webjudicial`, PostgreSQL 17.11. No se consultó MySQL.
La columna no tiene DEFAULT; el CHECK de casos inspeccionado es de versión, no de
fecha. Hay 0 casos; esto confirma el entorno vacío, **no demuestra** que acepte NULL.
La restricción NOT NULL demuestra que hoy lo rechazaría. No se intentó un INSERT.

## Propuesta de esquema para revisión, NO ejecutar en esta entrega

```sql
ALTER TABLE public.casos
    ALTER COLUMN fecha_traslado_juridico DROP NOT NULL;
```

Antes de ejecutarla posteriormente: revisar y aprobar una migración incremental,
respaldo recuperable, entorno y ventana de bloqueo. Conservar índice
`idx_casos_traslado`, claves foráneas, UNIQUE, versiones y datos. El índice B-tree
existente no exige retirar filas con fechas nulas ni recrearlo.

La relajación conserva las fechas existentes, pero debe coordinarse con entidad,
DTO, auditoría y consumidores: el backend/frontend anteriores no están preparados
completamente para recibir null. No habilitar una carga con null por cambiar solo
PostgreSQL. Ningún archivo de migración ejecutable se creó o aplicó aquí.

## Recálculo DRY-RUN sobre la evidencia original

Se usó el CSV de previsualización H2A, verificando que su manifiesto DRY-RUN tiene
el mismo SHA-256 que el Excel original actual. No se alteró la evidencia anterior.
El script reproduce exclusivamente el cambio de criterio para ausencias; no
ejecuta una versión modificada del importador ni reinterpreta importes o vínculos.

| Indicador | Antes | Escenario opcional |
|---|---:|---:|
| Expedientes analizados | 41 | 41 |
| Fechas válidas conservadas | 8 | 8 |
| Ausencias de fecha pendientes por obligatoriedad | 33 | 0 |
| Ausencias aceptables como NULL | 0 | 33 |
| Casos BLOCKED | 35 | 35 |
| Casos REVIEW | 6 | 6 |
| Casos READY | 0 | 0 |

**33 expedientes pierden la incidencia específica de obligatoriedad; 0 quedan
completamente desbloqueados o listos para importar.** De esos 33, 30 siguen BLOCKED
por campos financieros y 3 siguen REVIEW por otros motivos. Los 8 que ya tenían
fecha conservan sus fechas y clasificaciones. En H2A la ausencia estaba clasificada
como REVIEW, por lo que tampoco hay transiciones BLOCKED → REVIEW por esta decisión.

No retirar ciegamente `REQUIRED_VALUE_MISSING` de todo el caso: es una causa
compartida y puede seguir correspondiendo a otros campos obligatorios. La simulación
comprueba esos otros campos antes de eliminar una causa de la lista del expediente.
El recálculo no elimina falta de identidad individual, autoría/alcance, catálogo,
políticas de estado ni las incompatibilidades de precisión/recálculo financiero.
Los 36 vínculos, 13 fichas pendientes y 250 actuaciones válidas H1.2 no se recalculan
ni cambian por esta regla de fecha del resumen.

Resultados con hoja, fila y origen seudónimo:
[conciliación por expediente](docs/historico-h2a.1/resultado-original/conciliacion-fecha-opcional.csv)
y [resumen verificable](docs/historico-h2a.1/resultado-original/resumen.json).
No incluyen nombres, números judiciales ni fechas reales; solo huellas y causas.

Reproducción desde la raíz del repositorio, usando una carpeta nueva de salida:

```powershell
& ./backend/docs/historico-h2a.1/Simular-FechaOpcional.ps1 `
  -ExcelPath 'C:\Users\Practicante2026\Downloads\Reporte de procesos judiciales.xlsm' `
  -BaselineDirectory backend/docs/historico-h2a/resultado-original `
  -OutputDirectory backend/docs/historico-h2a.1/nueva-ejecucion
```

## Pruebas requeridas para la futura implementación

Estas son pruebas **por implementar**, no resultados ya obtenidos con un backend
que acepte null:

| Escenario | Resultado requerido |
|---|---|
| Fecha nativa/ISO válida del Excel | Se conserva exactamente, con origen y sin fallback. |
| Celda ausente, vacía o espacios | Candidato NULL, incidencia informativa; no bloquear solo por ello. |
| Traslado ausente y presentación de demanda válida | Traslado NULL; presentación intacta. |
| Fechas presente inválida, ambigua o fórmula no verificable | Error/revisión existente; no fabricar fecha ni convertirla en ausencia. |
| Otro obligatorio ausente en el mismo caso | Mantener su validación e incidencia aunque traslado sea opcional. |
| DTO con fecha null | Bean Validation lo acepta; fecha mal formada en JSON sigue siendo rechazada. |
| Alta y lectura con null en PostgreSQL aislado | Insert y read-back sin fechas por defecto; confirmar Hibernate con esquema revisado. |
| Auditoría de alta con null | Sin NullPointerException, evento con valor null y usuario real. |
| Completar null → fecha válida posteriormente | Respeta permisos, registra antes/después y versión; no cambia demás campos. |
| Dos editores completan simultáneamente | @Version mantiene el conflicto; no sobrescribir silenciosamente. |
| Usuario sin permiso o sucursal ajena | Operación rechazada con los mismos controles existentes. |
| Vista previa Admin | Sigue sin escrituras. |
| Migración propuesta en PostgreSQL aislado | Conserva fechas, datos, índices y restricciones restantes; permite null sin DEFAULT. |
| H2A repetido en DRY-RUN | Sin escrituras; reporta la nueva regla y versión de plan; no reutiliza planes anteriores como aprobados. |
| Frontend futuro con null | Registro/edición opcionales; null no mostrado como fecha; filtros y contratos sin conversiones falsas. |

Ejecutar regresiones H1/H1.1/H1.2/H2A y las pruebas de casos, auditoría,
autorización y concurrencia relacionadas cuando se implemente. Actualizar la versión
de regla del plan si cambia su interpretación: los reportes H2A anteriores son
evidencia histórica, no planes aprobados bajo H2A.1.

## Validaciones realizadas en esta actualización

Ejecutados: lectura de instrucciones/estado Git, inspección de código y DDL,
consulta READ ONLY del esquema real, verificación SHA-256 del original y script
DRY-RUN con comprobaciones de consistencia para 41 casos, 8 fechas válidas,
33 ausencias, distribución 30/3 y 0 casos nuevos READY. Original y CSV base
conservaron sus hashes. El script no tiene conexión ni comandos PostgreSQL.

No se ejecutaron Maven, pruebas de integración con null, INSERT, ALTER TABLE ni
pruebas de frontend: no se aplicó la implementación propuesta. Las 48 pruebas de
H2A documentadas anteriormente pertenecen a la entrega previa y no demuestran
compatibilidad con esta nueva regla aún sin implementar.

## Archivos y reversión

Se agregaron este documento, el script documental de simulación y dos informes
en `docs/historico-h2a.1/resultado-original/`. Solo se añadió una referencia desde
HISTORICO-H2A.md. No se cambiaron clases, configuración, tests existentes, Excel,
frontend ni esquema PostgreSQL; se conservaron cambios locales previos.

Revertir esta actualización documental implica retirar solo estos archivos nuevos
y la referencia agregada, revisando antes cambios posteriores. No restaurar el
Excel ni la base. No usar reset/stash ni restauración global de H2A.

La reversión futura de una migración `DROP NOT NULL` necesitaría una decisión
aparte: `SET NOT NULL` solo es viable si ya no hay nulls. No rellenarlos con fechas
artificiales ni borrar expedientes para poder revertir. Si existen nulls legítimos,
mantener la compatibilidad opcional o resolverlos individualmente con evidencia.

Siguiente paso: revisar este contrato y autorizar por separado su implementación
coordinada y la migración SQL necesaria. Mantener H2B y toda escritura histórica
desactivados.
