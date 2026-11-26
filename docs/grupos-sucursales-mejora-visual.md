# Grupos y Sucursales: mejora visual

Entrega del 16 de noviembre de 2026. Se modifican únicamente los SCSS locales de los dos listados, se agregan pruebas y este informe. Se preservan los cambios locales anteriores, incluidos los archivos de Sucursales todavía no registrados en Git.

## Referencias y alcance

- [Grupos de crédito, marco 26:2](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=26-2).
- [Sucursales y grupos, marco 25:285](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=25-285).
- Referencias técnicas revisadas: `case-summary.scss`, `expedientes-table.ts`, listado de Estados y componentes `Pagination`, `Loading`, `Message` y `ConfirmDialog`.
- Se mantienen Inter, azul `#00234b`, amarillo institucional del marco de navegación, blanco, fondos alternados y bordes de la aplicación.
- Se conserva la reutilización existente de `Pagination` en Grupos y de `Loading`, `Message` y `ConfirmDialog` donde ya se utilizan. No se modifican estos componentes compartidos ni se reconstruyen tablas funcionales.
- No se modifican las clases TypeScript, plantillas, servicios, rutas, permisos, consultas ni formularios de creación/edición de producción.

## Mejoras

- Grupos: buscador alineado sin padding o borde de navegación heredado en el breadcrumb, encabezado de búsqueda proporcionado al filtro, contraste de borde, hover y foco visible.
- Ambas tablas: tipografía y encabezados coherentes con Resumen, espaciado uniforme, alineación vertical centrada, códigos destacados, filas alternadas y hover/foco interno `#edf3fa` con transición de 120 ms.
- Las filas conservan una altura base homogénea y crecen cuando un texto largo lo necesita, sin truncarlo ni ocultarlo. No se agregan acciones a las filas ni cursor de enlace.
- «Ver expediente», Editar, Eliminar y acciones de cabecera conservan su funcionamiento. Los controles locales tienen altura mínima de 42 px, padding uniforme y foco visible. Eliminar conserva el rojo discreto y su confirmación original.
- Sucursales: buscador y botón Filtrar comparten una distribución que admite reducción del ancho. Las acciones de cabecera y de tabla pueden reorganizarse; se elimina el estiramiento de los botones de tabla heredado de la regla móvil para `.secondary`.
- Las tablas usan ancho controlado, saltos de línea y scroll horizontal dentro de `.table-wrap`. El resto de la página no se desborda.
- Se presentan los avisos existentes de carga, error y vacío con estilos locales. No se cambian sus condiciones ni textos.
- Transiciones de 120 ms en filas/botones y 150 ms en bordes del buscador. `prefers-reduced-motion` las elimina.

## Adaptaciones respecto a Figma

El prototipo contiene funciones y datos que no corresponden a los listados actuales. Se conservan las columnas y acciones reales: no se agregan administración de grupos, búsqueda por correlativo, filtro por sucursal, conteos de expedientes/demandados ni paneles con datos ilustrativos.

Sucursales permanece como listado independiente y conserva Correlativos, Nueva sucursal, Editar y Eliminar cuando el permiso existente los muestra. Grupos conserva únicamente enlaces a expedientes vinculados y el texto para grupos sin expediente.

Se reutiliza sin cambios la paginación integrada de Grupos, con sus tamaños 10/25/50, alineación de escritorio y distribución móvil. Sucursales no tenía paginación: continúa mostrando todos los resultados filtrados, sin introducir un cambio funcional.

No se identificó un marco móvil específico en esta revisión. La adaptación deriva de los marcos de escritorio y mantiene los controles accesibles mediante el desplazamiento interno de la tabla.

## Validación

- Pruebas de Grupos y Sucursales: `pnpm test --watch=false --include=src/app/features/grupos/*.spec.ts --include=src/app/features/sucursales/*.spec.ts`: **21 aprobadas**, cuatro archivos.
- Se verifican carga, búsqueda por código/nombre, siguiente/anterior, cambio de tamaño, grupos sin expediente, nombres largos, reintento de consulta, bloqueo sin lectura, acciones reservadas a Admin, destinos, cancelación de eliminación y tratamiento existente de conflictos del backend.
- Suite completa: `pnpm test --watch=false`: **718 aprobadas y 1 fallo previo** en `login.spec.ts:276`, por una expectativa de enlace `/roles` que no corresponde al menú local existente. Se conserva sin modificar por estar fuera del alcance.
- `pnpm build`: **correcto**, sin advertencias de presupuesto para estos dos listados. Permanecen advertencias de estilos en Usuarios, Actuaciones y Detalle de caso, fuera de esta entrega.
- Chrome headless sobre la aplicación compilada: ambos listados en 1440×930, 1366×768, 1024×768, 768×1024, 390×844 y 320×568. Sin desbordamiento horizontal de página; scroll interno cuando resulta necesario. Se inspeccionaron capturas de escritorio y móvil, incluidas las acciones tras desplazar la tabla.
- Confirmados hover `rgb(237, 243, 250)`, foco visible mediante Tab, botones de 42 px, búsqueda, paginación de Grupos, cancelación del diálogo y perfil Auditoría sin acciones de escritura. Movimiento reducido: transiciones calculadas de `0s` en filas, botones y buscadores.
- AXE 4.10.3, reglas WCAG 2 y 2.1 A/AA sobre `main`: sin infracciones detectadas en ambos listados y los seis tamaños. En Grupos a 390 y 320 px, AXE deja para revisión manual el contraste del nombre largo parcialmente fuera del área desplazable; se revisó su presentación y el acceso a las acciones mediante scroll. El texto mantiene azul institucional sobre el fondo de la fila.
- Las pruebas de navegador utilizan un servidor local temporal con respuestas controladas. No se incorporan datos simulados al producto y no hubo solicitudes de escritura durante esa comprobación. No se validó contra un backend real ni se ejecutaron operaciones sobre datos existentes.
- Revisión del diff sin cambios fuera de los dos SCSS, los dos archivos nuevos de pruebas y este informe; comprobación de whitespace sin errores.

## Pendiente funcional separado

Sucursales ya muestra simultáneamente la alerta de consulta fallida y «No hay sucursales registradas» cuando la carga inicial falla. Se comprobó ese comportamiento y se conserva intacto: corregir la condición que muestra el vacío requiere una entrega funcional independiente. Grupos conserva sus estados separados y su reintento.

Se recomienda revisar visualmente esta entrega y comprobarla con una sesión y backend de desarrollo autorizados. No se modificaron formularios, backend, base de datos, autenticación, permisos, auditoría ni dependencias. Sin commits, push ni despliegues.
