# Panel de control: mejora visual

Entrega del 16 de noviembre de 2026. Alcance: presentación de `/panel-control`.

## Referencia y adaptaciones

- Marco oficial: [06 · Panel de control, 24:29](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=24-29).
- Se conservan Inter, azul institucional, fondo del portal, tarjetas blancas, bordes discretos y radios de 11 px.
- Se reutilizan `PageHeader`, `RouterLink`, el logo y el marco de navegación existentes. No se modifica el menú ni la cabecera compartida.
- Las cuatro tarjetas son informativas: no tienen enlaces, cursor de acción ni hover que sugiera interactividad. Comparten padding, altura mínima de 130 px y cifras destacadas con dígitos tabulares.
- `DecimalPipe` agrega separadores de miles únicamente en la presentación de los conteos; no cambia los valores calculados.
- Las barras conservan su ancho calculado respecto al máximo existente. No se presentan como porcentajes de avance. Nombre y cantidad permanecen disponibles como texto; la barra es complementaria y se oculta a lectores de pantalla.
- El azul secundario de las barras se ajusta a `#6387ad` sobre `#eaf0f7`: contraste calculado de 3.27:1. Se conserva azul `#00234b` para la primera sucursal.
- Los pendientes conservan el orden, límite de cinco registros, correlativo, descripción, estados y destino `/casos/:id`. El texto «Ver expediente» identifica la acción ya existente. No se inventan fechas relativas ni se cambia el significado de «Hecho».
- El prototipo muestra tres pendientes y datos ilustrativos. La implementación conserva hasta cinco registros reales y omite las identidades y notas de demostración.
- Se extraen el HTML y el SCSS del componente para mantener legible la presentación; el constructor HTTP y los cálculos permanecen intactos respecto al estado local recibido.

## Adaptación y movimiento

No se identificó un marco móvil específico en esta revisión. La adaptación se deriva del marco de escritorio:

- El diseño utiliza consultas al ancho del contenido, no posicionamiento absoluto.
- Hasta 900 px de contenido, los indicadores pasan a dos columnas y los paneles se apilan.
- Hasta 480 px, nombre y cantidad de sucursal ocupan la primera línea; la barra ocupa todo el ancho de la segunda. Los nombres largos se muestran completos.
- Hasta 300 px de contenido, los indicadores se organizan en una columna.
- Los pendientes admiten salto de línea, hover `#edf3fa` de 120 ms y foco visible.
- Los cambios de ancho de barra tienen transición de 150 ms, sin animación de entrada ni contadores animados. `prefers-reduced-motion` elimina ambas transiciones.
- Los avisos existentes de carga, error y ausencia de registros reciben estilos locales. No se alteran las condiciones que los muestran.

## Validación ejecutada

- Pruebas relacionadas: `pnpm test --watch=false --include=src/app/features/dashboard/control-panel.spec.ts --include=src/app/features/auxiliary/integration-routes.spec.ts`: 49 aprobadas.
- Suite completa: `pnpm test --watch=false`: 711 aprobadas, 1 fallo previo en `login.spec.ts:276`. Esa prueba espera un enlace `/roles` ausente en el menú local existente, que contiene «Usuarios y roles». Se conserva ese trabajo sin modificarlo.
- `pnpm build`: compilación correcta; advertencias de presupuesto de estilos en Usuarios, Detalle de caso y Actuaciones, fuera de esta entrega.
- Chrome headless, aplicación compilada: 1920×1080, 1440×930, 1366×768, 1024×768, 768×1024, 390×844 y 320×568. Sin desbordamiento horizontal; tarjetas de igual altura. Se inspeccionaron capturas de escritorio y móvil.
- Se comprobaron nombres de sucursal largos, correlativo largo, conteos de 12,345, ausencia de registros, carga y fallos de consulta mediante respuestas locales aisladas de prueba. No se agregaron datos de demostración a la aplicación.
- Se comprobaron destinos de enlaces, navegación Tab con foco visible, hover calculado `rgb(237, 243, 250)` y transiciones de `0s` con movimiento reducido.
- AXE 4.10.3, reglas WCAG 2 A/AA y 2.1 A/AA sobre el contenido de `main`: sin infracciones en los siete tamaños. AXE dejó para revisión manual las flechas tipográficas decorativas de los enlaces; usan el mismo azul de alto contraste que «Ver expediente», sobre fondo blanco o `#edf3fa`.
- El navegador local solicitó solamente la restauración existente `/api/auth/me` y las cinco consultas del Panel. Las pruebas HTTP verifican sus contratos con respuestas controladas; no se validó disponibilidad ni autorización contra un backend real.

## Pendiente funcional independiente

Las cinco consultas mantienen `catchError(() => of([]))`. Un error puede seguir apareciendo como cero y lista vacía, sin activar el aviso general de error. Durante la carga también permanecen los ceros y textos vacíos que ya mostraba el componente. Ambos comportamientos se conservaron deliberadamente, sin cambiar el tratamiento de datos ni errores dentro de una entrega estética.

Se recomienda una tarea separada para distinguir carga, ausencia real de datos y errores parciales, con autorización explícita antes de cambiar ese funcionamiento. También queda pendiente comprobar el Panel con una sesión real y un backend de desarrollo autorizado.

No se modificaron backend, base de datos, servicios, permisos, rutas, secretos ni dependencias del proyecto. Sin commits, push ni despliegues.
