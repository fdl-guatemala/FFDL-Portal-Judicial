# H2A.1 — implementación de fecha opcional y diagnóstico financiero

Actualización posterior: el frontend ya se adaptó y las 25 incidencias backend
se reprodujeron antes de H2A.1. Ver [estabilización y propuesta de mora](HISTORICO-H2A.1-ESTABILIZACION.md).
Este documento conserva los resultados de la fase de implementación anterior.

Entrega del 17 de noviembre de 2026. Se implementó la decisión de fecha opcional
y se aplicó exclusivamente la migración 007 autorizada en PostgreSQL local.
No se importaron expedientes ni actuaciones. Los importadores siguen desactivados
por defecto y exclusivamente DRY-RUN; no se modificaron cálculos financieros,
EnEjecucion, Excel originales ni frontend. No se inició H2B.

## Fecha opcional implementada

`Caso.fechaTrasladoJuridico` admite null en el mapeo JPA; `CasoDto` ya no exige
@NotNull para ese campo. La auditoría de CasoService conserva null como JSON null
sin invocar toString sobre él. Las fechas presentes se conservan; no hay defaults
ni sustitución por fechaPresentacionDemanda. Crear y editar con null usan los
mismos permisos, transacciones y control @Version anteriores.

El planificador H2A.1 interpreta la ausencia como ABSENT, sin huella de valor ni
incidencia REQUIRED_VALUE_MISSING para ese campo. Una fecha presente inválida o
ambigua mantiene su bloqueo; las fórmulas no se evalúan. Se cambió la versión del
plan a H2A.1-1: no reutilizar un lote H2A anterior como aprobación de esta regla.
No se cambió la identidad estable del origen. AGENTS.md y el DDL para instalaciones
nuevas se alinearon con la decisión autorizada.

## Respaldo, aplicación y validación local

Se verificó Compose del repositorio: `webjudicial-dev`, contenedor
`webjudicial-dev-db-1`, PostgreSQL 17.11, publicado solo en 127.0.0.1:5433,
base `webjudicial`. Antes de modificar: columna date NOT NULL, sin DEFAULT, 0 casos.

Respaldo externo completo en formato pg_dump custom:

`C:\Users\Practicante2026\Documents\FFDL-backups\webjudicial-h2a1-20261117\webjudicial-before.dump`

SHA-256:
`77A6848A7E7B6BDE156A6960F6E06E054CF64B8DE01905BE65054A96E571056E`.

Se verificó pg_restore --list y una restauración completa --exit-on-error en un
PostgreSQL 17 temporal aislado, sin red ni puertos publicados y con almacenamiento
tmpfs. Se compararon cantidades y huellas de las 16 tablas con el origen: iguales.
El contenedor temporal fue retirado identificándolo por su ID exacto.
El respaldo de la limpieza anterior no se alteró.

Se aplicó manualmente `database/migrations/007_fecha_traslado_opcional.sql`, con
ON_ERROR_STOP, BEGIN/COMMIT, lock_timeout=5s y statement_timeout=30s:

```sql
ALTER TABLE public.casos ALTER COLUMN fecha_traslado_juridico DROP NOT NULL;
```

Después: `is_nullable=YES`, sin DEFAULT, 0 casos. Las huellas de las 16 tablas
coinciden con el respaldo; también coinciden índices, PK, UNIQUE y FK. No se
escribieron registros de prueba en la base de desarrollo para validar la fecha.
Las creaciones/ediciones de prueba ocurrieron en PostgreSQL aislado de Testcontainers.
No se aplicaron otras migraciones ni se habilitó Flyway o ddl-auto=update.

## Frontend: incompatibilidad pendiente

Se revisó sin modificarlo. `core/models/expediente-api.ts` declara la fecha como
string; `registro-form.ts` usa Validators.required; `casos.config.ts` la marca
required=true. Por eso la API permite null, pero la UI actual todavía puede impedir
crear/editar sin fecha y no tiene un contrato de nulabilidad consistente.
Queda pendiente una tarea autorizada de frontend para contrato string | null,
formularios opcionales, serialización null y filtros/presentación compatibles.
No se debe afirmar que el cambio ya está disponible completamente desde la UI.

## DRY-RUN actualizado

Se ejecutó el lector sobre el original con catálogo real e inventario previo de
H1.2, sin inventar correspondencias manuales y sin conectar el lector a PostgreSQL.
El inventario sigue siendo una referencia, no una reserva transaccional actual.

| Resultado | Cantidad |
|---|---:|
| Expedientes / fichas vinculadas / pendientes | 41 / 36 / 13 |
| Fechas válidas conservadas / ausentes admitidas | 8 / 33 |
| Actuaciones válidas H1.2 / pendientes / omitidas | 250 / 125 / 1 |
| Casos H2A.1 bloqueados / en revisión / listos | 35 / 6 / 0 |
| Incidencias de campos obligatorios ausentes, antes / ahora | 131 / 98 |
| Escrituras del lector | 0 |

Las 33 ausencias ya no generan incidencia de obligatoriedad. No se desbloquea
completamente ningún caso: permanecen las validaciones financieras y las revisiones
de identidad individual, catálogos, estados, autoría y alcance. Las actuaciones
válidas del lector tampoco equivalen a registros aprobados para persistencia.

[Resumen](docs/historico-h2a.1/resultado-implementado/resumen.txt),
[manifiesto](docs/historico-h2a.1/resultado-implementado/manifiesto.csv),
[previsualización por origen](docs/historico-h2a.1/resultado-implementado/previsualizacion.csv).
La evidencia H2A anterior y la simulación documental anterior se conservan.

## Diagnóstico de los 42 importes

Se analizaron los valores originales OOXML de las coordenadas detectadas por H2A,
comprobando SHA-256 del original, tipo y estilo de celda. No se ejecutaron macros,
evaluadores de fórmulas o modificaciones del libro. Las 42 celdas son NUMERIC con
valor directo; ninguna es una celda FORMULA. Esto describe el almacenamiento actual,
no demuestra si un sistema previo calculó esos valores antes de exportarlos.

| Campo | Incidencias | Compatible con representación | Diferencia decimal significativa |
|---|---:|---:|---:|
| capital | 3 | 3 | 0 |
| gastos_administrativos | 4 | 4 | 0 |
| mora | 35 | 0 | 35 |
| Total | 42 | 7 | 35 |

Metodología: BigDecimal del literal original; calcular únicamente un escenario de
comparación HALF_UP a dos decimales y delta = comparación - original. Para distinguir
residuos compatibles con representación se usa abs(delta) <= 2 ULP del double
correspondiente, con límites de signo/rango del destino comprobados antes. Es una
clasificación diagnóstica conservadora, **no prueba del origen del residuo ni una
regla aprobada para normalizar datos reales**. Se preserva el literal original.

En las 7 incidencias compatibles, la diferencia absoluta está entre
0.0000000000002 y 0.000000000001. En las otras 35, entre 0.00000439999995 y 0.004971:
son diferencias reales de precisión decimal superiores al umbral de representación,
no evidencia de que el saldo sea incorrecto o de que exista una diferencia de centavos
ya contabilizada. No atribuirlas automáticamente a un error del abogado o del sistema.

Formatos visuales: 35 celdas `#,##0.00`, 6 celdas con formato contable de dos
decimales y 1 con `General`. El estilo visual de dos decimales **no elimina** la
precisión almacenada. La vista privada renderizada utiliza DataFormatter/Locale.US;
es una vista diagnóstica, no una captura de Excel con la configuración regional
del usuario. También se comparó HALF_EVEN: coincide con HALF_UP en estas 42 celdas,
lo que no demuestra que ambas reglas sean equivalentes para archivos futuros.

Cada incidencia incluye hoja, fila, columna, sourceId, campo, tipo, origen directo,
formato literal, diferencia y umbral en el [CSV compartible](docs/historico-h2a.1/diagnostico-financiero/incidencias.csv).
Los valores numéricos originales, visualización y escenarios completos se guardaron
**solo fuera del repositorio**, para revisión local autorizada:

`C:\Users\Practicante2026\Documents\FFDL-backups\webjudicial-h2a1-20261117\diagnostico-financiero-final-privado.csv`

Ese archivo no incluye nombres ni números judiciales, pero contiene importes reales;
no copiarlo a logs, repositorio o canales públicos. Los informes compartibles usan
referencias seudónimas y deltas, sin valores de capital/saldo originales. Mantener
control de acceso: seudónimo no significa imposible de correlacionar con el Excel.

### Reglas de conversión propuestas, no aplicadas

1. Mantener el valor original exacto y la evidencia de origen antes de cualquier
   conversión futura. Nunca tratar ausencia como cero ni confundir estilo y valor.
2. Para los 7 residuos compatibles, proponer una normalización al centavo solamente
   tras aprobar explícitamente tolerancia, rango, escala y regla de redondeo; registrar
   valor anterior, candidato, delta y responsable. El diagnóstico no los aprueba.
3. Para las 35 moras con precisión significativa, solicitar decisión financiera:
   confirmar precisión histórica y aprobar una regla uniforme, como HALF_UP o
   HALF_EVEN, o conservar esa precisión mediante un diseño de almacenamiento aprobado
   aparte. No escoger una regla por ser la predeterminada de una herramienta.
4. No modificar el cálculo financiero actual ni importar mediante un servicio que
   recalcule automáticamente saldos históricos sin una compatibilidad aprobada.

No se introdujo esta tolerancia en el lector/importador: las 42 incompatibilidades
de escala siguen vigentes hasta aprobar una política. No se actualizó ni redondeó
ningún importe en el Excel o PostgreSQL.

### Posibles desbloqueos

Aceptar solo los 7 residuos quitaría 7 incidencias de campo, pero **0 bloqueos de
expediente**: todos esos casos también están entre las 35 moras pendientes.
Si se aprobaran y aplicaran en una fase futura reglas para los 42 importes, los
35 casos podrían pasar de BLOCKED a REVIEW por precisión. **0 quedarían READY**,
porque seguirían los otros pendientes de H2A. Esta es una simulación condicional,
no aprobación de los importes ni autorización para importarlos.

[Escenarios por expediente](docs/historico-h2a.1/diagnostico-financiero/escenarios-por-expediente.csv)
identifica los 41 orígenes, coordenadas y cantidades por causa; deja explícitos
scenario_approved=false y conversion_applied=false.

## Pruebas ejecutadas

Suite relacionada, Maven 3.10.0/Java 25, PostgreSQL temporal aislado:

```text
mvn -o -Dapp.documentos.storage-path=target/h2a1-test-document-storage -Dtest=Historical*Tests,CorrelativoProposalTests,FechaTrasladoOpcional*,CasoServiceTests,SolicitudesPresentacionTests,ConcurrenciaTests verify
```

**114 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS.** Incluye H1/H1.1/H1.2,
H2A.1, diagnóstico financiero, creación/lectura con fecha válida, omitida y null,
edición null → fecha → null con auditoría, fecha inválida rechazada, autorización,
versión obsoleta y concurrencia. La prueba de migración parte del esquema anterior
con una fecha válida: verifica que la migración repetida conserva datos, índices,
FK/UNIQUE y admite nuevos null; confirma que SET NOT NULL no se puede revertir con
nulls presentes. Los casos y usuarios de prueba son sintéticos y no se crean en desarrollo.

Se ejecutó también **la suite global**:

- Primer intento: 591 pruebas, 0 fallos de aserción y 396 errores, por el arranque
  sin `app.documentos.storage-path` en la configuración de test existente.
- Segundo intento, proporcionando esa propiedad solo para la ejecución: 596 pruebas,
  **8 fallos y 17 errores; BUILD FAILURE**. Afectan a AutorizacionSucursalTests,
  VersionesModulosTests y MigracionVersionesModulosTests: categorías de documentos
  nulas, entradas JSON incompatibles con documentos y validación de nombre de grupo.
  Las pruebas de fecha opcional y migración pasan. Los puntos fallidos revisados usan
  contratos de documentos/grupos que no se modificaron en esta entrega; no se ejecutó
  un checkout anterior completo para declarar una comparación de baseline formal.
  No se afirma que la suite global esté verde. No se corrigieron esos módulos fuera
  del alcance de H2A.1.

Logs locales: `backend/target/h2a1-verify.log` y
`backend/target/h2a1-related-verify.log`. La propiedad de almacenamiento se pasó por
CLI; no se alteró la configuración permanente de documentos. Los logs de pruebas
solo contienen fixtures sintéticos; el diagnóstico real no imprime importes.

También se ejecutaron restauración de respaldo, comparación de datos/metadatos,
DRY-RUN real actualizado, diagnóstico y simulación de desbloqueos. El original
conservó sus bytes. No se ejecutaron pruebas o build de frontend: no se modificó.

## Archivos modificados o creados

Modificados: AGENTS.md; backend/pom.xml (solo inclusión del recurso SQL de test,
conservando cambios previos); Caso.java; CasoDto.java; CasoService.java;
HistoricalBatchPlanner.java; HistoricalBatchPlannerTests.java; database/DB_judicial.sql;
referencias de estado en HISTORICO-H2A.md y HISTORICO-H2A.1-REQUISITOS.md.

Nuevos: migración 007; FechaTrasladoOpcionalMigrationTests.java;
FechaTrasladoOpcionalHttpTests.java; HistoricalAmountDiagnostic.java y su prueba;
tools/HistoricalAmountReview.java; este informe y
docs/historico-h2a.1/Evaluar-DesbloqueoFinanciero.ps1, más los reportes bajo
diagnostico-financiero/ y resultado-implementado/. Los archivos de requisitos y
simulación de la fase anterior no se eliminaron. Los backups/detalles privados
se guardan fuera del repositorio.

## Reversión

Desactivar la planificación conserva `historical.migration.h2a.enabled=false` y
`historical.migration.enabled=false`. No existe ejecutor de importaciones reales.

Para revertir solo el esquema, revisar primero:

```sql
SELECT count(*) FROM public.casos WHERE fecha_traslado_juridico IS NULL;
```

Solo si es cero, y tras revisar el entorno y coordinación de consumidores, una
transacción con lock_timeout puede usar `ALTER TABLE public.casos ALTER COLUMN
fecha_traslado_juridico SET NOT NULL`. Hoy casos está vacío; esta reversión no se
ejecutó. Si aparecieran nulls legítimos, detenerse: no inventar fechas ni borrar
casos. No restaurar toda la base para revertir una sola restricción.

Para recuperación de emergencia, el respaldo tiene `RESTAURACION.md` en su carpeta:
restaurar primero en una base vacía revisada, nunca encima de la actual con --clean
sin una autorización adicional. Incluye esquema y datos de la base, no roles
globales ni configuración completa del clúster. Verificar hash y huellas antes
de usarlo; el respaldo recupera la obligatoriedad anterior.

Para revertir código: retirar exclusivamente los cambios de fecha opcional,
inclusión SQL de test y archivos nuevos de esta entrega; coordinarlo con el esquema
y los consumidores. No restaurar archivos completos de pom/configuración/historico
que tienen trabajo local anterior. No usar reset, stash ni borrar el módulo
histórico completo. No aplicar automáticamente SET NOT NULL al retirar código.

Pendientes: adaptación de frontend, revisión de fallos globales fuera de esta
entrega y aprobación de una política financiera antes de preparar cualquier
normalización. H2B y la importación real continúan sin habilitarse.
