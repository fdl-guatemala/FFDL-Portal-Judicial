# Actuaciones — Entrega 1: creación y edición general

Estado: implementación limitada a Entrega 1; pendiente de revisión visual y validación
manual del usuario. No se inicia Entrega 2 ni la asociación de documentos.

## Implementación y revisión inicial

Se revisaron Git (incluidos archivos sin seguimiento), ambos AGENTS.md, rutas,
componentes, pruebas, contratos locales de Spring Boot y la corrección de permisos
con la herramienta Cambiar rol. Se conservaron todas las modificaciones anteriores.
La matriz local coincide con la aprobada: Admin escribe globalmente; Asistente y
Asesor legal crean y modifican en su sucursal; los demás roles solo consultan según
su alcance. La vista previa sigue siendo de lectura para todos, incluido Admin.

Las rutas diferidas /actuaciones/nuevo y /actuaciones/:id/editar cargan ActuacionPage
en lugar del aviso de integración. El contenedor prepara datos reales para el mismo
ActuacionEditor de las fichas, sin duplicar su formulario ni lógica de escritura.
El listado ofrece Registrar actuación y el detalle ofrece Editar actuación solo
a los usuarios con permiso de escritura. Los parámetros de consulta se conservan
en el retorno al listado y en el detalle posterior al guardado.

Creación: consulta expedientes autorizados, verifica el expediente seleccionado y
carga sus demandados. Un cambio de expediente consulta canLeave del editor antes de
descartar el borrador. General siempre envía demandadoId null; Individual exige un
demandado válido del expediente. La fecha y descripción son obligatorias. Se confirma
antes del POST y se bloquean solicitudes duplicadas.

Edición: ActuacionesConsulta obtiene la actuación y verifica su expediente y su
demandado. Esa instantánea verificada inicializa el editor sin un segundo GET de
carga que pudiera sustituir silenciosamente la versión original. Solo fecha y
descripción son editables. El PUT conserva casoId, demandadoId y versión original;
usuarioId no se envía y el backend conserva el autor original.

El editor mantiene manejo de 409, borrador, consulta explícita de versión actual,
confirmación para descartar, bloqueo de reenvío ante resultado incierto, beforeunload
y protección de navegación. La revisión de historial se presenta en la misma página
para no perder el borrador ni interpretar coincidencias como prueba de un POST incierto.
Se cancelan lecturas y escrituras del contexto anterior al cambiar de usuario/contexto.

Después de una respuesta válida de guardado se consulta de nuevo el detalle y sus
relaciones. Si esa consulta falla, se informa que el guardado ya fue confirmado y
se ofrece reintentar exclusivamente la lectura; no se reenvía la escritura.

## Componentes y servicios reutilizados

- ActuacionEditor y actuacionForm, con una presentación de página opcional. La
  presentación inline de las fichas conserva su comportamiento.
- ActuacionesConsulta, ActuacionesApi, CasosConsultaApi y FichaApi.
- Session, authGuard, permissionGuard y pendingEditGuard.
- PageHeader, FormField, ConfirmDialog, Loading y Message.
- Logotipo local oficial y fuente Inter local. No hay URLs temporales de Figma en producción.

No se agrega MockStore ni datos ficticios al flujo productivo, ni dependencias nuevas.
No se modifica autenticación, backend, contratos, permisos, auditoría o esquema en esta entrega.

## Contratos HTTP utilizados

| Método y ruta | Uso |
| --- | --- |
| GET /api/auth/me | Recuperación de sesión y contexto efectivo antes de los guards |
| GET /api/casos | Opciones reales de expedientes autorizados |
| GET /api/casos/{id} | Verificación actual del expediente |
| GET /api/demandados?casoId={id} | Selección de demandados del expediente |
| GET /api/demandados/{id} | Verificación de la asociación individual en edición/detalle |
| GET /api/actuaciones/{id} | Carga original, consulta de conflictos y lectura tras guardar |
| GET /api/actuaciones?casoId={id} | Revisión explícita del historial conservando el borrador |
| POST /api/actuaciones | casoId, demandadoId, fecha, descripcion |
| PUT /api/actuaciones/{id} | Los mismos campos y version original |

La sesión usa cookies HTTP y CSRF existentes. No se introduce JWT ni se pide usuarioId.
Los servicios Spring existentes validan sucursal, relaciones, autor, bloqueos,
versión y auditoría transaccional. Los DELETE de expedientes permanecen denegados.

## Figma y adaptaciones

Se consultaron directamente get_design_context y sus renders de los marcos del archivo
oficial elduU9d8AJ2YnjV0eVsBrA:

- 24:212, listado de actuaciones: acceso Registrar actuación y lenguaje visual.
- 26:242, formulario: encabezado, tarjeta de gestión, campos, opciones de alcance,
  ayuda lateral, colores institucionales, tipografía y acciones.
- 1:195, ficha individual y cronología: conservación del editor e historial existentes.

Adaptaciones deliberadas:

- General sustituye Grupal: el alcance no depende de que el crédito sea grupal.
- La selección inicial carga primero el expediente; no aparecen controles utilizables
  hasta verificar su contexto. Se utilizan correlativos, sucursales e IDs reales,
  sin identidades, fechas, autores ni expedientes de demostración del prototipo.
- Documentos se presenta como información de funcionalidad pendiente, sin botón de
  carga, input de archivos, simulación de adjuntos ni asociación inexistente.
- La edición usa el mismo lenguaje visual con asociaciones fijas y versión original.
- Se conservan los estados reales de carga, error, vacío, conflicto, resultado incierto,
  confirmación y éxito, ausentes en el prototipo estático.
- Los controles mantienen altura mínima de 44 px y bordes con contraste reforzado.
  Las tarjetas y columnas usan grid adaptable; no posicionamiento absoluto estructural.
- Ayuda se coloca bajo el formulario en tableta y móvil; no hay marcos móviles oficiales.
  Se conserva la navegación compartida existente, incluida su distribución móvil.
- Las acciones se sitúan bajo la columna del formulario para conservar el editor compartido.
  Las diferencias anteriores del menú y cabecera respecto al prototipo no se modifican.

## Pruebas y evidencia

Pruebas específicas ejecutadas: 104 aprobadas entre contenedor, editor y navegación
de fichas. Regresión completa de frontend: 545 pruebas en 22 archivos, sin fallos.
Se utilizó la configuración en serie existente para evitar los timeouts de paralelismo
ya documentados en la fase de permisos:

```powershell
cd frontend
pnpm test --watch=false --runner-config=.angular/vitest-preview.config.mjs
pnpm build
```

La compilación de producción terminó correctamente. Las primeras regresiones
detectaron expectativas antiguas de rutas pendientes y de ausencia de acciones de
escritura en el listado; se actualizaron al alcance de esta entrega. Se corrigió una
espera de navegación en una prueba nueva para esperar al componente, además de la URL.

La suite nueva comprueba creación general/individual, asociaciones válidas e inválidas,
fecha/descripción, confirmación, duplicados, versión, 409, consulta y descarte explícito,
resultado incierto, historial, navegación/cancelación, filtros, sesión y lecturas antiguas.
Comprueba los siete roles en acceso directo/recarga con /me retrasado, tanto en sesión
normal como en vista previa, para ambas rutas. Las pruebas existentes conservan la
cobertura de conflictos, incertidumbre de PUT, beforeunload y cambios entre pestañas.

También se ejecutó mvnw.cmd verify como regresión del backend, exclusivamente con
PostgreSQL temporal de Testcontainers: **421 pruebas aprobadas, sin fallos, errores
ni omisiones, y BUILD SUCCESS**, incluido el empaquetado.

La revisión Chrome aislada intercepta todas las peticiones API: verifica presentación
y comportamiento, no persistencia en una base real. La autorización Spring y la
persistencia aislada se comprueban mediante la suite de backend.

```powershell
# Servidor estático de la compilación local, sin acceso a Spring ni PostgreSQL:
node frontend/docs/integracion-bloque1-visual/server.cjs
# En otra terminal; requiere Chrome y la herramienta axe local ya existente:
node frontend/docs/actuaciones-entrega1/review.cjs
```

La herramienta genera capturas y review.json en frontend/docs/actuaciones-entrega1/.
Incluye 1440, 768 y 390 px; creación, edición, confirmación, guardado, conflicto,
resultado incierto, carga, error y vacío. Verifica teclado, desbordamiento, IDs únicos,
logotipo local cargado y axe con reglas WCAG A/AA. Resultado final: **14 capturas,
cero infracciones detectadas, cero desbordamientos e IDs únicos**; teclado y bloqueo
de vista previa comprobados. El logotipo mide 182 × 58 px en escritorio, como en Figma.
Se inspeccionaron las capturas de creación y edición y se corrigió el margen heredado
que desalineaba la tarjeta respecto de Ayuda. La compilación final no presenta
advertencias de presupuesto de estilos. Los datos de prueba solo viven en la herramienta.

Axe conserva resultados incompletos de contraste para el textarea y el párrafo del
diálogo por detección de solapamiento; no son infracciones confirmadas. Se inspeccionó
la legibilidad en las capturas y se comprobaron los estilos efectivos: textarea
#00234B sobre blanco, 15.65:1, y párrafo #172B47 sobre blanco, 14.26:1. Los bordes de
campos #7B8DA5 sobre blanco alcanzan 3.39:1. La evidencia conserva estos resultados
incompletos y comprobaciones complementarias; no constituye una certificación integral
de accesibilidad ni sustituye la revisión manual del usuario.

Capturas representativas:

- [Creación, 1440 px](../frontend/docs/actuaciones-entrega1/crear-general-1440.png).
- [Creación, 390 px](../frontend/docs/actuaciones-entrega1/crear-general-390.png).
- [Edición, 768 px](../frontend/docs/actuaciones-entrega1/editar-768.png).
- [Edición, 390 px](../frontend/docs/actuaciones-entrega1/editar-390.png).
- [Confirmación](../frontend/docs/actuaciones-entrega1/confirmacion-1440.png).
- [Evidencia de solicitudes y accesibilidad](../frontend/docs/actuaciones-entrega1/review.json).

## Archivos de esta entrega

Nuevos, relativos a frontend/src/app/features/actuaciones/:

- actuacion-page.ts, actuacion-page.html, actuacion-page.scss.
- actuacion-page.spec.ts.

Modificados en el mismo directorio:

- actuaciones.routes.ts.
- actuacion-editor.ts, actuacion-editor.html, actuacion-editor.scss.
- actuaciones-consulta.ts (exportación del error de consulta existente).
- actuaciones-list.ts, actuaciones-list.html, actuaciones-list.scss.
- actuacion-detail.ts, actuacion-detail.html.
- actuaciones-lectura.spec.ts.

Otros: frontend/src/app/features/auxiliary/integration-routes.spec.ts,
frontend/AGENTS.md (marcos consultados), este documento y
frontend/docs/actuaciones-entrega1/ (herramienta y evidencia de revisión).
Los archivos de permisos/backend ya modificados antes de esta entrega se conservan.

## Validación manual pendiente

Utilizar la instancia local configurada y un entorno de datos de prueba autorizado
para guardar nuevas actuaciones; no modificar históricos ni asignaciones de usuarios.

1. Iniciar sesión normal como Admin, Asistente o Asesor legal. Desde Actuaciones,
   establecer filtros, entrar a Registrar actuación y seleccionar un expediente.
2. Registrar una actuación General con fecha válida y descripción. Cancelar la primera
   confirmación y comprobar que no guarda; confirmar después. Verificar confirmación,
   datos actuales y retorno al listado con los filtros conservados.
3. Repetir con Individual y un demandado del caso. Comprobar el historial de su ficha.
   Probar fecha vacía/inválida, descripción vacía y cambio de expediente con borrador.
4. Abrir el detalle, entrar a Editar actuación y recargar la URL. Verificar carga real,
   asociaciones fijas y modificación exclusiva de fecha/descripción, conservando autor.
5. En dos sesiones normales autorizadas sobre datos de prueba, abrir la misma actuación;
   guardar en una e intentar guardar en la otra. Comprobar 409, borrador conservado,
   consulta explícita actual y confirmación para descartarlo. No sobrescribir versiones.
6. Comprobar rechazo de IDs ajenos con los roles de sucursal. Los lectores mantienen
   acceso a listado/detalle pero no a estas rutas de escritura ni a sus botones.
7. En Cambiar rol, verificar que ningún rol puede crear o editar, incluido Admin.
   Probar retorno a Admin y cambio de contexto entre pestañas sin conservar datos previos.
8. Revisar 1440, 768 y 390 px, recorrido Tab/Shift+Tab, radios con teclado, confirmación,
   foco y ausencia de desbordamiento. La zona de documentos no debe permitir adjuntar.

Pendientes: validación manual del usuario, carga/asociación de documentos en una fase
posterior y cualquier funcionalidad de Entrega 2. No se ejecutan migraciones, seeds,
commits, push ni despliegues, ni se modifican secretos o datos reales en esta entrega.
