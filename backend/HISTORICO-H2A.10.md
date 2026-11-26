# H2A.10 — Conciliación de catálogos para aprobación

19/11/2026. Exclusivamente DRY-RUN. Se revisaron AGENTS.md, Git, H2A.8/H2A.9,
las propuestas, el lector, el planificador y sus pruebas. Se conservaron todos
los cambios locales. No se modificaron PostgreSQL, Excel, frontend, entidades,
importadores anteriores, importes, actuaciones, permisos o dependencias. No se
ejecutaron macros, fórmulas, migraciones, commits, push, despliegues ni H2B.

## Verificación actual de PostgreSQL

Se consultó el contenedor existente `webjudicial-dev-db-1`, healthy,
PostgreSQL 17.11, base **webjudicial en 127.0.0.1:5433**. La captura de trabajo
es del **19/11/2026 14:52:24 Guatemala / 20:52:24 UTC**, obtenida en transacción
REPEATABLE READ READ ONLY y con menos de cinco minutos al comenzar ambos DRY-RUN.
No se empleó una instantánea antigua para declarar correspondencias o READY.

| Catálogo | Registros actuales |
|---|---:|
| Sucursales | 3: 694 Guatemala/GUA, 695 Mazatenango/MAZ, 696 Quetzaltenango/QUE |
| Estados | 4: 1 En proceso, 2 Finalizado, 3 Suspendido, 4 Reabierto |
| Juzgados | 0 |
| Tipos de juicio | 0 |
| Tipos de garantía | 0 |
| Oficiales | 0 |

Se confirmó el estado efectivo posterior a la migración 008: cancelado y
transaccion nullable, sin defaults SQL; estado_id continúa nullable sin default.
No se volvió a aplicar 008. No existe tabla de historial Flyway; esta comprobación
es del esquema real y complementa el recibo de aplicación de H2A.9.

Casos, demandados, grupos, actuaciones y documentos siguen en cero; hay siete
roles, un usuario y un administrador activo. La segunda consulta conservó
exactamente conteos, catálogos, esquema, ocupación y controles de integridad.
No se inició ni modificó el PostgreSQL nativo de Windows en 5432.

El cierre de solo lectura se completó el **20/11/2026**: la consulta inicialmente
pendiente por un límite de uso de la revisión automática se pudo ejecutar tras
iniciar Docker Desktop existente, que estaba detenido. No se crearon ni
reemplazaron contenedores o volúmenes. La lectura final confirmó que conteos,
catálogos, esquema, ocupación, integridad y SHA-256 del Excel permanecen iguales
a la captura usada en el análisis. No se repitieron ni se presentan como nuevas
las pruebas ejecutadas el 19/11/2026.

## Tabla resumida para copiar a la conversación

| Catálogo | Literales H2A.8 | Fórmulas | Referencias usadas por los 30 validados | Solo los 11 en revisión | Referencias que requieren revisión manual |
|---|---:|---:|---:|---:|---:|
| Juzgados | 28 | 1 | 23 | 6 | 11 |
| Tipos de juicio | 4 | 0 | 4 | 0 | 2 |
| Tipos de garantía | 2 | 0 | 2 | 0 | 0 |
| Oficiales | 9 | 1 | 8 | 2 | 9 |
| **Total** | **43** | **2** | **37** | **8** | **22** |

Las columnas de las dos prioridades suman 45 propuestas. Revisión manual es
transversal: no debe sumarse nuevamente. Las cantidades son referencias de
catálogo, no cantidades de expedientes ni registros nuevos aprobados.

Acciones recomendadas sobre las 45 referencias:

- **CREAR tras aprobación: 23** literales sin variantes detectadas ni coincidencias actuales.
- **REVISIÓN MANUAL: 22**: veinte referencias de los diez pares y dos fórmulas.
- **REUTILIZAR: 0** en esos cuatro catálogos actualmente vacíos.
- **CONSERVAR NULL: 0** entre las 45, pues ninguna representa una ausencia auténtica.

Estas recomendaciones no son aprobaciones ni una autorización para crear datos.
La opcionalidad de un FK no permite descartar un nombre conocido o una fórmula.
Los 41 estados desconocidos sí se conservan NULL, fuera de estas 45 propuestas.
Las sucursales y el dominio de cuatro estados existentes se mantienen reutilizables
sin crear registros; no se adjudicó un estado a ningún expediente.

## Valores, repeticiones y variantes

Se verificaron **164 ocurrencias** (cuatro campos por expediente) y su pertenencia
al mismo source_id, hoja, fila y celda. De las 45 propuestas, 19 se utilizan en
más de un expediente y 26 solo en uno. Los 43 literales son los valores lógicos
conservados por H2A.8, cuyo lector retira espacios de borde.

La lectura exacta de las celdas conserva **44 representaciones literales**:
PROPOSAL-039 tiene dos originales que difieren en espacios de borde. No se
perdieron esos caracteres ni se creó una identidad judicial adicional; los
originales exactos de las 164 celdas están en el inventario privado Base64.
El valor lógico anterior y el original exacto por celda quedan diferenciados.

La propuesta de formato conserva palabras, mayúsculas, acentos y puntuación;
solo usa NFC y compacta espacios. La comparación adicional sin diferencias de
mayúsculas/acentos/puntuación es una herramienta para detectar posibles variantes,
**no una regla de identidad ni una fusión**. Cada referencia conserva su propia
clave simbólica CATREF, sin números de PostgreSQL inventados.

Los diez pares revisados individualmente son:

| Catálogo | Referencias PROPOSAL | Diferencia de comparación | Acción |
|---|---|---|---|
| Juzgados | 003 / 013 | Acentos, puntuación o espacios internos | Revisión manual |
| Juzgados | 006 / 025 | Acentos, puntuación o espacios internos | Revisión manual |
| Juzgados | 008 / 029 | Mayúsculas o espacios | Revisión manual |
| Juzgados | 014 / 027 | Mayúsculas o espacios | Revisión manual |
| Juzgados | 024 / 026 | Acentos, puntuación o espacios internos | Revisión manual |
| Oficiales | 031 / 038 | Mayúsculas o espacios | Revisión manual |
| Oficiales | 032 / 035 | Mayúsculas o espacios | Revisión manual |
| Oficiales | 033 / 036 | Mayúsculas o espacios | Revisión manual |
| Oficiales | 034 / 039 | Mayúsculas o espacios | Revisión manual |
| Tipos de juicio | 042 / 043 | Mayúsculas o espacios | Revisión manual |

Siete pares solo muestran diferencias de mayúsculas/espacios; tres requieren
examinar acentos/puntuación/espaciado interno. Se conservaron ambas referencias
en todos. En oficiales debe confirmarse también si el nombre representa una
categoría global o un oficial distinto por juzgado; el modelo actual no contiene
esa relación. No se inventó una vinculación para resolverlo.

Las fórmulas son **PROPOSAL-015, juzgado H1!E19**, y **PROPOSAL-037, oficial
H1!G19**. No se evaluaron ni se utilizó un resultado almacenado como nombre.
La fila 19 sigue además en revisión de identidad e integrantes. No aparecieron
otros marcadores desconocidos, ausencias auténticas o tipos inesperados dentro
del conjunto examinado. Un valor desconocido futuro no se convierte automáticamente
en NULL: el analizador mantiene su revisión y su procedencia.

## Tabla completa para aprobación y correspondencias

La tabla completa solicitada con **valor original legible y propuesta de formato**
está fuera del repositorio para evitar exponer posibles nombres o referencias
personales de las fórmulas:

```text
C:/Users/Practicante2026/Documents/FFDL-backups/historico-h2a10-20261119/final-checked/
  revision-para-aprobacion.md
  decisiones-catalogos-originales.csv
  originales-exactos-base64.csv
```

Incluye las 45 referencias, catálogo, valor histórico, formato propuesto,
cantidad total y por prioridad, hoja/celdas, acción, motivo y aprobación requerida.
El CSV tiene aprobaciones `false`; editarlo no activa escrituras ni modifica
la elegibilidad real. Los textos exportados se protegen frente a interpretación
como fórmulas CSV; Base64 conserva los originales exactos, pero **no cifra datos**.

Dentro del repositorio están las versiones anonimizadas:

- [Decisiones y correspondencias propuestas](docs/historico-h2a.10/resultado-final/decisiones-catalogos.csv): valores mediante huellas, claves CATREF y candidatos existentes, sin IDs nuevos.
- [Variantes pendientes](docs/historico-h2a.10/resultado-final/variantes-pendientes.csv).
- Catálogos agrupados: `catalogo-juzgados.csv`, `catalogo-tipos_juicio.csv`,
  `catalogo-tipos_garantia.csv`, `catalogo-oficiales.csv`, en el mismo directorio.
- [Resumen para conversación](docs/historico-h2a.10/resultado-final/resumen-para-conversacion.md).

No hay correspondencias confirmadas nuevas para los cuatro catálogos vacíos.
Las claves CATREF y los grupos de comparación son referencias documentales;
no son IDs ni se pasan al planificador real como aprobaciones ficticias.

## Prioridad de los 30 expedientes

Las **37 referencias necesarias para los 30** incluyen veinte propuestas sin
variantes y 17 referencias de pares que requieren aprobación. Las ocho usadas
solo por los once casos en revisión incluyen tres literales sin variantes,
tres referencias de pares y las dos fórmulas.

Como partición excluyente, para evitar doble conteo:

| Grupo | Propuestas |
|---|---:|
| A. Necesarias para los 30 y sin ambigüedad detectada | 20 |
| B. Solo los once en revisión y sin ambigüedad detectada | 3 |
| C. Variantes o información insuficiente, en cualquiera de las prioridades | 22 |

[Prioridad de catálogos para los 30](docs/historico-h2a.10/resultado-final/prioridad-30-validados.csv)
y [referencias exclusivas de los once](docs/historico-h2a.10/resultado-final/exclusivos-11-revision.csv).
Los grupos léxicos sugeridos son 33 en total y 30 utilizados por los validados;
**no representan 33 o 30 entidades cuya creación esté aprobada**.

## Simulación sin IDs ficticios

| Supuesto futuro, todavía no aprobado/aplicado | Casos con todos sus catálogos cubiertos | De los 30 validados | READY tras resolver únicamente esos catálogos | READY real |
|---|---:|---:|---:|---:|
| Aprobar y registrar solo las 23 propuestas sin variantes | 1 | 1 | 0 | 0 |
| Resolver individualmente las 37 referencias de prioridad, incluidas sus variantes | 34 | 30 | 0 | 0 |
| Resolver todas las 43 referencias literales | 40 | 30 | 0 | 0 |

El único caso cubierto en el primer supuesto es hoja 1, **fila 2**, referencias
018/030/041/044. Incluso ese caso conserva decisiones ajenas a catálogos.
El segundo supuesto cubre adicionalmente cuatro casos ya en revisión (filas
6/12/23/24), pero no resuelve sus incidencias financieras o de actuaciones.
El tercero deja sin resolver los catálogos por fórmula de fila 19; los otros
diez casos con incidencias particulares continúan en revisión de origen.

**Hasta 30 expedientes podrían llegar a READY solo si se aprueban y materializan
sus correspondencias y se resuelven todas las condiciones restantes**. No son
30 READY actuales ni 30 que se habiliten solo al crear catálogos. La simulación
conserva todas las causas, nunca asigna IDs y no altera el estado real del plan.

Los treinta casos son filas 2/3/4/5/7/8/9/10/11/13/14/15/16/17/18/20/21/25/26/
27/28/32/33/34/35/37/39/40/41/42, hoja 1.
[Lista individual de los treinta potencialmente preparables](docs/historico-h2a.10/resultado-final/expedientes-prioritarios-30.csv).
[Lista de los once en revisión](docs/historico-h2a.10/resultado-final/expedientes-en-revision-11.csv).
[Los tres escenarios por expediente](docs/historico-h2a.10/resultado-final/simulacion-expedientes.csv).

Condiciones pendientes en los 41, enumeradas también por caso: interpretación
aprobada de con lugar, desistido, archivado y tres clases de oficios; relación
con grupos; actor autenticado, inventario de idempotencia y contrato revisado
de persistencia/procedencia. Dos literales de oficio de salario (filas 2 y 8)
y uno de bancos (fila 2) requieren revisión particular. No se aprobó X para
estos otros campos ni se convirtió su ausencia en FALSE.

Los once casos conservan sus problemas de filas 6/12/19/22/23/24/29/30/31/36/38:
cuatro totales discrepantes, integrantes/identidad y fórmulas en fila 19,
monto reclamado en 29, costas en 31 y actuaciones locales en 12/22/36/38.
Estado judicial desconocido permanece NULL y separado de demanda presentada.
Cancelado y Transacción conservan TRUE/FALSE/NULL según H2A.9.

## Validación y conservación

Se ejecutó verify con Maven instalado por el wrapper y repositorio local offline:

```text
-Dtest=Historical*Tests,CorrelativoProposalTests,ActuacionServiceTests,CalculoFinancieroTests,DemandadoServiceTests,LegacyImportTests
```

**242 pruebas aprobadas, cero fallos, errores u omitidas**, incluidas 16 nuevas.
Este alcance incluye las 226 regresiones históricas/financieras pertinentes;
no equivale a repetir las 287 de H2A.9, que incluían HTTP, migración y restauración.
Las nuevas prueban formato sin pérdida de acentos/puntuación, variantes sin
fusión, prioridades y conteos distintos, fórmulas pendientes, opcional/obligatorio,
captura antigua, referencias contradictorias, conservación de incidencias,
potencial READY sin alterar el estado real, determinismo y diagnósticos redactados.
Log: `target/h2a10-related-final.log`. Se compiló el CLI y se ejecutaron dos DRY-RUN
reales: los **38 archivos generados** coincidieron byte a byte.

No se repitieron suite global, pruebas HTTP, Testcontainers o frontend: esta
fase solo agrega un analizador y reportes sin cambios en esas capas. Los fallos
globales previos de H2A.9 no se declaran corregidos. En esta fase no hubo escrituras
de prueba en PostgreSQL local ni en otra instancia.

Se mantienen 41 casos, 30 con origen validado, once en revisión, cero READY;
51 integrantes identificados y 50 totales individuales completos; 250 actuaciones
vinculadas, 125 pendientes y 13 fichas sin asociación. Los informes de importes,
distribución financiera, actuaciones, fechas y las 45 propuestas originales
coinciden exactamente con H2A.9. No se cambió ningún cálculo ni alcance por demandado.

SHA-256 del Excel antes y después:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
[Verificaciones de repetición y conservación](docs/historico-h2a.10/resultado-final/verificaciones.txt).

## Archivos, riesgos y reversión

Solo se agregaron archivos nuevos:

- `src/main/java/com/ffdl/webjudicial/historico/service/HistoricalCatalogReview.java`.
- `src/test/java/com/ffdl/webjudicial/historico/HistoricalCatalogReviewTests.java`.
- `tools/HistoricalH2a10Review.java`.
- Este documento y los informes bajo `docs/historico-h2a.10/`.

No se editaron implementaciones H1–H2A.9. El nuevo CLI reutiliza su lectura y
evaluación actuales; recibe Excel, captura READ ONLY de menos de cinco minutos,
salida nueva y directorio privado externo existente. No tiene repositorios,
conexión SQL, métodos de creación de catálogos ni mecanismo de escritura real.
Los reportes usan CREATE_NEW y no sobrescriben archivos anteriores. Capturas
y claves son evidencia offline, no credenciales ni aprobaciones de un usuario.

Riesgos: comparar formato no prueba identidad judicial; un nombre de oficial
puede necesitar aclarar su ámbito; las fórmulas no son ausencias; los otros
once problemas no desaparecen al completar catálogos. La base debe consultarse
nuevamente antes de crear o reutilizar registros, para evitar duplicados por
cambios posteriores a esta captura.

Reversión exclusiva H2A.10: revisar que nadie haya editado después los tres
archivos nuevos enumerados y retirarlos junto con este informe y su carpeta
de reportes, conservando la evidencia privada si se necesita auditoría.
No hay SQL ni datos que revertir. **No revertir 008 ni los cambios de H2A.9**;
no usar reset, stash, clean o restauración general sobre el trabajo local previo.

Siguiente paso: revisar la tabla privada, aprobar los 20 literales prioritarios
sin variantes, decidir las 17 referencias prioritarias ambiguas y confirmar
los nombres/ámbitos. Cualquier creación posterior requiere autorización nueva,
captura actual y revalidación de duplicados; esta fase no la realiza.
