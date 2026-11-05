# Integración frontend-backend — Bloque 1

Implementación del 05/11/2026. Alcance autorizado: navegación sin simulación
operativa. **Pendiente de validación manual del usuario. No se inicia el bloque 2.**

## Resultado

Las pantallas pendientes muestran «Funcionalidad en integración», conservan sus
URL y no cargan registros ni formularios antiguos. No consultan entidades HTTP,
no inicializan MockStore y no usan los IDs de ruta o consulta para construir
enlaces hacia registros reales.

45 patrones de ruta quedan aislados:

| Módulos | Rutas relativas |
| --- | --- |
| actuaciones, documentos, grupos, usuarios, roles, sucursales, oficiales, estados, tipos-juicio, tipos-garantia | listado, nuevo, :id, :id/editar (40 patrones) |
| demandados | listado y nuevo (2 patrones) |
| auditoria | listado y :id (2 patrones) |
| panel-control | ruta principal (1 patrón) |

El menú lleva a demandados, actuaciones y documentos mediante la selección de
un expediente real en /casos. La sección «Desde expedientes» explica ese paso;
no se fabrica un ID ni se hereda un casoId de una pantalla pendiente. Grupos y
administración conservan enlaces a sus URL, identificados como en integración.

El panel no muestra cantidades, estadísticas, distribuciones ni fechas. Explica
que los indicadores están pendientes y ofrece seleccionar expediente, abrir el
resumen y, solo con permiso, registrar expediente.

El aviso global que afirmaba que otros módulos usaban datos ficticios se retira:
las capacidades pendientes se explican ahora en su propia pantalla. Se conserva
el enfoque de h1 tras navegar, la navegación accesible y la identidad visual.

## Funcionalidades conservadas

- Login, JWT, cierre/expiración de sesión y destinos permitidos de 3B.
- /dashboard y /casos: resumen y listado reales.
- /casos/nuevo: registro completo existente.
- /casos/:id y /casos/registrados/:id: fichas reales.
- Editores de caso y demandado, rutas canónicas y compatibles de 3F.
- /demandados/:id: ficha individual real, sin sustituirla por el aviso.
- Creación/edición integrada de actuaciones y cronologías de 3G.
- Consulta de metadatos documentales desde las fichas.
- Guards y matriz de permisos existentes, sin ampliaciones.

Las URL generales de actuaciones no se conectan todavía al backend. Abrir
/actuaciones/:id o /actuaciones/:id/editar muestra el aviso; para gestionar una
actuación real se usa la ficha y su editor 3G existente.

Los componentes EntityList, EntityForm, EntityDetail, ControlPanel, AuditList,
AuditDetail, DataTable, RecordDetails, Timeline y los mocks se conservan. Las
rutas operativas ya no cargan sus vistas simuladas. Las pruebas del prototipo
siguen ejecutándose; no se eliminaron archivos ni se migraron sus CRUD.

## Archivos afectados

Rutas relativas a frontend/.

Nuevos:

- src/app/features/auxiliary/integration-page.ts y .scss: presentación compartida
  sin entidades, IDs ni HTTP; obtiene únicamente el título estático de la ruta.
- src/app/features/auxiliary/integration.routes.ts: conserva patrones de URL
  dentro de los guards originales y carga la presentación de integración.
- src/app/features/auxiliary/integration-routes.spec.ts: 60 pruebas nuevas.
- INTEGRACION-BLOQUE-1.md: este informe.
- docs/integracion-bloque1-visual/: scripts locales, capturas y review.json.

Modificados:

- src/app/app.routes.ts: destino temporal de /panel-control.
- src/app/app.ts y .html: retiro del aviso obsoleto y su estado de URL; se conserva
  sesión, shell y enfoque del encabezado.
- src/app/app.spec.ts: una expectativa del detalle documental antiguo pasa a
  exigir el aviso temporal; se mantienen las pruebas existentes.
- src/app/components/sidebar/sidebar.ts y .scss: accesos reales por expediente,
  etiquetas de módulos pendientes y texto de ayuda.
- Rutas de actuaciones, documentos, grupos, usuarios, roles, sucursales,
  oficiales, estados, tipos-juicio y tipos-garantia: carga del aviso compartido.
- src/app/features/auditoria/auditoria.routes.ts: listado y detalle pendientes.
- src/app/features/demandados/demandados.routes.ts: solo listado y nuevo;
  detalle y edición reales permanecen intactos.

No se modifican permissions.ts, servicios HTTP, contratos, formularios de
negocio, reglas financieras ni los componentes antiguos conservados.

## Pruebas y compilaciones ejecutadas

| Verificación | Resultado final |
| --- | --- |
| pnpm test --watch=false | 424 aprobadas en 18 archivos: 364 existentes y 60 nuevas |
| pnpm exec tsc -p tsconfig.app.json --noEmit | Sin errores |
| pnpm exec tsc -p tsconfig.spec.json --noEmit | Sin errores |
| pnpm build | Producción correcta, sin advertencias de presupuesto |
| pnpm build --configuration development | Desarrollo correcto |
| git diff --check | Sin errores de espacios |
| Git: backend/, database/, package.json y pnpm-lock.yaml | Sin modificaciones |

Se usó VITEST_MAX_WORKERS=1 y NG_BUILD_MAX_WORKERS=2 para limitar recursos, sin
cambiar configuración ni dependencias. La primera ejecución aprobó 423 pruebas;
la final incluye la prueba adicional de visibilidad del menú por rol. No hubo
pruebas fallidas de aplicación durante la implementación.

La suite conserva la regresión 3A–3G. Las pruebas nuevas comprueban:

- Los 45 patrones mediante URL directa, con IDs y query params deliberados.
- Ningún formulario, tabla, indicador ficticio ni petición de dominio en avisos.
- Un proveedor de prueba de MockStore que falla si una ruta intenta inicializarlo.
- Matriz de los siete roles, creación/edición, Admin y lectores globales.
- Operativo sin sucursal y retorno al login sin cargar vistas antiguas.
- Enlaces del menú y panel; ausencia de enlaces hacia registros concretos.
- Cambio de título entre destinos y consulta HTTP real al pasar a expedientes.
- Conservación de fichas, edición, autenticación y operaciones reales mediante
  las pruebas anteriores.

No se ejecutó Maven en este bloque exclusivamente de navegación. Las 339
pruebas backend son referencia de la verificación anterior, no una ejecución
nueva. No se leyó ni escribió una base de datos durante este bloque.

## Revisión visual y accesibilidad

Evidencia: [docs/integracion-bloque1-visual/](docs/integracion-bloque1-visual/).

Chrome revisó 16 estados con respuestas API interceptadas, sin contactar Spring
Boot: panel a 1440, 768 y 390 px; altas/detalles/edición pendientes; usuarios y
auditoría; navegación del menú a resumen, ficha y cronología reales; perfiles
Asistente y Gerencia general; destino no autorizado tras login y foco de teclado.

Resultados registrados en review.json:

- Axe 4.10.3: cero infracciones y cero comprobaciones incompletas.
- Sin desbordamiento horizontal ni IDs duplicados en los estados revisados.
- Inter y logotipo locales conservados, con carga y geometría registradas.
- Foco por teclado visible en los enlaces de la tarjeta.
- Cero escrituras de dominio. El login también usa una respuesta interceptada.
- Las pantallas pendientes no consultan datos de casos, demandados o actuaciones.

Las capturas de fichas/resumen utilizan fixtures HTTP exclusivamente del script
de revisión; no son datos de producción ni mocks incorporados a las pantallas.
No se afirma una certificación completa WCAG ni una revisión con lector de pantalla.

Reproducción desde la raíz del repositorio: servir la compilación con
docs/integracion-bloque1-visual/server.cjs, Chrome local con CDP en 9231 y ejecutar
node frontend/docs/integracion-bloque1-visual/review.cjs. El script usa el Axe ya
disponible en .angular/review-3b/axe.min.js; no instala dependencias. El servidor
solo escucha en 127.0.0.1:4303.

El script visual se ajustó para respetar el comportamiento existente de 3B:
después de recargar e iniciar sesión, un returnUrl no permitido vuelve al resumen
autorizado. No se cambió la política de sesión ni se esperó que esa situación
equivaliera a navegar autenticado hacia una ruta prohibida.

## Límites y validación pendiente

- Los módulos pendientes dejan temporalmente de ofrecer sus demostraciones.
  Sus URL permanecen disponibles con el aviso y los permisos originales.
- Seleccionar expediente requiere una decisión del usuario; los enlaces del
  menú no eligen ni deducen un expediente por un ID previo.
- Los indicadores, CRUD generales y almacenamiento documental no se integran
  en este bloque. No se implementa el bloque 2.
- La navegación móvil conserva la estructura desplegada existente; no se
  introduce un rediseño del menú.
- Falta la validación manual del usuario en su entorno y con sus cuentas.

Revisar manualmente menú, URL directa de actuaciones/documentos/usuarios,
permisos de lectores/operativos, acceso a una ficha real y edición de actuaciones
desde esa ficha. Aprobar o solicitar ajustes antes de continuar.

Se preservaron los cambios locales previos. No hubo modificaciones de backend,
PostgreSQL, migraciones, infraestructura, secretos o dependencias; tampoco
eliminación de archivos/datos, commits, push ni despliegues. backend/.gitignore
se inspeccionó y permaneció intacto.
