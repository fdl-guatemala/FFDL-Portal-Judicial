# Actuaciones: presentación y accesibilidad de formularios

Entrega del 16 de noviembre de 2026. Se preservó todo el trabajo local existente.

## Referencia y reutilización

Se consultaron el contexto y render del [marco 26:242 · Registrar actuación](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/?node-id=26-242). Se conserva la estructura institucional: formulario, ayuda, expediente/fecha, alcance, descripción y acciones. Se mantienen Inter, azul institucional, blanco y selección de alcance con fondo amarillo discreto.

Se reutiliza el único `ActuacionEditor` existente, empleado por `ActuacionPage` en `/actuaciones/nuevo` y `/actuaciones/:id/editar`, y por `CaseDetail` en sus contextos de expediente y demandado. No se crearon editores nuevos ni se modificaron las fichas. También se conservan `PageHeader`, `FormField`, `ConfirmDialog`, `Loading`, `Message` y el mixin compartido de botones.

## Cambios

- Campos y botones de 44 px, espaciado uniforme, etiquetas legibles, bordes definidos y estados hover/foco.
- Columnas adaptables según el ancho disponible: expediente y fecha se apilan cuando el editor queda estrecho; ayuda y formulario se reorganizan sin ocultar contenido.
- Los radios mantienen el alcance inicial y su comportamiento. Mejoran tamaño, área pulsable y contraste; el borde de selección `#b08010` tiene contraste calculado 3.25:1 sobre `#fff5d7`.
- Descripción con altura mínima de 160 px, padding e interlineado cómodos. Se conserva `resize: both`, limitado por el ancho del contenedor para evitar desbordamiento de página. No se agregan límites de caracteres.
- Los errores de fecha y descripción usan mensajes específicos para los errores `required` y `calendar` ya existentes, sin cambiar los validadores ni cuándo se muestran. Conservan `aria-invalid` y `aria-describedby`, con texto, color accesible e indicación visual adicional.
- El selector individual se asocia mediante `aria-describedby` al aviso existente cuando hay un error. No se agrega un nuevo validador ni se cambia el requisito funcional de seleccionar demandado.
- El textarea declara `aria-required` según el `Field.required` existente. Esta mejora semántica no cambia la validación ni los requisitos de otros formularios.
- El formulario anuncia `aria-busy` durante guardado o consulta de datos actuales. Se conservan deshabilitados, indicador «Guardando…» y prevención de solicitudes duplicadas.
- Confirmaciones con título, texto, botones y foco más claros. El diálogo admite scroll vertical dentro del viewport; Escape, Cancelar y Confirmar mantienen los eventos originales.
- Transiciones de 120 ms en controles y botones. `prefers-reduced-motion` las desactiva. No se añadieron animaciones de entrada ni dependencias.

## Estilos compartidos y alcance

Los campos usan una clase opt-in `actuation-field` y las confirmaciones `actuation-confirm`. Sus estilos pertenecen a `FormField` y `ConfirmDialog`, respectivamente; los demás usos conservan su apariencia. Se evita repetir los estilos internos de campo mediante `::ng-deep` en el editor.

Los documentos permanecen pendientes: se conserva el aviso real y no se incorpora la carga de archivos que aparece en el prototipo. Se conserva «General» como alcance del expediente, las asociaciones fijas en edición, la advertencia de edición general desde una ficha individual y la información real de autor/versión.

No se identificó una referencia móvil específica; la adaptación se deriva del marco de escritorio. No se cambió el orden funcional de campos ni acciones.

## Archivos de esta entrega

- `frontend/src/app/features/actuaciones/actuacion-editor.html`: clases de presentación, mensajes y asociaciones accesibles.
- `frontend/src/app/features/actuaciones/actuacion-editor.scss`: presentación común de los dos modos del editor.
- `frontend/src/app/features/actuaciones/actuacion-page.scss`: distribución de formulario/ayuda y selector de expediente.
- `frontend/src/app/features/actuaciones/actuacion-editor.spec.ts`: dos pruebas adicionales de accesibilidad y conservación del alcance inicial.
- `frontend/src/app/components/form-field/form-field.ts`: referencia al SCSS opt-in y atributo accesible del textarea. Se conserva la API de mensajes que ya existía.
- `frontend/src/app/components/form-field/form-field.scss`: nuevo estilo exclusivo para campos con `actuation-field`.
- `frontend/src/app/components/confirm-dialog/confirm-dialog.scss`: extensión exclusiva para `actuation-confirm`.
- Este informe.

No se modificaron `actuacion-editor.ts`, `actuacion-page.ts`, `actuacion-form.ts`, servicios, endpoints, permisos, guards, concurrencia, auditoría, esquema, historial almacenado, listado ni secretos.

## Pruebas y compilación

- `pnpm test --watch=false --include=src/app/features/actuaciones/*.spec.ts`: **158 aprobadas**, cuatro archivos. Incluye creación general/individual, edición con asociaciones y versión originales, validación, cancelación, confirmación, doble envío, 409, borradores, resultado incierto y cambios de contexto.
- `pnpm test --watch=false`: **721 aprobadas y 1 fallo previo** en `login.spec.ts:276`. Esa prueba espera un enlace `/roles` que no existe en el menú local actual. No se alteró ese módulo ni su prueba.
- `pnpm build`: **correcto**, sin advertencias nuevas en editor, página, campos o confirmaciones. Permanecen las advertencias previas en Listado de Actuaciones (4.66 kB), Usuarios y Detalle de caso. No se modificaron presupuestos.
- El primer ensamblado de estilos detectó tamaño excesivo en el editor; se resolvió ubicando los estilos opt-in en el componente propietario de los campos, sin eliminar estados ni aumentar límites.
- Revisión del diff y whitespace sin errores. Se mantienen los cambios locales anteriores de los archivos compartidos y de pruebas.

## Revisión en navegador

Chrome headless sobre la aplicación compilada, con servidor temporal y respuestas controladas exclusivamente locales. Los POST/PUT de comprobación se procesaron en memoria: no se usó el backend real ni se escribieron datos existentes.

- Creación y edición en 1440×930, 1366×768, 1024×768, 768×1024, 390×844 y 320×568. Sin desbordamiento horizontal de página ni controles fuera del formulario. Se inspeccionaron capturas de escritorio, móvil y confirmación.
- General/Individual, demandado obligatorio, fecha/descripción vacías, mensajes específicos y sus IDs accesibles comprobados. Las alturas finales de expediente y fecha son 44 px y el textarea conserva redimensionamiento.
- Diálogos dentro del viewport, navegación Tab, foco visible, Escape y cancelación del guardado comprobados.
- Cancelar con cambios abre el descarte existente; rechazarlo conserva el borrador.
- Durante el envío, `aria-busy=true`, formulario y guardado bloqueados y un único POST pese al segundo intento. El guardado confirmado vuelve a consultar los datos actuales.
- 409: borrador conservado, guardado bloqueado y consulta de versión actual sin sustituir el borrador. Rechazar el descarte conserva los datos; aceptarlo carga la instantánea mediante el mecanismo existente.
- Resultado incierto: aviso visible, borrador conservado y cero POST adicionales al intentar guardar de nuevo.
- El mismo editor integrado se comprobó en expediente y ficha individual, sin modificar esas pantallas. Tras guardar, ambos cerraron el editor y mostraron el registro nuevo y «Actuación guardada e historial actualizado».
- Movimiento reducido: transiciones calculadas de `0s` en botón y textarea.
- AXE 4.10.3, reglas WCAG 2 y 2.1 A/AA: sin infracciones detectadas en los escenarios auditados. Dejó para revisión manual el contraste del textarea y contenido detrás del diálogo por solapamiento/visibilidad durante el análisis. Se inspeccionaron las capturas y los colores: texto del campo `#172b47` sobre blanco, contraste 14.26:1; mensajes `#8c2020` sobre `#fff5f5`, 8.38:1. No se presenta esta prueba automática como certificación completa de accesibilidad.

## Pendientes y riesgos

Queda pendiente comprobar con una sesión y backend de desarrollo autorizados, dispositivos móviles físicos y lector de pantalla real. El alcance incluye estilos compartidos opt-in y una mejora semántica de textarea; la suite completa no detectó regresiones nuevas en los otros usos.

Se recomienda revisión visual de esta entrega. No se iniciaron mejoras de fichas, no se cambiaron dependencias y no se realizaron commits, push, despliegues ni migraciones.
