# Actuaciones: diseño e interacciones

Implementación del 6 de noviembre de 2026. Se conservaron los cambios locales previos, incluidos creación, edición, seguridad y vista previa. No se modificaron backend, permisos, base de datos, autenticación ni dependencias.

## Resultado

- Encabezado con acción principal y filtros en tarjeta, coherentes con Resumen de expedientes.
- Panel «Más filtros» con expediente, demandado y orden; fechas, búsqueda y alcance permanecen visibles. El contador indica filtros secundarios activos. Limpiar sigue disponible fuera del panel. Los filtros inválidos abren el panel.
- La fila usa el enlace real del expediente con una superficie CSS extendida. Conserva semántica de tabla y enlace, Tab, Enter, menú contextual y apertura en otra pestaña. Los enlaces de consulta y edición están por encima de esa superficie y no activan el expediente.
- Botones primarios, secundarios y de advertencia en listado, detalle, formulario y confirmación. Los estilos son optativos y locales; las variantes compartidas no cambian otros consumidores.
- Se mantienen las consultas en bloque, los parámetros URL, la paginación, la protección de borradores, conflictos 409, confirmaciones y permisos efectivos.
- Se corrigió la selección visual de expediente/demandado precargados desde URL cuando las opciones llegan después de la consulta HTTP.

## Archivos de código modificados en esta tarea

Dentro de `src/app/features/actuaciones/`:

- `actuaciones-list.ts`, `actuaciones-list.html`, `actuaciones-list.scss`.
- `actuaciones-lectura.spec.ts`.
- `actuacion-detail.html`, `actuaciones-read.scss`.
- `actuacion-page.html`, `actuacion-page.scss` (archivos locales preexistentes sin seguimiento).
- `actuacion-editor.html`, `actuacion-editor.scss`.

Dentro de `src/app/components/`:

- `_action-buttons.scss` (nuevo mixin SCSS local).
- `page-header/page-header.ts` (variante optativa `actionsAside`).
- `confirm-dialog/confirm-dialog.ts` y `confirm-dialog.scss` (variantes optativas `styled` y `warning`).

Las otras modificaciones que muestra Git ya existían antes de esta tarea.

## Validación

- `pnpm build`: compilación de producción correcta, sin advertencias de presupuesto de estilos en la ejecución final.
- `pnpm test --watch=false`: se ejecutó; presentó timeouts en varios archivos, como en la revisión inicial. Además detectó un fallo de selección visual en la nueva prueba de filtros, corregido posteriormente.
- Suite completa con dos trabajadores y sin ampliar timeouts: **547/547 pruebas, 22/22 archivos**. Configuración equivalente reproducible desde `frontend`: `pnpm test --watch=false --runner-config docs/actuaciones-diseno/vitest.config.mjs`.
- Nuevas pruebas: apertura/cierre del panel sin HTTP ni cambios de URL; selección conservada; tres enlaces independientes con destinos correctos y parámetros de retorno; actualización de expectativas del listado. La matriz de roles y las pruebas existentes de concurrencia, borradores y contexto pasaron en la suite completa.
- Chrome headless con CDP: **24 capturas**, **0 infracciones axe WCAG A/AA detectadas**, sin IDs duplicados ni desbordamiento de página. Se verificaron 1440, 768 y 390 píxeles. Se revisó visualmente el resultado contra Figma y Resumen.
- Navegación física: clic en descripción hacia el expediente; clic en consultar y editar hacia destinos independientes; Enter en el enlace del expediente. También se verificó retorno con parámetros, apertura de filtros sin HTTP adicional y ausencia de escritura en cuatro roles lectores y vista previa de Admin.
- Creación/edición: guardado confirmado, conflicto 409 y borrador conservado, resultado incierto sin reenvío, carga, error y vacío.

`review.json` conserva las comprobaciones y peticiones del navegador. `review.cjs` es una herramienta de revisión aislada, basada en la herramienta local ya existente: intercepta las solicitudes API y usa datos exclusivamente de prueba, nunca una base real. No forma parte de la aplicación. Requiere la compilación servida en `127.0.0.1:4303` con fallback a `index.html`, Chrome local y el recurso axe ya disponible en `frontend/.angular/axe.min.js`; se ejecuta desde la raíz con `node frontend/docs/actuaciones-diseno/review.cjs`. No descarga ni instala dependencias.

## Capturas

- Listado: `listado-1440.png`, `listado-768.png`, `listado-390.png`, `filtros-1440.png`.
- Detalle: `detalle-1440.png`, `detalle-768.png`, `detalle-390.png`.
- Creación y edición: `crear-general-*`, `crear-individual-1440.png`, `editar-*`.
- Confirmación, guardado, conflicto, resultado incierto y estados de consulta: los demás PNG de esta carpeta.

## Adaptaciones respecto a Figma

- Marcos oficiales consultados: `24:212`, `26:242` y `1:195`, archivo `elduU9d8AJ2YnjV0eVsBrA`.
- Se utiliza «General», no «Grupal»: el alcance de una actuación no representa el tipo de crédito.
- Se agregan acciones explícitas de consulta/edición, filtros secundarios, paginación y manejo de errores/borradores que necesita la aplicación real.
- No se habilitan adjuntos ni se copian autores o identidades del prototipo. Se conserva el ID de autor disponible en el contrato actual sin consultas individuales adicionales.
- El detalle adapta tarjetas, tipografía, colores e insignias del diseño; `1:195` es una ficha de demandado con cronología, no una ficha dedicada de actuación. No se modificó esa ficha de demandado ni el historial compartido.
- No se encontró un marco móvil específico entre las referencias solicitadas. Se apilan filtros y formularios y se mantiene la tabla completa con desplazamiento horizontal accesible.
- Se conserva la navegación lateral existente, incluida su distribución móvil, fuera del alcance de esta tarea.

## Pendientes y límites

La subida y asociación de documentos continúa pendiente por alcance explícito. Las capturas validan presentación y comportamiento con transporte aislado; no sustituyen una validación de datos reales contra Spring Boot. La aprobación visual final corresponde al usuario. No se hicieron commits, push, migraciones ni despliegues.
