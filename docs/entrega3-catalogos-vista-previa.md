# Entrega 3 — Catálogos y vista previa

## Funcionalidad

- Edición real de Oficiales, Tipos de juicio y Tipos de garantía, mediante las
  rutas `/:id/editar` de cada módulo, reutilizando `CatalogoEditor`.
- GET individual, identificador de solo lectura, nombre obligatorio con límites
  de 100/80/80 caracteres, confirmación con advertencia de expedientes relacionados,
  cancelación y protección de cambios sin guardar por guard y `beforeunload`.
- PUT autorizado por HTTP y servicio para Admin, Asistente y Asesor legal.
  Los lectores no escriben. Los permisos administrativos y DELETE se conservan.
- Auditoría ACTUALIZAR con usuario autenticado, ID, tabla, fecha, nombre anterior
  y nuevo en la misma transacción. Las pruebas verifican rollback real de edición
  y creación cuando falla la auditoría; no se modificó el mecanismo de creación.
- Las relaciones y versiones de los casos no se modifican al renombrar catálogos.
- No hay contrato para contar expedientes relacionados: se usa advertencia general.
- Los errores conservan el borrador. No hay reintentos automáticos de PUT; ante
  resultado incierto se bloquea otro guardado hasta consultar nuevamente.

## Contrato de concurrencia sin migración

Los GET individuales de `/api/oficiales/{id}`, `/api/tiposJuicio/{id}` y
`/api/tiposGarantia/{id}` devuelven `ETag`, calculado sobre ID y nombre. Sus PUT
requieren ese valor exacto en `If-Match`. La comprobación se hace bajo bloqueo
pesimista de fila dentro de la transacción de edición y auditoría.

- Sin precondición: HTTP 428.
- Contenido distinto al consultado: HTTP 412, sin sobrescribir.
- Nombre duplicado o conflicto de integridad/bloqueo: HTTP 409.
- Las tres pruebas de dos editores simultáneos verifican un éxito y un 412.

Compatibilidad: clientes externos que antes hacían PUT sin precondición deben
consultar primero y enviar `If-Match`. POST y cuerpos de DTO no cambian.
No se añadieron columnas ni migraciones. La etiqueta representa contenido, no una
revisión monotónica: si el nombre cambia A→B→A, la etiqueta original vuelve a ser
válida. Detectar también ese ciclo requiere una revisión persistente, por ejemplo
`@Version` con migración incremental revisada y autorizada en otra entrega.

## Recuperación de Cambiar rol

El componente y las protecciones originales seguían presentes. El botón depende
 de `vistaPrevia.disponible` devuelto por el servidor. La bandera versionada está
apagada por defecto y el perfil dev no la activa automáticamente; las opciones
locales del IDE no se transfieren con Git. No se inspeccionó ni modificó `.env`.
No se afirma haber inspeccionado la configuración privada del IDE anterior.

Se reutilizó el selector con el rótulo «Cambiar rol — Vista previa», distintivo del
rol simulado y salida a Admin. Se habilitó únicamente la consulta de los catálogos
ya conectados en la lista de rutas de vista previa; creación y edición siguen
bloqueadas. La identidad original, caducidad y sesión autenticada se conservan;
se usa el contexto temporal existente del servidor. Todos los roles simulados,
incluso Admin, permanecen en solo lectura.

Activación explícita en una terminal que ya tenga configuradas las variables de
conexión, desde la raíz:

```bash
bash backend/vista-previa-local.sh
```

El script no fue ejecutado contra la base local. No activa la herramienta en
producción ni modifica archivos de configuración reales, credenciales o esquema.
Para ejecutar desde el IDE, consultar `vista-previa-permisos.md`.

## Diseño y comprobación visual

Se consultaron directamente contexto y render de los marcos oficiales Figma
`26:89` (Catálogos judiciales) y `26:242` (formulario institucional). Se reutilizaron
el formulario actual, ConfirmDialog, Inter local, logotipo y paleta institucional.
Se revisaron las convenciones de Resumen, conservando hover `#edf3fa`, foco y
movimiento reducido en los listados.

Adaptaciones: el diseño no contiene un editor específico de estos tres catálogos
ni el selector local de permisos; se conserva el formulario y modal institucional
existente, sin campos, cantidades ni acciones ficticias del prototipo. Estados
conserva su comportamiento real de consulta. El editor reduce el ancho a una
columna y adapta las acciones en móvil. La cabecera, menú y desplazamiento de las
pestañas conservan su adaptación existente; no se rediseñó la navegación global.

Chromium verificó los tres editores a 1440, 768 y 390 px, confirmación, listado tras
 guardar, selector de escritorio/móvil y estados de carga/error/vacío: **16 capturas**,
**0 infracciones en todas las reglas predeterminadas de axe, incluidas WCAG A/AA**, **0 desbordamientos** y **0 errores JavaScript**.
Se verificaron cancelación de confirmación, protección al cancelar la salida,
selección por teclado, Escape, los siete roles y retorno a Admin.
La revisión visual utilizó respuestas HTTP interceptadas exclusivamente en el
navegador de prueba; las consultas de la aplicación son reales y los contratos,
permisos, persistencia y transacciones se comprobaron contra Testcontainers.
Capturas y resultados: `/tmp/ffdl-visual-results/` (artefactos temporales).

## Validación final

- Pruebas específicas del editor: 31 aprobadas.
- Vista previa, cabecera y guards frontend: 46 aprobadas.
- Vista previa y configuración backend: 21 aprobadas.
- `pnpm test --watch=false`: **595 aprobadas**, 28 archivos, sin fallos.
- `pnpm build`: correcto. Advertencia existente de presupuesto de estilos:
  `actuaciones-list.scss` alcanza 4,14 kB frente a 4 kB; no se modificó.
- `./mvnw verify`: **449 aprobadas**, sin fallos, errores ni omisiones;
  compilación y empaquetado correctos.
- `bash -n backend/vista-previa-local.sh`: correcto.
- `git diff --check`: correcto.

Se corrigieron fallos de preparación de nuevas pruebas: simulación sobre el proxy
transaccional, limpieza de fixtures confirmados y liberación de pools de los
nuevos contextos para no agotar las conexiones del contenedor. La primera suite
frontend también exigió actualizar las expectativas de redirección que ahora
corresponden a rutas de edición reales. No se desactivaron pruebas ni se cambiaron
sus tiempos. No reaparecieron los timeouts intermitentes de Actuaciones.

## Archivos modificados o añadidos en el alcance

- `backend/src/main/java/com/ffdl/webjudicial/catalogos/CatalogoCondicion.java`
- `backend/src/main/java/com/ffdl/webjudicial/catalogos/CatalogoIntegridadHandler.java`
- `backend/src/main/java/com/ffdl/webjudicial/config/SecurityConfig.java`
- `backend/src/main/java/com/ffdl/webjudicial/oficiales/controller/OficialController.java`
- `backend/src/main/java/com/ffdl/webjudicial/oficiales/repository/OficialRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/oficiales/service/OficialService.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposgarantia/controller/TipoGarantiaController.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposgarantia/repository/TipoGarantiaRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposgarantia/service/TipoGarantiaService.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposjuicio/controller/TipoJuicioController.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposjuicio/repository/TipoJuicioRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposjuicio/service/TipoJuicioService.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/AuthSecurityTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosAutorizacionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosHttpAutorizacionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosTransaccionTests.java`
- `backend/vista-previa-local.sh`
- `docs/entrega3-catalogos-vista-previa.md`
- `docs/vista-previa-permisos.md`
- `frontend/src/app/components/navbar/navbar.spec.ts`
- `frontend/src/app/components/navbar/navbar.ts`
- `frontend/src/app/components/sidebar/sidebar.ts`
- `frontend/src/app/core/services/preview.spec.ts`
- `frontend/src/app/core/services/session.ts`
- `frontend/src/app/features/auxiliary/integration-routes.spec.ts`
- `frontend/src/app/features/catalogos/catalogo-editor.spec.ts`
- `frontend/src/app/features/catalogos/catalogo-editor.ts`
- `frontend/src/app/features/oficiales/oficiales-page.html`
- `frontend/src/app/features/oficiales/oficiales-page.scss`
- `frontend/src/app/features/oficiales/oficiales-page.spec.ts`
- `frontend/src/app/features/oficiales/oficiales-page.ts`
- `frontend/src/app/features/oficiales/oficiales.routes.ts`
- `frontend/src/app/features/tipos-garantia/tipos-garantia-page.html`
- `frontend/src/app/features/tipos-garantia/tipos-garantia-page.scss`
- `frontend/src/app/features/tipos-garantia/tipos-garantia-page.spec.ts`
- `frontend/src/app/features/tipos-garantia/tipos-garantia-page.ts`
- `frontend/src/app/features/tipos-garantia/tipos-garantia.routes.ts`
- `frontend/src/app/features/tipos-juicio/tipos-juicio-page.html`
- `frontend/src/app/features/tipos-juicio/tipos-juicio-page.scss`
- `frontend/src/app/features/tipos-juicio/tipos-juicio-page.spec.ts`
- `frontend/src/app/features/tipos-juicio/tipos-juicio-page.ts`
- `frontend/src/app/features/tipos-juicio/tipos-juicio.routes.ts`

## Preservación y límites

Se conservaron la eliminación previa de `.env.example`, el permiso de ejecución de
`backend/mvnw`, los archivos raíz `package.json` y `pnpm-lock.yaml` sin seguimiento,
y la corrección anterior de POST junto con sus pruebas. Se integraron los cambios
de edición en esos archivos de seguridad sin reemplazar el trabajo previo.
Se verificaron hashes de los dos archivos raíz y del wrapper antes y después.

No se modificaron Estados, Documentos, Actuaciones, sus datos ni las migraciones.
No se habilitaron nuevas eliminaciones ni se ampliaron permisos administrativos.
No se realizaron commits, push, despliegues, seeds o migraciones sobre bases
existentes. Toda persistencia y limpieza de pruebas se ejecutó exclusivamente
sobre PostgreSQL temporal con Testcontainers.

Pendientes: activar explícitamente la vista previa en el entorno local elegido,
revisar en otra entrega una versión persistente si se requiere detectar A→B→A y
tratar por separado la advertencia de estilos de Actuaciones. No se inicia Entrega 4.
