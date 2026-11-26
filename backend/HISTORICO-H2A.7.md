# H2A.7 — Conciliación de catálogos y estados históricos

19 de noviembre de 2026. Ejecución exclusivamente DRY-RUN, sin importar datos,
crear catálogos, aplicar migraciones ni iniciar H2B. Se conservaron los cambios
locales. Se revisaron AGENTS.md, Git, H2A.6, entidades, DTO y servicio de casos.
No se modificaron Excel, PostgreSQL, frontend, EnEjecucion, permisos, secretos
ni cálculos financieros habituales. No se ejecutaron macros ni fórmulas.

## Diagnóstico de Docker y PostgreSQL

La causa observada de la indisponibilidad era Docker Desktop detenido: no había
daemon accesible ni procesos Desktop activos. La instalación es por usuario,
en `%LOCALAPPDATA%/Programs/DockerDesktop`, no en Program Files; no depende de
un servicio global Docker registrado en Windows.

Se inició **la instalación existente** de Docker Desktop con ventana oculta.
Su política de reinicio `unless-stopped` levantó el contenedor existente
`webjudicial-dev-db-1`; no se ejecutó `compose up/down`, no se crearon o
reemplazaron contenedores, volúmenes ni bases. No se cambió infraestructura.

| Comprobación | Resultado observado |
|---|---|
| Contenedor | `webjudicial-dev-db-1`, proyecto `webjudicial-dev` |
| Identidad | `f6dadf50fb0f58d40603a855f73d87765bdc7d75f752a309ad9ee681be1cf9bd` |
| Creación original | 28/10/2026, 14:07:35 UTC |
| Arranque actual | 19/11/2026, 17:50:12 UTC |
| Estado | running, healthy, RestartCount 0 |
| Imagen / servidor | `postgres:17-alpine` / PostgreSQL 17.11 |
| Puerto publicado | exclusivamente `127.0.0.1:5433` → 5432 |
| Volumen existente | `webjudicial-dev_postgres_data` |
| Base / usuario técnico | `webjudicial` / `webjudicial` |
| Configuración de aplicación | puerto 5433, `ddl-auto=validate`, Flyway desactivado |

También existe el servicio nativo `postgresql-x64-18` en 5432. Es otra instancia:
no se utilizó como sustituto, no se consultaron sus tablas ni se modificó.

La captura de trabajo se obtuvo a las **12:05:10 de Guatemala (18:05:10 UTC)**,
en una transacción `REPEATABLE READ READ ONLY`. Ambos DRY-RUN comenzaron con
esa captura de menos de cinco minutos; no se usó la del 18 de noviembre.
La herramienta rechaza capturas antiguas y destinos distintos del autorizado.
Esta comprobación es evidencia de esa ejecución, no garantiza disponibilidad futura.

Los conteos actuales fueron: casos, demandados, grupos, actuaciones y documentos
**0**; usuarios **1**, administrador activo **1**, roles **7**, sucursales **3**.
Se observaron cero restricciones sin validar, índices inválidos, correlativos
duplicados y referencias huérfanas en casos/sucursales, demandados/casos y
actuaciones/casos. Una segunda captura confirmó que conteos, catálogos,
ocupación, esquema e indicadores de integridad permanecieron iguales.
Son comprobaciones lógicas y de disponibilidad: no constituyen una prueba de
restauración, autenticación del portal o certificación física completa de PostgreSQL.

## Catálogos actuales y propuestas

Las sucursales verificadas siguen siendo 694 Guatemala/GUA, 695 Mazatenango/MAZ
y 696 Quetzaltenango/QUE. No se asignaron IDs nuevos.

| Catálogo | Existentes en PostgreSQL | Propuestas literales distintas | Grupos léxicos propuestos | Fórmulas pendientes |
|---|---:|---:|---:|---:|
| Juzgados | 0 | 28 | 23 | 1 |
| Tipos de juicio | 0 | 4 | 3 | 0 |
| Tipos de garantía | 0 | 2 | 2 | 0 |
| Oficiales | 0 | 9 | 5 | 1 |
| Estados | 4 | 0 | 0 | 0 |
| Total de las 45 propuestas anteriores | — | 43 | 33 | 2 |

Clasificación de esas **45** propuestas: A confirmadas **0**; B existentes
reutilizables **0**; C candidatas nuevas **43**; D ambiguas **2**; E ausencias
opcionales **0**. Las dos fórmulas son juzgado y oficial, hoja 1 fila 19:
`PROPOSAL-015` y `PROPOSAL-037`. No se evaluaron ni se aceptaron como nombres.

Fuera de ese conjunto de 45: las tres sucursales tienen correspondencia A
verificada; los cuatro estados son registros B reutilizables, **sin asignación
histórica aprobada**. Los 41 casos carecen de columna Estado: su ausencia es
técnicamente compatible con NULL (categoría E), pero requiere aprobar su
tratamiento funcional antes de declararlos listos.

Los diez pares de variantes léxicas son cinco de juzgados, cuatro de oficiales
y uno de tipos de juicio. Comparten texto tras normalizar espacios, acentos,
mayúsculas y puntuación; **no prueban identidad judicial**. Permanecen separados
en las propuestas originales y no se fusionaron automáticamente. Los 33 grupos
son una ayuda de revisión, no una autorización para crear 33 entidades. Debe
confirmarse también si los oficiales necesitan distinguirse por juzgado.

[Conciliación de las 45 propuestas](docs/historico-h2a.7/resultado-final/conciliacion-45-propuestas.csv),
[referencias y filas de origen](docs/historico-h2a.7/resultado-final/catalogos-propuestas.csv),
[variantes pendientes](docs/historico-h2a.7/resultado-final/alias-lexicos-pendientes.csv).

Los valores literales, incluidos posibles nombres, se mantienen fuera del
repositorio, en `C:/Users/Practicante2026/Documents/FFDL-backups/historico-h2a7-20261119/validado/catalogos-valores-privados.csv`.
Relaciona cada texto con `PROPOSAL-*` para revisión local; contiene una columna
legible protegida frente a interpretación como fórmula CSV y el original en
Base64. **Base64 no cifra datos**; conservar el directorio bajo acceso restringido.
Los informes del repositorio contienen huellas, coordenadas e IDs técnicos,
sin nombres ni números judiciales reales.

## Campos obligatorios y opcionales

PostgreSQL, JPA y CasoDto permiten ausencia de juzgado, tipo de juicio, garantía,
oficial y estado: FKs nullable, relaciones sin `optional=false`, DTO sin
`@NotNull` (los IDs proporcionados sí deben ser positivos y existir).
Sucursal y correlativo son obligatorios y únicos en conjunto.

No hay valores ausentes en las cuatro columnas de catálogos del Excel: hay
40 referencias literales a juzgado/oficial y las fórmulas de la fila 19; los
41 casos tienen juicio y garantía literales. La opcionalidad **no justifica
descartar esas referencias existentes ni sustituir una fórmula por NULL**.
Para una ausencia auténtica sí se propone conservar NULL; no crear un catálogo
«Desconocido». Estado es opcional técnicamente, con decisión funcional pendiente.

Las marcas booleanas son diferentes: `demanda_presentada`, `cancelado`,
`transaccion` y las restantes son NOT NULL y usan boolean primitivo en la entidad.
El DTO acepta Boolean nullable, pero omitirlo puede conservar el valor por
defecto. La entidad, PostgreSQL y el formulario crean demanda presentada=true;
cancelado/transacción=false. Esos defaults no prueban hechos históricos.
La importación futura debe resolver desconocidos explícitamente o presentar
una adaptación específica para revisión; no debe persistir defaults silenciosos.
No se cambió el esquema ni el comportamiento habitual de creación.

## Estados y marcas: evidencia y decisiones pendientes

Los estados actuales son: **1 En proceso**, **2 Finalizado** (`es_final=true`),
**3 Suspendido** y **4 Reabierto**. No se necesitan estados inventados.

| Campo | Evidencia real del resumen | Propuesta sin aplicar |
|---|---|---|
| Demanda presentada | 41 X y 41 fechas literales válidas de presentación | Aprobar X=TRUE para esta marca; conservar fechas. La propuesta procede del Excel, no del formulario |
| Cancelado | 6 X: filas 5, 9, 10, 13, 23, 37; 35 vacíos | Aprobar significado de X; mantener vacío desconocido hasta confirmación |
| Transacción | Columna ausente en los 41 | Revisión individual o regla explícita aprobada; ausencia no equivale a FALSE |
| Estado | Columna ausente en los 41 | Confirmar estado por expediente o aprobar conservación NULL; no inferirlo de cancelado, demanda o última actuación |
| Con lugar | 41 X | Confirmar significado jurídico de la marca, independientemente del estado |
| Desistido | 5 X, 36 vacíos | Confirmar marca y política de ausencia; no equiparar automáticamente a Finalizado |
| Oficios entregados al juzgado | 40 X, 1 vacío | Mismo criterio de aprobación por campo |
| Oficios a bancos | 40 X, 1 literal distinto | Revisar el literal de fila 2 sin convertirlo automáticamente en booleano |
| Oficio de salario | 13 X, 26 vacíos, 2 literales distintos | Revisar los literales de filas 2 y 8 |
| Archivado | Columna ausente en los 41 | Decisión explícita; no FALSE automático |

Las cinco filas con X en desistido también tienen X en cancelado; la fila 5
tiene cancelado sin desistido. Esto requiere distinguir marcas, no colapsarlas
en un único estado. No se propone Finalizado para los seis sin confirmación.
«Demanda presentada» es una marca y tampoco identifica por sí sola En proceso.

[Evidencia individual de estados y fechas](docs/historico-h2a.7/resultado-final/evidencia-estados-por-expediente.csv)
y [propuestas agrupadas](docs/historico-h2a.7/resultado-final/estados-marcas-propuestas.csv).
Todas tienen aprobación y aplicación `false`.

## Elegibilidad individual actualizada

| Clasificación | Total |
|---|---:|
| READY real | 0 |
| Origen validado, persistencia/decisiones pendientes | 30 |
| Revisión por incidencias de origen o actuaciones locales | 11 |
| Bloqueados por incompatibilidad técnica individual | 0 |

| Sucursal | Total | Origen validado pendiente | Revisión | READY |
|---|---:|---:|---:|---:|
| Guatemala | 22 | 16 | 6 | 0 |
| Mazatenango | 15 | 11 | 4 | 0 |
| Quetzaltenango | 4 | 3 | 1 | 0 |

Los 41 tienen catálogos y decisiones pendientes. La reserva por instantánea
antigua desapareció, pero eso solo no resuelve las demás causas. Permanecen
las condiciones preparatorias de actor autenticado, inventario de idempotencia,
decisión de relación con grupos y contrato de persistencia/procedencia revisado.
No se inventaron esas acreditaciones para obtener READY.

Los once casos con revisión de origen son las filas **6, 12, 19, 22, 23, 24,
29, 30, 31, 36 y 38**, hoja 1. Filas 6/23/24/30: totales originales discrepantes;
19: expediente/integrantes y referencias por fórmula sin verificar;
29: monto reclamado inválido por precisión no aprobada; 31: costas contradictorias
y total individual pendiente; 12/22/36/38: actuaciones locales pendientes u omitidas.
Resolver catálogos y decisiones podría dejar hasta **30 candidatos READY**,
si además se acreditan todas las condiciones técnicas; no es un resultado aprobado.
Los otros once requieren también resolver sus incidencias particulares.

La [matriz actualizada de los 41 expedientes](docs/historico-h2a.7/resultado-final/matriz-expedientes.csv)
incluye hoja, fila, identificador de origen, sucursal, correlativo pseudonimizado,
dimensiones de elegibilidad, demandados, saldos, actuaciones y todas las causas.
[Causas agrupadas y filas afectadas](docs/historico-h2a.7/resultado-final/causas-agrupadas.csv).
Las 13 fichas sin asociación permanecen pendientes; no crean un bloqueo global
de actuaciones para expedientes distintos con información verificable.

## Conservación y validación

Se mantienen **51 integrantes identificados**, **50 totales individuales
completos**, **250 actuaciones vinculadas**, **125 pendientes** y **13 fichas
sin asociación**. Las actuaciones pertenecen al caso, sin duplicación por demandado.
Persisten las fechas históricas opcionales: 36 fórmulas preservadas como NULL
con procedencia y cinco fechas literales válidas conservadas. No se fabrican
fecha, código de crédito ni identificadores internos de PostgreSQL.
Edictos vacío sigue siendo 0.00 con inferencia registrada; distribución igualitaria,
centavos exactos y cuatro totales discrepantes en revisión permanecen intactos.

Se ejecutó `verify` con selección:

```text
-Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests
```

**210 pruebas aprobadas, 0 fallos, 0 errores, 0 omitidas**: las 198 regresiones
anteriores y doce nuevas. Se utilizó Maven 3.10.0 instalado por el wrapper y
repositorio local en modo offline. Log: `target/h2a7-tests.log`.
Las nuevas pruebas cubren coincidencias propuestas/aprobadas, IDs inexistentes,
cambio de origen con ID válido, variantes léxicas, duplicados normalizados,
fórmulas no evaluadas, ausencia obligatoria/opcional, marcadores desconocidos,
captura no actual, estado ausente sin default y límites sin truncamiento.
Tras reforzar la prueba de cambio de origen se repitieron las doce nuevas.
No se ejecutó la suite global completa ni pruebas HTTP de autenticación en esta fase.

Las herramientas CLI se compilaron y se ejecutó el libro real dos veces con
la captura actual: los **19 archivos públicos fueron idénticos byte a byte**.
También coincidieron exactamente con H2A.6 los archivos de normalización,
distribución financiera, actuaciones, procedencia de fechas y propuestas originales.
SHA-256 del Excel antes/después:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.

## Archivos incorporados y reproducción

Solo se incorporan archivos nuevos de H2A.7:

- `src/main/java/com/ffdl/webjudicial/historico/service/HistoricalCatalogReconciler.java`.
- `src/test/java/com/ffdl/webjudicial/historico/HistoricalCatalogReconciliationTests.java`.
- `tools/HistoricalH2a7Reconciliation.java`: conciliación informativa sobre el CLI H2A.6.
- `tools/Export-HistoricalReadOnlySnapshot.ps1`: valida contenedor/puerto y exporta fuera del repositorio, sin sobrescribir.
- `tools/historico-h2a7-snapshot-readonly.sql`: consulta de auditoría READ ONLY, no migración.
- Este documento y `docs/historico-h2a.7/` con informes anonimizados.

Desde backend, con Docker ya disponible, generar una captura nueva mediante
el script PowerShell, con `-Destination` apuntando a un directorio privado
existente fuera del repositorio y un nombre nuevo `postgres-readonly-*.json`.
Compilar los CLI H2A.6 y H2A.7 con `target/classes` y las dependencias POI/Jackson
ya existentes. Ejecutar `HistoricalH2a7Reconciliation` con cuatro argumentos:
Excel, captura nueva, salida nueva, directorio privado externo existente.
La captura debe tener menos de cinco minutos. Los reportes usan CREATE_NEW:
seleccionar directorios nuevos para repetir; nunca sobrescribir los originales.
La captura JSON es evidencia local confiable, no un mecanismo de autenticación.

## Prioridad de resolución, riesgos y reversión

1. Revisar el listado privado, aprobar nombres y los diez pares de variantes;
   verificar las dos fórmulas de fila 19 por referencias seguras o revisión humana.
   Aprobar posteriormente qué catálogos crear; esta entrega no crea ninguno.
2. Aprobar por campo el significado de X; resolver los vacíos y las columnas
   ausentes sin FALSE implícito. Confirmar estado por caso o política NULL.
   Decidir de forma separada grupos y las tres marcas literales distintas.
3. Resolver las once incidencias individuales y mantener las fichas huérfanas
   en revisión separada. Antes de una futura persistencia, revisar contrato,
   auditoría, idempotencia, actor y correlativos transaccionales.

El principal riesgo sería confundir igualdad léxica con identidad o usar los
defaults del modelo como evidencia histórica. Ninguna propuesta nueva altera
la evaluación vigente de H2A.6 ni habilita escrituras. Las evidencias de base
deben recapturarse antes de cualquier nueva evaluación con cambios de catálogo.

Para revertir exclusivamente H2A.7, retirar **solo** los cinco archivos nuevos
de código/pruebas/herramientas enumerados, este documento y
`docs/historico-h2a.7/`, revisando antes que nadie los haya editado después.
No usar reset/clean sobre directorios compartidos: contienen trabajo previo
sin seguimiento. Los outputs temporales están en `target/h2a7-*` y las copias
privadas fuera del repositorio pueden conservarse como auditoría.
No hay reversión SQL, de Excel o de datos que ejecutar. Docker permanece operativo;
no se detuvo automáticamente para evitar afectar servicios que lo utilicen.
