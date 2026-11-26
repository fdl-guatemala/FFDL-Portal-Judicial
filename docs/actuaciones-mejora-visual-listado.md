# Actuaciones judiciales: mejora visual del listado

Entrega del 16 de noviembre de 2026. Alcance: presentación de `/actuaciones`. Se conservaron todos los cambios locales anteriores.

## Referencia y componentes

Se consultó directamente el contexto y render del [marco 24:212 · 08 Registro de actuaciones](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=24-212), junto con `case-summary.scss` y `expedientes-table.ts` como referencias técnicas de Resumen.

Se reutilizan sin modificar `PageHeader`, `SearchBar`, `Pagination`, `Loading`, `Message` y el mixin compartido de botones. Se mantienen Inter, el logo y el marco de navegación existente. No se copian identidades ni datos ilustrativos de Figma.

## Cambios de presentación

- Se conservan encabezado, filtros, historial, paginación y nota de alcance.
- El panel de filtros utiliza espacios uniformes y columnas que responden al ancho real del contenido, incluyendo el espacio ocupado por el menú lateral. Las columnas ya no acumulan mínimos fijos que puedan desbordar el panel.
- Por debajo de 1050 px de contenido se reorganizan los filtros principales en tres columnas; por debajo de 650 px pasan a dos, con búsqueda a todo el ancho; por debajo de 420 px se apilan. Los filtros avanzados también se reorganizan. No se oculta contenido con `overflow: hidden`.
- Los controles mantienen alturas de 41–42 px. Los campos locales reciben hover de borde y foco visible; se conserva el buscador compartido y su foco existente. Más filtros y Limpiar mantienen sus acciones y etiquetas.
- Se mejora el hover de Registrar actuación y se conservan altura, padding, contraste, foco y estado deshabilitado del sistema de botones.
- La tabla distribuye mejor el ancho entre descripción, expediente, alcance y acciones. Conserva su scroll horizontal interno, sin desbordamiento de página.
- Las descripciones conservan íntegros el contenido y los saltos de línea, con mayor interlineado. Las filas conservan una altura base y crecen cuando lo necesitan para no truncar textos.
- Se mantienen las fechas visibles `dd/mm/aaaa` y el atributo ISO de `time`, sin transformaciones de zona horaria.
- General e Individual mantienen texto, clasificación y relaciones. Los distintivos tienen padding uniforme, bordes redondeados y colores discretos. Se evita partir «Individual» en dos líneas. Contraste calculado: 6.02:1 para General y 6.34:1 para Individual.
- Se mantiene el hover de filas `#edf3fa` de 120 ms y se añaden transiciones locales de 120 ms en botones y 150 ms en campos. `prefers-reduced-motion` las desactiva.
- Los estados existentes de carga, error y vacío conservan sus condiciones. Se refinan únicamente espaciado, bordes y colores; los errores HTTP continúan separados de los resultados vacíos.

## Navegación y diferencias con el prototipo

El listado ya tenía un enlace al expediente ampliado sobre la fila mediante un pseudo-elemento. Se conserva esa navegación; no se introduce un nuevo manejador de clic ni un enlace envolvente. Ver actuación y Editar conservan sus enlaces Angular Router independientes y su prioridad visual sobre dicho enlace. Se comprobó que ambos reciben el clic correcto.

Se preservan filtros avanzados, limpieza, orden, paginación y parámetros de retorno aunque no estén representados del mismo modo en Figma. Se conserva «General» como alcance del expediente, sin sustituirlo por «Grupal». No se inventan nombres de autores: permanece la presentación de ID o «No disponible».

No se identificó un marco móvil específico en esta revisión. La adaptación deriva del marco de escritorio, mantiene todos los filtros y permite acceder a las acciones mediante desplazamiento interno.

## Archivos de esta entrega

1. `frontend/src/app/features/actuaciones/actuaciones-list.scss`: estilos locales.
2. `frontend/src/app/features/actuaciones/actuaciones-lectura.spec.ts`: prueba adicional de descripciones extensas, saltos de línea, identificadores largos y conservación de enlaces/fecha.
3. Este informe.

No se modificaron la plantilla ni la clase del listado, consultas, servicios, rutas, permisos, formularios, creación, edición, eliminación, auditoría, backend o base de datos. Se respetan los cambios locales previos de `actuacion-editor.spec.ts`, sin modificarlos en esta entrega.

## Pruebas y compilación

- `pnpm test --watch=false --include=src/app/features/actuaciones/*.spec.ts`: **156 pruebas aprobadas**, cuatro archivos. Incluye listado, detalle, filtros, fechas inclusivas, orden, paginación, permisos por rol/sucursal, errores HTTP, relaciones y pruebas existentes de creación/edición.
- La primera ejecución detectó un selector incorrecto en la prueba nueva: seleccionaba la descripción del encabezado en vez de `td.description`. Se corrigió y se repitió la suite con el resultado anterior. No fue un fallo funcional del producto.
- `pnpm test --watch=false`: **719 aprobadas y 1 fallo previo** en `login.spec.ts:276`, donde se espera un enlace `/roles` que no existe en el menú local actual. Se conserva ese módulo sin cambios.
- `pnpm build`: **correcto**. El SCSS del listado genera 5.13 kB frente al umbral orientativo de 4 kB; antes de esta entrega ya advertía 4.14 kB. La advertencia aumenta y no bloquea la compilación. No se alteraron los presupuestos. Persisten advertencias de estilos en Usuarios y Detalle de caso, ajenos al alcance.
- Revisión del diff y comprobación de whitespace sin errores; no se modificaron otros módulos.

## Comprobación en navegador

Se usó Chrome headless sobre la aplicación compilada con respuestas locales aisladas de prueba, sin datos ni sesiones reales y sin incorporar datos simulados al producto.

- Ocho tamaños: 1920×1080, 1440×930, 1366×768, 1280×720, 1024×768, 768×1024, 390×844 y 320×568. No se detectó desbordamiento horizontal de página ni controles fuera del panel, también con filtros avanzados abiertos.
- Se inspeccionaron capturas de escritorio y móvil con textos extensos e identificadores largos; se repitió la inspección final con textos de longitud habitual.
- Búsqueda, alcance general/individual, expediente, demandado, Desde, Hasta, rango inválido, orden ascendente, siguiente página, tamaño y limpieza comprobados. Los cambios de filtros realizaron **cero consultas HTTP adicionales**.
- Se comprobó navegación real al detalle mediante Ver actuación contra las respuestas locales y se verificó el destino y la recepción del clic de Editar sin abrir ni alterar su formulario.
- Se comprobaron Auditoría y Gerente de sucursal sin Crear/Editar, y Asistente con esas acciones según el contexto autorizado de prueba. Esto no sustituye una validación de seguridad contra Spring Boot.
- Foco visible mediante Tab y transiciones calculadas de `0s` en movimiento reducido.
- Carga, ausencia real de actuaciones, filtros sin coincidencias y error comprobados. Un error HTTP presenta alerta sin tabla ni falso resultado vacío.
- AXE 4.10.3, reglas WCAG 2 y 2.1 A/AA sobre `main`: sin infracciones detectadas. AXE dejó para revisión manual el símbolo decorativo «−» de Más filtros por contener solo caracteres no textuales; conserva el azul institucional sobre blanco, contraste 15.65:1.
- No hubo solicitudes de escritura durante la validación del navegador.

## Limitaciones y siguiente paso

Queda pendiente una comprobación con una sesión real y un backend de desarrollo autorizado. Las validaciones de navegador y HTTP usaron respuestas controladas, y no se probaron escrituras sobre datos existentes. No se detectó un problema funcional nuevo que requiera alterar el comportamiento del listado.

Se recomienda revisar visualmente esta entrega y considerar por separado la advertencia de tamaño de estilos, sin ampliar el alcance a formularios ni otras pantallas. No se hicieron commits, push, despliegues, cambios de dependencias o modificaciones de secretos.
