# Entrega 3 — Administración segura de catálogos judiciales

## Resultado

Se reutilizaron la edición, auditoría, ETag/If-Match y bloqueo de fila existentes
para Tipos de juicio, Tipos de garantía y Oficiales. Se completaron la edición
y eliminación de Juzgados y la eliminación segura de los otros tres catálogos.
Estados queda exclusivamente de consulta, incluso para Admin.

La autenticación actual utiliza sesiones protegidas del servidor. Se conservaron
la identidad real, comprobación de usuarios activos, CSRF y vista previa de solo
lectura; no se reestructuró la autenticación ni se modificó escrituraAdministrativa().

## Permisos y contratos

| Catálogo | Consultar | Crear y editar | Eliminar |
| --- | --- | --- | --- |
| Tipos de juicio | Roles existentes de consulta | Admin, Asistente, Asesor legal | Solo Admin, sin referencias |
| Tipos de garantía | Roles existentes de consulta | Admin, Asistente, Asesor legal | Solo Admin, sin referencias |
| Oficiales | Roles existentes de consulta | Admin, Asistente, Asesor legal | Solo Admin, sin referencias |
| Juzgados | Roles existentes de consulta | Admin, Asistente, Asesor legal | Solo Admin, sin referencias |
| Estados | Roles existentes de consulta | Nadie | Nadie |

Rutas backend: `/api/tiposJuicio`, `/api/tiposGarantia`, `/api/oficiales`,
`/api/juzgados`. Se conserva GET y POST; PUT y DELETE operan sobre `/{id}`.
GET individual devuelve ETag; PUT exige If-Match. Una precondición omitida
produce 428 y una revisión de contenido obsoleta produce 412, siguiendo el
contrato existente. Angular presenta ambos como conflicto sin perder el borrador.

Se agregó `/juzgados/:id/editar` reutilizando CatalogoEditor. Las acciones por fila
usan el componente compartido CatalogoAcciones y ConfirmDialog. La edición muestra
nombre anterior y nuevo; la eliminación identifica el registro, advierte que es
permanente y requiere confirmación explícita con botón de peligro. No se ejecuta
DELETE al cancelar. Se previenen envíos duplicados y solo se anuncia éxito tras
la respuesta de la API. Se conservan búsqueda, tamaño y página al volver del editor;
la página se ajusta si la nueva lista deja de tener suficientes resultados.

## Referencias, concurrencia y auditoría

- Antes de eliminar se comprueban las FK de casos. No hay eliminación en cascada
  ni modificación de expedientes para permitir un borrado. Las FK originales se
  conservan y protegen también frente a asociaciones concurrentes.
- Para Juzgados se comprueba `juzgado_id`, el texto histórico de casos y nombres
  anteriores conservados en auditoría. Se comparan variantes de mayúsculas,
  acentos, espacios y puntuación sin modificar los datos guardados.
- Un texto histórico que no puede atribuirse con certeza a un juzgado conocido
  impide eliminar juzgados: se devuelve 409 y se conserva el registro. Este
  criterio conservador puede impedir borrar un juzgado aparentemente libre;
  requiere revisión humana de la referencia ambigua, nunca corrección automática.
- Durante DELETE de Juzgados se mantiene un bloqueo SHARE de casos en la misma
  transacción para proteger los textos sin FK frente a escrituras concurrentes.
  La espera de adquisición tiene un límite de cinco segundos. Mientras se mantiene
  el bloqueo, las escrituras de casos pueden esperar; conflictos de integridad o
  de bloqueo se transforman en 409 sin exponer mensajes internos de PostgreSQL.
- Edición y eliminación registran entidad, ID, usuario, fecha, acción y nombre
  anterior; edición registra además el nombre nuevo. La auditoría participa en la
  misma transacción y sus fallos revierten tanto actualización como eliminación.
- Se conservó la precondición basada en contenido y el bloqueo de fila de edición.
  Dos editores con la misma revisión no sobrescriben silenciosamente nombres distintos.

No se necesitan columnas nuevas ni migraciones. No se modificó ni ejecutó 003.
No se alteraron Estados existentes ni esFinal, ni las transiciones legítimas de casos.

## Pruebas y compilación

- `./mvnw verify`: **510 pruebas**, cero fallos, errores u omisiones, y empaquetado
  backend correcto. PostgreSQL 17 temporal aislado por Testcontainers; sin conexión
  de pruebas a la base local del usuario.
- Cobertura: matriz de siete roles HTTP y servicios; anónimos; usuarios inactivos;
  CSRF; Estados de solo consulta; nombres inválidos y duplicados; inexistentes;
  edición con revisión obsoleta; auditoría de edición y borrado; rollback por fallo
  de auditoría de creación, edición y eliminación; referencias por FK y texto
  histórico; ausencia de cascadas y asociaciones concurrentes.
- `pnpm test --watch=false`: **668 pruebas**, 33 archivos aprobados.
- `pnpm build`: correcto. Persiste únicamente la advertencia preexistente del
  presupuesto de estilos de actuaciones-list.scss (4,14 kB frente a 4 kB).
- `git diff --check`: correcto.
- No se desactivaron pruebas ni se aumentaron timeouts. Se actualizaron expectativas
  previas de Juzgados y Estados para representar los permisos expresamente aprobados.

## Diseño y validación visual

Se consultaron el contexto y render del marco oficial Figma `26:89` mediante
figma-design-to-code. Se conservaron Inter local, logotipo, paleta institucional,
pestañas, tarjetas, tablas alternadas, hover #edf3fa y componentes existentes.
La quinta pestaña Juzgados y la eliminación con botón de peligro son adaptaciones
funcionales del portal. Estados no reproduce acciones de edición del prototipo,
porque la regla funcional aprobada exige consulta exclusivamente.

Chromium verificó 33 capturas a 1440 y 390 px: los cuatro listados para Admin,
Asistente y Gerente de sucursal; formulario de Juzgados; confirmaciones; error por
referencia; Estados sin acciones; acceso directo denegado. Cero desbordamientos,
errores JavaScript o infracciones de las reglas predeterminadas de axe. Se comprobó
la confirmación con teclado y foco inicial en Cancelar.

Las consultas del navegador de validación se interceptaron con fixtures temporales;
no prueban persistencia real. Las transacciones, auditoría, concurrencia y seguridad
HTTP se probaron separadamente con la aplicación y PostgreSQL aislado. Evidencias
visuales temporales: `/tmp/ffdl-entrega3-visual/`.

## Preservación y pendientes

Se conservaron las modificaciones locales anteriores y archivos sin seguimiento,
incluidos .env sin cambios, eliminación de .env.example, mvnw ejecutable, package.json
y pnpm-lock.yaml raíz y configuración local de VS Code. Se verificaron hashes de
los archivos protegidos. No se modificaron dependencias, cálculos financieros,
correlativos, Documentos, Actuaciones ni Grupos. No se ejecutaron migraciones en
PostgreSQL local, commits, push ni despliegues en esta entrega.

No quedan funcionalidades de esta solicitud pendientes de implementar. Queda la
revisión funcional del usuario sobre sus datos locales; las referencias históricas
ambiguas requieren decisión humana y no se corrigen automáticamente. Las capturas
y registros de `/tmp` son temporales.

## Archivos modificados en esta entrega

Esta lista se refiere a los cambios de esta solicitud; no incluye las demás
modificaciones locales que ya existían.

- `backend/src/main/java/com/ffdl/webjudicial/auth/security/AccesoExpedientes.java`
- `backend/src/main/java/com/ffdl/webjudicial/config/SecurityConfig.java`
- `backend/src/main/java/com/ffdl/webjudicial/estados/service/EstadoService.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/controller/JuzgadoController.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/repository/JuzgadoRepository.java`
- `backend/src/main/java/com/ffdl/webjudicial/juzgados/service/JuzgadoService.java`
- `backend/src/main/java/com/ffdl/webjudicial/oficiales/service/OficialService.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposgarantia/service/TipoGarantiaService.java`
- `backend/src/main/java/com/ffdl/webjudicial/tiposjuicio/service/TipoJuicioService.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosAutorizacionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosHttpAutorizacionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/CatalogosTransaccionTests.java`
- `backend/src/test/java/com/ffdl/webjudicial/auth/SolicitudesPresentacionTests.java`
- `frontend/src/app/components/confirm-dialog/confirm-dialog.scss`
- `frontend/src/app/components/confirm-dialog/confirm-dialog.ts`
- `frontend/src/app/core/services/permissions.ts`
- `frontend/src/app/core/services/session.testing.ts`
- `frontend/src/app/features/catalogos/catalogo-editor.spec.ts`
- `frontend/src/app/features/catalogos/catalogo-editor.ts`
- `frontend/src/app/features/juzgados/juzgados-page.html`
- `frontend/src/app/features/juzgados/juzgados-page.ts`
- `frontend/src/app/features/juzgados/juzgados.routes.ts`
- `frontend/src/app/features/juzgados/juzgados.spec.ts`
- `frontend/src/app/features/oficiales/oficiales-page.html`
- `frontend/src/app/features/oficiales/oficiales-page.ts`
- `frontend/src/app/features/tipos-garantia/tipos-garantia-page.html`
- `frontend/src/app/features/tipos-garantia/tipos-garantia-page.ts`
- `frontend/src/app/features/tipos-juicio/tipos-juicio-page.html`
- `frontend/src/app/features/tipos-juicio/tipos-juicio-page.ts`

Archivos añadidos:

- `backend/src/main/java/com/ffdl/webjudicial/catalogos/CatalogoReferencias.java`
- `frontend/src/app/features/catalogos/catalogo-acciones.spec.ts`
- `frontend/src/app/features/catalogos/catalogo-acciones.ts`
- `frontend/src/app/features/catalogos/catalogo-listado-estado.ts`
- `frontend/src/app/features/catalogos/catalogos-listados.spec.ts`
- `docs/entrega3-administracion-catalogos.md`
