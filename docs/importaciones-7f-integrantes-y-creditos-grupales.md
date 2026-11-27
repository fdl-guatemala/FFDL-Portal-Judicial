# Importaciones 7F — Integrantes y créditos grupales

**H2B permanece en NO-GO.** La propuesta 017 está reservada al laboratorio
desechable PostgreSQL 17. El motor conserva el perfil, los interruptores, el
permiso Admin y la autoridad de continuidad de 7B–7E.

## Asociación y montos

El origen de las relaciones y los criterios financieros se documentan en
[H1.2](../backend/HISTORICO-H1.2.md), [H2A.5](../backend/HISTORICO-H2A.5.md)
y [H2A.10](../backend/HISTORICO-H2A.10.md).

- El expediente conserva la identidad por sucursal y correlativo. La relación
  persona–expediente parte de la lista que H2A reconoce, directa o por referencia
  a una ficha cuya asociación ya está acreditada. La acreditación de laboratorio
  vincula el origen del expediente (SHA-256, hoja y fila), la ubicación y el orden
  de la lista, la generación y la sucursal verificada.
- Cada integrante exige una identidad acreditada y distinta dentro del expediente,
  así como seis bases individuales explícitas. Se comprueban precisión, signo,
  rango, saldo y total mediante el calculador existente. Se coteja la suma por
  concepto con la base normalizada de H2A. El monto reclamado individual es
  opcional y requiere acreditación propia cuando está presente. El monto
  reclamado y el total originales del expediente quedan como referencias en el
  registro del laboratorio. Las propuestas de reparto igualitario de H2A
  conservan su carácter de simulación.
- La acreditación distingue expedientes sin grupo de créditos grupales. Un
  grupo requiere una decisión y evidencia específicas. Para uno nuevo se
  acredita el código exacto y se crea junto con el expediente. Para uno
  existente se acredita el ID, el código y su destino en la sucursal del
  expediente. Debe estar sin asignar, porque el esquema admite un solo caso
  por grupo y deduce de él la sucursal. Un grupo existente conserva sus datos
  y su versión.
- 7F conserva la importación por expediente de 7D para actuaciones con
  asociación y autoría acreditadas. El resto se conserva en la cola cifrada y
  sigue el procedimiento de revisión de 7E. La pertenencia a un grupo o a un
  expediente con varios demandados no permite inferir el destinatario individual
  de una actuación.

## Bloqueos y decisiones pendientes

Cada unidad queda en revisión si faltan integrantes, identidades o bases
individuales, si hay duplicados o contradicciones, o si la asociación, la
sucursal o la generación no coinciden con la acreditación. Un saldo global
sin atribución individual acreditada no habilita la unidad. También se
bloquean los grupos sin decisión, con código disputado, con destino
inconsistente o ya asignado a cualquier expediente.

Queda pendiente aprobar, antes de cualquier operación con datos reales, la
autoridad y las fuentes admitidas para acreditar identidades, montos y
creación o vínculo de grupos históricos. También queda pendiente el
tratamiento operativo de saldos cuya atribución individual se desconoce,
la representación persistente de la responsabilidad solidaria y el vínculo
individual de actuaciones cuando exista evidencia histórica.

## Propuesta SQL y recuperación

017 agrega acreditaciones de expediente e integrante, procedencia de las
unidades importadas y una huella por demandado en el registro de H2B. El
escritor lee las acreditaciones y conserva las huellas al escribir. La
previsualización anterior debe regenerarse por el cambio de versión de la
regla. Los recibos previos y los expedientes con un solo demandado conservan
la vía de 7B. La transacción revalida con los cercos de 7B y con bloqueos
de acreditaciones, demandados y grupos. La contención puede devolver un
conflicto reintentable. La inserción judicial, la cola, el registro y la
auditoría se confirman juntos.

En la propuesta 017, `origen` conserva la huella de 7B
`SHA256(archivo + ":case:" + hoja + ":" + fila)`. Para `lista` se calcula
SHA-256 sobre el origen, `:parties:`, la hoja y fila de la evidencia,
un carácter NUL y los nombres confirmados por H2A en su orden original,
separados por NUL. Ambas huellas usan UTF-8 y posiciones de Excel desde 1.
La evidencia individual se carga por orden en `integrante_acreditado`.
Las acreditaciones de expedientes e integrantes y sus digests se preparan
fuera de la solicitud HTTP y se leen bajo la generación vigente.

Para validar, ejecutar `HistoricalDecisionRegistryPostgresTests` con
`FFDL_IMPORTACIONES7A_TEST`, `FFDL_IMPORTACIONES7B_TEST`,
`FFDL_IMPORTACIONES7E_TEST` y `FFDL_IMPORTACIONES7F_TEST` en `true`. La
prueba levanta su propio contenedor, instala las propuestas allí y utiliza
un libro sintético. La recuperación del laboratorio consiste en descartar
el contenedor y repetir la prueba sobre una instancia nueva.

## Resultado del laboratorio

Se importaron tres expedientes sintéticos con seis demandados y saldos
individuales distintos dentro de cada expediente. Uno quedó sin grupo,
otro vinculó un grupo existente y otro creó un grupo. Se importó una
actuación acreditada y se conservaron cuatro pendientes. Se comprobaron
el reintento, la ejecución concurrente, la reversión por fallos de
inserción y auditoría, y la conservación de los registros preexistentes.

La selección histórica registró 201 pruebas aprobadas y tres omitidas por
sus condiciones de ejecución. La regresión 7B–7E sin la propuesta 017
también pasó. La suite general registró 885 pruebas, con los mismos nueve
fallos y 18 errores que la copia con el motor anterior a 7F, y 34 omitidas.
