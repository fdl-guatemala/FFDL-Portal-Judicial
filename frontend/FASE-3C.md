# Fase 3C — Registro completo de expedientes

Implementación frontend del 04/11/2026. Conserva el trabajo local de 3A/3B.
No cambia backend, esquema, contratos, auditoría, fórmulas, infraestructura ni
dependencias. No se realizan commits, push, despliegues o migraciones.

## Flujo implementado

`/casos/nuevo` usa un formulario standalone específico de registro completo,
cargado de forma diferida. Incluye todos los datos de creación de CasoDto:
sucursal, correlativo, asistencia financiera, garantía, traslado jurídico,
juzgado, expediente, oficial, juicio, estado, presentación de demanda y los ocho
indicadores booleanos. No incluye IDs existentes, grupoId, versiones de creación
ni marcas de tiempo. Los campos opcionales siguen siendo opcionales.

La modalidad individual mantiene un único demandado; la grupal permite uno o
varios mediante FormArray. Cada demandado conserva nombre, sus cinco bases,
montoDemanda y procedencia. El componente de demandado es reutilizable.
Activar grupo exige código y nombre nuevos: no hay selector de grupos existentes.
Eliminar un demandado o desactivar grupo con información exige confirmación.
Cancelar conserva todo; confirmar desactivación conserva solo el primer
demandado y limpia el grupo. No se hacen escrituras mientras se edita.

Antes de guardar se revisan todos los datos en los controles bloqueados; el foco
se mueve al encabezado de confirmación. Se permite volver a editar. El POST exige
esa revisión y verifica que los datos no hayan cambiado desde ella. Envío y
botones quedan bloqueados mientras hay una solicitud pendiente. Tras HTTP 201
se bloquea otra creación desde ese formulario, se muestran los datos devueltos
y se ofrece consultar el expediente creado.

## Importes y contratos

Por decisión del usuario, las cinco bases financieras de **creación** se capturan
explícitamente: capital, gastosAdministrativos, mora, gastosCobranza y edictos.
Empiezan vacías, admiten cero escrito y no pueden enviarse vacías. Esta validación
de captura es intencionalmente más estricta que el DTO, que admite null y lo
normaliza a cero. No se cambió ese comportamiento del servidor.

montoDemanda sigue opcional e independiente; vacío se envía null. Los importes
se capturan como texto decimal y se validan antes de convertirlos al número JSON
esperado: no negativos, hasta diez dígitos enteros y dos decimales, punto decimal,
sin notación exponencial. La conversión es de transporte, sin cálculos ni
redondeos financieros en Angular. La aplicación no envía saldoSistema,
costasProcesales ni totalCobrar, ni reparte importes entre demandados.

Los resultados proceden únicamente del backend: cada demandado muestra sus bases,
saldo, costas y total, además de ID y versión. Los derivados históricos null se
presentan como «Desconocido»; no se transforman en cero ni se recalculan al leer.
No se suma deuda entre integrantes. La transacción y el rollback siguen siendo
responsabilidad del backend existente; los tests HTTP del frontend no demuestran
por sí solos la atomicidad de PostgreSQL.

## Endpoints utilizados

| Método / ruta | Uso |
| --- | --- |
| POST `/api/casos/registro-completo` | Una creación con `{ caso, grupo, demandados }` |
| GET `/api/casos/{id}` | Consulta real del expediente |
| GET `/api/demandados?casoId={id}` | Demandados e importes del expediente consultado |
| GET `/api/grupos/{id}` | Solo cuando el caso devuelve grupoId |
| GET `/api/sucursales` | Opciones para Admin |
| GET `/api/sucursales/{id}` | Sucursal autenticada del operativo; reutiliza SucursalApi |
| GET `/api/estados` | Estados reales |
| GET `/api/tiposGarantia` | Garantías reales |
| GET `/api/tiposJuicio` | Tipos de juicio reales |
| GET `/api/oficiales` | Oficiales reales |

Se mantienen exactamente las mayúsculas de las rutas del backend. No se usan
POST individuales a casos/demandados/grupos ni vinculaciones a grupos existentes.
No se implementa el POST de vinculación a caso existente en esta fase.

## Permisos y sucursal

| Rol | Individual | Grupal nuevo | Sucursal |
| --- | --- | --- | --- |
| Admin | Sí | Sí | Seleccionada entre sucursales reales |
| Asistente | Sí | Sí | La del usuario autenticado, bloqueada |
| Asesor legal | Sí | No | La del usuario autenticado, bloqueada |
| Gerente de sucursal | Sí | No | La del usuario autenticado, bloqueada |
| Jefe de operaciones | Sí | No | La del usuario autenticado, bloqueada |
| Gerencia general | No | No | Consulta global |
| Auditoria | No | No | Consulta global |

Un operativo sin sucursal no puede registrar ni consultar expedientes. Para un
operativo la sucursal del payload se obtiene de Session, aunque se manipule el
control deshabilitado. Admin debe seleccionarla. Se validan los identificadores
contra los catálogos cargados; si falla su carga se impide guardar y se conserva
lo introducido. Se permite repetir explícitamente las lecturas de catálogos.
No se usa globalScope como permiso de escritura. Spring Boot aplica la
autorización definitiva; no se modificó su seguridad.

## Consulta diferenciada y separación de mocks

`/casos/registrados/:id` es una ruta protegida de solo lectura que consulta
exclusivamente endpoints reales. No depende de history.state, de la respuesta
previa del POST ni de un caché local. Admite apertura directa y recarga: por la
política de 3B, recargar pierde el JWT y exige volver a autenticar; el guard
conserva el destino interno y después del login se ejecutan las consultas GET.

No importa MockStore ni RecordDetails (este último resuelve relaciones con
mocks). Si falla cualquier lectura relacionada, no muestra un resultado parcial
ni busca un registro ficticio con el mismo ID. Un cambio de ID limpia el resultado
anterior y cancela la lectura previa. No ofrece edición ni acciones judiciales
reales. Los catálogos relacionados del caso se identifican por sus IDs en esta
consulta mínima; la ficha completa queda fuera de 3C.

`/casos/:id`, el resumen y los otros módulos conservan sus mocks y rutas. El aviso
general distingue ahora el registro/consulta real de los módulos de demostración.
No se inserta la respuesta real en MockStore ni se simula su aparición en el
resumen. «Volver a casos de demostración» hace explícita esa separación.

## Errores y duplicados

400, 403 y 409 conservan todos los controles, grupo y demandados y permiten
corregir/revisar de nuevo. Se reutilizan ApiError y los interceptores de 3A/3B:
401 conserva el comportamiento de invalidación de sesión y no se amplían tokens
a otros orígenes. No se añaden reintentos de escritura.

Un fallo de conexión durante el POST se trata como **resultado incierto**:
podría haberse confirmado la transacción aunque no llegue la respuesta.
Se indican sucursal y correlativo para verificar antes de repetir. El reenvío
queda bloqueado hasta pulsar «Ya verifiqué que no se creó; habilitar revisión».
Ese botón no envía nada: habilita una nueva revisión explícita.
La verificación no se dirige al resumen mock, que no demuestra si existe el caso.
El cliente no puede garantizar idempotencia tras perder la respuesta; no se
inventó una clave idempotente ni un contrato nuevo para resolverlo.

## Figma y componentes reutilizados

Se revisaron 25:100, 1:2 y 97:2 del archivo FFDL. Se conserva la navegación de 3B,
Inter local, logotipo oficial, azul #00234B, amarillo #FFDE6A y blanco. El formulario
mantiene tarjetas, identificación en dos columnas y situación/notas al costado;
en pantallas pequeñas se apilan. Grupo y demandados amplían el marco original
porque su selector de grupo existente no es compatible con el contrato aprobado.
No se rediseñaron los resúmenes ni otras pantallas.

Reutiliza PageHeader, FormField, Message, Loading y ConfirmDialog. FormField añade
prefijos de IDs para repetir demandados sin duplicar etiquetas y un inputmode
decimal. ConfirmDialog admite títulos e IDs parametrizables, conservando sus
valores predeterminados para las simulaciones existentes.

La prueba en Chrome detectó que el input genérico con tipo dinámico entregaba
el correlativo como texto. Se incorporó una rama numérica estática para que Angular
utilice NumberValueAccessor, con prueba de escritura real en el DOM.
No se incorporaron bibliotecas nuevas.

Observación fuera de alcance: al volver a autenticar durante las pruebas, el
login de 3B emitió una advertencia de proporción de NgOptimizedImage en un ancho
intermedio. No corresponde al formulario de 3C ni al logo de su cabecera, cuya
caja 182×58 y object-fit:contain se verificaron. No se modificó el diseño de login
para resolver esa advertencia en esta fase.

## Archivos de esta fase

Modificados, bajo frontend:

- `src/app/app.html`, `src/app/app.spec.ts`.
- `src/app/components/form-field/form-field.ts`.
- `src/app/components/confirm-dialog/confirm-dialog.ts`.
- `src/app/core/services/permissions.ts`, `src/app/core/services/sucursal-api.ts`.
- `src/app/features/casos/casos.routes.ts`.
- `src/styles.scss` (estilos limitados a la nueva página).

Creados:

- `src/app/core/models/registro-api.ts`.
- `src/app/core/services/registro-api.ts`, `registro-api.spec.ts`, `registro-catalogos.ts`.
- `src/app/features/casos/registro/registro.ts`, `registro.html`, `registro.scss`.
- `src/app/features/casos/registro/registro-form.ts`, `demandado-form.ts`.
- `src/app/features/casos/registro/registrado.ts`, `resultado.ts`.
- `src/app/features/casos/registro/registro.spec.ts`, `registro.testing.ts`.
- `FASE-3C.md`.

Se mantienen los archivos previos, incluidos los que siguen sin seguimiento en
Git. No se reescribió documentación histórica: las instrucciones actuales
prevalecen sobre la antigua recomendación de conservar demandados ocultos.

## Validaciones y límites

Las pruebas preservan las 89 anteriores, adaptando la prueba del antiguo registro
simulado al registro HTTP sin modificar mocks. Cubren captura individual/grupal,
FormArray, confirmación/cancelación de descarte, obligatoriedad y precisión,
permisos, sucursal manipulada, fallos de catálogos, 400/403/409, conexión incierta,
duplicados, revisión, resultados del servidor, ruta protegida, lecturas reales,
fallos sin fallback y datos históricos desconocidos.

Resultados finales ejecutados:

| Comprobación | Resultado |
| --- | --- |
| TypeScript de aplicación: `tsc --noEmit -p tsconfig.app.json` | Sin errores |
| TypeScript de pruebas: `tsc --noEmit -p tsconfig.spec.json` | Sin errores |
| `pnpm test --watch=false` | 140 aprobadas en 9 archivos: cobertura de las 89 anteriores y 51 nuevas |
| `pnpm build --configuration development` | Correcto |
| `pnpm build` | Correcto, sin errores de presupuesto |
| `git diff --check` | Sin errores |
| Bundle de producción | Sin fixtures de pruebas |
| Chrome con API simulada | Recorrido completo y recarga correctos; exactamente un POST |
| Axe: formulario escritorio/móvil y revisión | Sin infracciones ni comprobaciones incompletas; 44 reglas aprobadas por estado |
| Axe: confirmación de creación y consulta registrada | Sin infracciones ni incompletas; 40 reglas aprobadas por estado |
| Diálogo de descarte | Sin infracciones; contraste revisado manualmente por limitación de detección de superposición de Axe |

Axe 4.10.3 se ejecutó con WCAG 2 A/AA, WCAG 2.1 AA y best-practice. En el diálogo
nativo no pudo determinar automáticamente el fondo de un párrafo por su
superposición: se verificaron visualmente el diálogo y sus estilos computados.
Texto negro sobre blanco: contraste 21:1; botones #202020 sobre #EEEEEE: superior
a 14:1, ambos por encima de 4.5:1. La evidencia está en
`.angular/review-3c/modal-review.json`. Esto no certifica otras vistas del producto.

Chrome headless recorrió el registro grupal con dos personas, cancelación de
descarte, revisión, creación, enlace real y recarga/autenticación/consulta GET.
Las respuestas HTTP fueron **interceptadas y simuladas**, con un único POST;
no se utilizaron credenciales reales ni se escribió en PostgreSQL.
Las capturas y la auditoría Axe se generan en `.angular/review-3c/`, ignorado por
Git: `registro-desktop.png`, `registro-grupal-mobile.png`, `confirmar-descarte.png`,
`revision.png`, `registro-creado.png`, `expediente-registrado.png` y `review.json`.
Se comprobaron fuente, logotipo cargado, IDs únicos y ausencia de desbordamiento
horizontal en escritorio 1440×1100 y móvil 390×844.

Spring Boot no estaba disponible en localhost:8080 durante esta implementación.
Por tanto la creación autenticada real y la integración contra PostgreSQL quedan
**pendientes**. No se arrancó el backend, no se ejecutaron seeds ni migraciones
y no se probaron escrituras sobre una base existente. Las pruebas de atomicidad
del backend se inspeccionaron; no se volvió a ejecutar Maven en esta fase.

Antes de 3D: verificar login, catálogos, creación individual/grupal y recarga del
detalle con cuentas y datos de prueba autorizados, cuando esté disponible el
entorno. Los resúmenes todavía son de demostración; conectarlos es trabajo de
3D, que no se inicia automáticamente.
