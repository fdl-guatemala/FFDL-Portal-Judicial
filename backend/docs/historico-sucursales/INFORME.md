# Sucursales necesarias para la migración histórica — propuesta DRY-RUN

Lectura del 17 de noviembre de 2026 de `Reporte de procesos judiciales.xlsm`,
localizado como única coincidencia en Descargas del usuario actual.
No se ejecutaron macros ni se modificaron datos o archivos originales.

## Sucursales detectadas

Resumen: hoja ordinal 1, encabezados en fila 1, **columna S (19), Sucursal**.
Se reconocieron 41 expedientes, correspondientes a las filas 2 a 42 inclusive.
Los registros con incidencias previas en otros campos siguen incluidos en este
conteo: reconocer una sucursal no equivale a declarar el expediente importable.

| Valor distinto observado | Expedientes | Propuesta de nombre | Código oficial | ID PostgreSQL |
|---|---:|---|---|---|
| Guatemala | 22 | Guatemala | Por confirmar | Sin asignar |
| Mazatenango | 15 | Mazatenango | Por confirmar | Sin asignar |
| Quetzaltenango | 4 | Quetzaltenango | Por confirmar | Sin asignar |
| **Total** | **41** | | | |

La propuesta conserva exactamente la denominación de origen, sin inventar códigos
oficiales, abreviaturas, equivalencias con otras agencias o IDs. Requiere aprobación
del nombre canónico y del código de cada sucursal antes de cualquier alta.

Ubicaciones de los expedientes, sin divulgar nombres o identificadores judiciales:

- Guatemala: filas 3, 4, 8, 9, 10, 11, 16, 17, 18, 19, 22, 23, 26, 28, 29,
  31, 32, 33, 34, 35, 36 y 37.
- Mazatenango: filas 5, 6, 12, 14, 15, 20, 21, 24, 25, 27, 30, 39, 40, 41 y 42.
- Quetzaltenango: filas 2, 7, 13 y 38.

## Calidad y registros pendientes

| Comprobación sobre los 41 expedientes | Resultado |
|---|---:|
| Sucursal ausente/vacía | 0 |
| Tipo de celda o valor de sucursal inválido | 0 |
| Grupos con variantes por caja, acentos o espacios | 0 |
| Valores distintos de sucursal | 3 |

Los valores son textos no vacíos dentro del límite de 100 caracteres del nombre
de sucursal. Se inspeccionaron variantes normalizando espacios, caja y acentos
solo para comparar, conservando los valores de origen y sin escribir normalizaciones.
No se encontraron distintas denominaciones que coincidan bajo esa normalización.
Sin un catálogo oficial no se puede afirmar que otros alias empresariales sean
equivalentes; en particular, no se interpreta automáticamente Guatemala como una
denominación oficial distinta (por ejemplo, una agencia central).

Además de las 41 filas reconocidas se encontraron **dos filas con alguna celda
no vacía pero sin sucursal ni identificadores suficientes de expediente**:

| Hoja | Fila | Evidencia estructural, sin valores sensibles | Revisión necesaria |
|---|---:|---|---|
| 1 | 43 | O43 numérica, P43 y R43 fórmulas; sin datos en identificadores o Demandados | Confirmar si es cálculo/plantilla y no un expediente incompleto |
| 1 | 48 | E48 texto y J48 fórmula; sin datos en identificadores o Demandados | Confirmar si es anotación/cálculo y no un expediente incompleto |

No se evaluaron esas fórmulas. Las filas 43 y 48 **no se añadieron como casos**
ni se les asignó sucursal por proximidad. Por tanto, el resultado de cero
expedientes reconocidos sin sucursal no sustituye la revisión de estas dos filas.
Las demás filas de plantilla fuera de las 41 reconocidas no aportaron datos no vacíos.

Las incidencias previas de correlativo en fila 5 y expediente con fórmula en fila 19
siguen pendientes en sus respectivos reportes. Ambas tienen sucursal conocida en
esta columna y se contaron normalmente; este análisis no corrige esas incidencias
ni las asociaciones de fichas históricas que siguen sin evidencia suficiente.

## Comparación con PostgreSQL

Consulta ejecutada en transacción **READ ONLY**, sin DML ni cambios de esquema:

```sql
BEGIN READ ONLY;
SELECT current_database(), current_user;
SELECT id, codigo, nombre FROM public.sucursales ORDER BY id;
SELECT count(*) FROM public.casos;
COMMIT;
```

Destino verificado: PostgreSQL local `webjudicial`, contenedor
`webjudicial-dev-db-1` del proyecto `webjudicial-dev`, puerto `127.0.0.1:5433`.
Resultado: **0 sucursales y 0 casos**. No hay filas existentes con las que
confirmar códigos o equivalencias, ni sucursales duplicadas en la base.
Las tres denominaciones del archivo son propuestas de catálogo, no coincidencias
ya comprobadas con IDs de la base.

El contrato actual requiere `codigo` no vacío, único y de hasta 10 caracteres, y
`nombre` no vacío de hasta 100 caracteres. Los tres nombres caben en el contrato;
los códigos oficiales no aparecen en la columna examinada y deben confirmarse.
Los IDs deberán generarse por el mecanismo de la base únicamente si se autoriza
su creación posteriormente; no asumir que serán 1, 2 o 3.

## Propuesta para revisión

[propuesta-catalogo.csv](propuesta-catalogo.csv) contiene las tres denominaciones,
sus conteos y estado `PENDIENTE_APROBACION`. Los campos de código e ID permanecen
vacíos deliberadamente. **No es un archivo listo para crear registros ni un catálogo
verificado de entrada de H1.2.**

Se requiere:

1. Aprobar las tres denominaciones o indicar sus nombres oficiales/aliases.
2. Proporcionar un código oficial distinto para cada sucursal.
3. Revisar las filas 43 y 48 para confirmar si contienen un expediente incompleto.
4. Solo tras aprobación y autorización separada, preparar el catálogo verificado
   que usará H1.2; no utilizar números propuestos ni nombres de personas para asociar fichas.

No se crearon sucursales ni se inició H2 o la importación de expedientes reales.

## Validación y archivos

Se usó un analizador temporal Java 25/POI con el lector histórico vigente para
reconocer el resumen y auditar sus celdas. No se cambió código productivo ni
configuración. Los resultados corresponden a una ejecución real del archivo,
no a datos simulados. No se ejecutó nuevamente JUnit/Maven en esta tarea de análisis.

Comparación binaria antes/después: **Excel idéntico**. SHA-256:
`58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d`.
Los informes solo incluyen denominaciones de sucursal autorizadas para esta
revisión, conteos y coordenadas; no incluyen nombres de demandados, expedientes,
procesos o importes. No se copió el libro al repositorio.

Únicos nuevos archivos de entrega: este informe y `propuesta-catalogo.csv`.
Herramienta temporal en `backend/target/legacy-review/BranchesReview.java`.
Se conservaron los cambios locales. No hubo escrituras PostgreSQL, modificaciones
al Excel, macros, cambios de frontend/importadores, commits, push o despliegues.
