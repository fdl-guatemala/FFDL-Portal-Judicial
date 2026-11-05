# Fase 3F — Edición segura de expedientes y demandados

Implementación del 04/11/2026, posterior a la inspección y aprobación del usuario.
Se conservan los cambios locales, archivos sin seguimiento y funcionalidades de
3A–3E. No se inicia 3G.

## Resultado

Las fichas reales muestran «Editar expediente» o «Editar demandado» únicamente a
los roles con escritura. Los formularios usan GET/PUT reales, formularios reactivos
tipados y componentes existentes. No importan MockStore ni JudicialView y no
contienen datos simulados. No se conectaron los formularios genéricos de otros módulos.

Rutas principales:

- /casos/registrados/:id/editar
- /casos/registrados/:casoId/demandados/:demandadoId/editar

La ruta antigua /casos/:id/editar redirige a la ruta principal. La ruta antigua
/demandados/:id/editar necesita primero conocer el caso: consulta exclusivamente
GET reales de demandado y caso, valida acceso y redirige con replaceUrl a la ruta
principal. Nunca carga el editor simulado. Esto conserva enlaces antiguos sin
mezclar sus datos con los registros de la API.

Se mantienen los destinos de lectura /casos/registrados/:id y /demandados/:id.
Después de un PUT exitoso se vuelve a la ficha correspondiente, que vuelve a
consultar la API. Recargar conserva la política de 3B: se pierde la sesión y se
requiere autenticación; el guard conserva el destino permitido de edición.

## Contratos existentes y campos

No se modificaron DTO, endpoints ni contratos del backend. Los nuevos tipos locales
CasoActualizacion y DemandadoActualizacion describen el payload de los PUT existentes.

| GET / PUT | Entrada de actualización | Respuesta |
| --- | --- | --- |
| /api/casos/{id} | Campos completos de CasoDto aceptados para escritura, incluida version | CasoDto |
| /api/demandados/{id} | Campos completos de DemandadoDto aceptados para escritura, incluida version | DemandadoDto |

Son dos operaciones y dos transacciones independientes. No hay «Guardar todo»,
actualizaciones encadenadas ni escrituras de grupos, actuaciones o documentos.

### Expedientes

Editables: correlativo, noAsistenciaFinanciera, tipoGarantiaId,
fechaTrasladoJuridico, juzgado, noExpediente, oficialId, tipoJuicioId, estadoId,
fechaPresentacionDemanda, demandaPresentada, conLugar, oficiosEntregadosJuzgado,
oficiosBancosPresentados, oficioSalarioPresentado, cancelado, desistido y archivado.

Sucursal y grupo se conservan desde la lectura original, sin selectores para
cambiarlos. La versión original se reenvía y no tiene control editable.
ID y actualizadoEn son de solo lectura en el contrato y no se envían.

El payload conserva todos los indicadores, incluidos false, referencias opcionales,
fechas y textos. Los textos opcionales no modificados conservan incluso su diferencia
entre null, cadena vacía y espacios anteriores. Los campos editados se validan y
normalizan de manera explícita. Un ID actual ausente en un catálogo se muestra como
valor actual por ID; no se sustituye silenciosamente por null.

### Demandados

Editables: nombre y montoDemanda. Las cinco bases capital, gastosAdministrativos,
mora, gastosCobranza y edictos requieren activar «Modificar bases financieras».

Se conservan casoId, origenDatos, referenciaOrigen y version originales. No se
envían ID, saldoSistema, costasProcesales ni totalCobrar. Estos últimos se muestran
como información bloqueada y se actualizan exclusivamente con la respuesta del servidor.

La pertenencia del demandado al caso de la URL se verifica antes de consultar el
caso y habilitar el formulario. No se permite reasignación desde ningún control.

## Protección de importes históricos

Se revisaron DemandadoDto, DemandadoService.copiar y CalculoFinanciero:

- Omitir o enviar null en cualquiera de las cinco bases se interpreta como cero.
- Cambiar una de las bases provoca el recálculo del backend.
- Reenviar las cinco bases sin cambios conserva los derivados históricos.
- montoDemanda es independiente y admite null.
- Los importes admiten valores no negativos de hasta 10 dígitos enteros y 2 decimales.

Por ello, antes de todo PUT del demandado se verifica que sus cinco bases originales
sean números finitos, no negativos y compatibles con la precisión. Null, campo
ausente, cadena, importe negativo, exceso de rango o de decimales bloquean el PUT
completo, incluso para editar solamente el nombre. No se usa Number(null),
Number('') ni un valor predeterminado para salvar esas bases.

La edición monetaria utiliza entradas de texto con inputmode decimal y validación
léxica. Las cinco bases no admiten vacío; el monto de demanda vacío representa null.
Cero explícito continúa siendo cero. Angular no suma, calcula porcentajes ni redondea
importes. La comparación de bases sirve únicamente para decidir si se necesita
confirmación; la conversión validada a número sirve para el transporte JSON existente.

Sin activar la edición financiera se envían las bases originales, aunque se intente
manipular un control bloqueado. Editar solamente nombre conserva monto null y
procedencia. Al cambiar efectivamente alguna base se exige la confirmación:

«Al guardar, el servidor recalculará el saldo, las costas procesales y el total a
cobrar. Los nuevos resultados podrían diferir de los valores históricos.»

Cancelar no escribe ni borra lo introducido. Desactivar la edición financiera cuando
hay cambios también pide confirmación antes de restaurar las bases originales;
conserva el resto del borrador. Una confirmación antigua no sirve si cambian los
campos, el registro o la identidad antes de enviar.

## Concurrencia, errores y recuperación

El backend mantiene @Version, Versiones.exigir, bloqueos, relectura y auditoría
transaccional. El editor conserva su versión original y la envía en el PUT.
Nunca incrementa la versión localmente. Solo acepta la información y versión
devueltas por una respuesta exitosa; comprueba también ID y relaciones bloqueadas.

Durante el guardado se bloquean entradas y envíos repetidos. Guardar sin cambios no
emite PUT. Una respuesta tardía de otra ruta o identidad no puede actualizar la ficha
ni navegar en nombre de la sesión anterior.

| Situación | Comportamiento |
| --- | --- |
| 400 | Mensaje seguro; campos y versión original conservados |
| 401 | Interceptor real de 3B invalida sesión; el borrador se descarta |
| 403 / 404 | Mensaje seguro sin reemplazar el formulario |
| 409 | Mensaje neutral de conflicto de versión o integridad; conserva el borrador |
| Desconexión, error 5xx o respuesta no verificable | Resultado incierto; no reenvía automáticamente |

Un 409 no se atribuye siempre a otro usuario: también puede deberse a integridad,
por ejemplo a correlativo duplicado. Después de un conflicto o resultado incierto
se bloquea un nuevo guardado hasta revisar y cargar expresamente los datos actuales.

«Consultar datos actuales del servidor» realiza solo GET. Muestra una instantánea
separada con la versión, campos e importes recibidos; no reemplaza el borrador.
«Descartar cambios y cargar estos datos» exige confirmación y no fusiona versiones.
Si falla esa consulta se conserva el formulario. Si cambia la pertenencia o el
alcance del registro no se cargan datos ajenos.

No se presupone que cancelar HTTP revierta una transacción ya procesada.
Consultar una instantánea tampoco impide una modificación posterior: cualquier
nuevo PUT sigue sujeto al control de versión del backend.

## Seguridad, sesión y abandono

Se reutilizan authGuard, permissionGuard y Session.canWrite:

| Roles | Edición |
| --- | --- |
| Admin | Global |
| Asistente, Asesor legal, Gerente de sucursal, Jefe de operaciones | Su sucursal |
| Gerencia general, Auditoria | Denegada |
| Operativo sin sucursal o rol desconocido | Denegada |

permissions.ts solo reconoce las nuevas formas de URL mediante las funciones de
permisos existentes; no cambia la matriz de roles ni amplía autorizaciones.
Spring Boot sigue validando cada operación. Los IDs de ruta no otorgan acceso.

CanDeactivate pide confirmar antes de abandonar cambios locales, incluso al cambiar
solo el ID del editor reutilizado. La recarga/cierre con cambios registra el aviso
nativo beforeunload. Mientras hay un PUT pendiente se bloquea la navegación ordinaria;
un cierre obligatorio de sesión tiene prioridad y nunca queda retenido por el diálogo.

La sesión de 3B no se modifica. Un cambio de identidad oculta el registro inmediatamente,
cancela solicitudes y limpia el borrador. Al destruir el editor se borran explícitamente
los formularios, instantáneas y valores originales del componente. No hay persistencia
en localStorage, sessionStorage, cookies ni restauración del borrador para otra identidad.

## Diseño y revisión visual

Se utilizó figma-design-to-code y se consultaron contexto completo y captura del
[marco 25:100](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL?node-id=25-100).
Se conserva la presentación de las fichas 3E y sus referencias 1:107 y 1:195.

Se inspeccionaron capturas reales de Chrome: encabezado y acción principal, tarjeta
con campos en dos columnas, situación procesal a la derecha y panel de datos bloqueados.
El editor individual utiliza la misma estructura, con activación financiera separada.
Se reutilizan Inter y logotipo locales, FormField, ConfirmDialog, Loading y Message.

Diferencias necesarias: no hay selector de sucursal/grupo, el panel bloqueado contiene
relaciones y versión, existe una revisión de datos actuales y los importes son individuales.
No se copian nombres, cantidades ni datos ilustrativos de Figma al código de aplicación.

Se revisaron 1440×1100, 768×1000 y 390×1000. En pantallas menores se apilan las tarjetas
y los campos; los botones conservan acceso y no hay desbordamiento horizontal.
Se verificaron logotipo cargado, Inter, foco visible y ausencia de IDs duplicados.
Los estados vacíos de actuaciones/documentos de 3E revelaron roles ARIA incorrectos
al volver desde el guardado: se corrigió únicamente su estructura li/p, sin cambiar datos.

Evidencia en [docs/3f-visual/](docs/3f-visual/):

- [Expediente, escritorio](docs/3f-visual/caso-1440.png) y [móvil](docs/3f-visual/caso-390.png).
- [Demandado, escritorio](docs/3f-visual/demandado-1440.png) y [móvil](docs/3f-visual/demandado-390.png).
- [Confirmación financiera](docs/3f-visual/confirmacion-financiera.png).
- Guardado histórico, conflicto, consulta sin reemplazo, conexión incierta,
  recarga, foco y base desconocida.
- review.json conserva resultados, geometría, payloads ficticios y mediciones.
  review.cjs reproduce la revisión CDP; server.cjs sirve la compilación local en 4301.
  El script requiere Chrome en 9229 y Axe 4.10.3 local de la revisión 3B
  (.angular/review-3b/axe.min.js). El resultado técnico se escribe en .angular/review-3f/.

Todas las respuestas de escritura del navegador son fixtures interceptadas. El script
registró cinco intentos de PUT: caso, nombre, base financiera, conflicto e intento
incierto. No hubo escrituras auxiliares ni reenvíos automáticos; los intentos de
conflicto y desconexión no se presentan como guardados exitosos.

### Accesibilidad

Axe 4.10.3, con WCAG 2 A/AA, 2.1 AA y best-practice: **0 infracciones en 18 estados**.
Los 15 estados sin diálogo no tienen comprobaciones incompletas. En cada uno de
los tres diálogos nativos quedó una comprobación de contraste incompleta por la
detección de superposición del motor; no se ocultó ni desactivó esa regla.

Se inspeccionaron los diálogos y los colores efectivos del párrafo: #172b47 sobre
#FFFFFF, 16 px, contraste **14,26:1**, superior a 4,5:1. review.json registra esa
comprobación adicional. Los diálogos abiertos se auditan aisladamente y el documento
completo con el diálogo cerrado. No se afirma que las tres comprobaciones incompletas
hayan sido resueltas automáticamente por Axe ni que esto certifique todo el producto.

## Pruebas y compilaciones ejecutadas

| Verificación | Resultado final |
| --- | --- |
| TypeScript aplicación, tsc -p tsconfig.app.json --noEmit | Sin errores |
| TypeScript pruebas, tsc -p tsconfig.spec.json --noEmit | Sin errores |
| pnpm test --watch=false | 300 aprobadas, 15 archivos |
| pnpm build | Producción correcta, sin advertencias de presupuesto |
| pnpm build --configuration development | Desarrollo correcto |
| backend/mvnw.cmd verify | BUILD SUCCESS; 339 pruebas; 0 fallos, errores u omitidas |
| Chrome / Axe | 18 estados, 0 infracciones; límite de diálogos descrito arriba |
| Geometría | Sin desbordamiento ni IDs duplicados |
| git diff --check | Sin errores de espacios |
| Estado de backend/ y database/ | Sin modificaciones |

Se añaden 83 pruebas frontend: 75 del editor/modelo/payload y 8 de rutas, abandono y
sesión. Se conservan las 217 anteriores, adaptando solamente las expectativas sobre
los nuevos enlaces de edición y la ruta antes inexistente. La cobertura incluye:

- Precarga, versión original, payload completo y relaciones inmutables.
- Nombre sin cambios financieros y derivados históricos null.
- Cambio de cada una de las cinco bases, confirmación y uso exclusivo de la respuesta.
- Bases originales null/ausentes/incompatibles, cero y precisión.
- Cancelación, descarte financiero y rechazo de confirmaciones obsoletas.
- Duplicados, errores 400/403/404/409, desconexión y consulta separada.
- Matriz de roles, sucursal, pertenencia, cancelación y cambio de identidad.
- Rutas principales y antiguas, cambios de ID y autenticación después de recargar.
- PUT 401 con Session e interceptores reales: invalida sesión y borra el borrador.

Los tests frontend usan HttpTestingController o servicios de lectura de prueba.
Los tests backend existentes se ejecutaron contra PostgreSQL 17 de Testcontainers:
incluyen conservación histórica en edición no financiera, recálculo al cambiar cada
base, PUT completo con capital omitido/null, control de versiones, concurrencia y
rollback de operaciones/auditoría. No se ejecutaron pruebas sobre la base local histórica.

Fallos encontrados y resueltos durante el trabajo: tipos de observables, simulación
de close del diálogo en jsdom y estructura ARIA de listas vacías. Algunas ejecuciones
se interrumpieron por falta de memoria de Node durante verificaciones concurrentes.
Se cerraron auxiliares propios de revisión y se repitieron las verificaciones
secuencialmente con VITEST_MAX_WORKERS=1 y NG_BUILD_MAX_WORKERS=2, sin cambiar
dependencias ni configuración del repositorio. Maven emitió avisos de metadatos
de repositorios privados (401), pero completó correctamente toda la verificación.

## Archivos modificados en 3F

Nuevos:
- src/app/core/models/edicion-api.ts
- src/app/core/services/edicion-api.ts
- src/app/core/guards/pending-edit.ts
- src/app/features/casos/edicion/edicion-form.ts
- src/app/features/casos/edicion/record-editor.ts, .html y .scss
- src/app/features/casos/edicion/record-editor.spec.ts
- src/app/features/casos/edicion/edicion-routes.spec.ts
- FASE-3F.md y docs/3f-visual/

Actualizados:
- src/app/core/services/permissions.ts: reconocimiento preciso de rutas, mismos roles.
- src/app/features/casos/casos.routes.ts y features/demandados/demandados.routes.ts.
- src/app/features/casos/case-detail.html y .scss: acciones y corrección ARIA localizada.
- src/app/app.ts: identifica los editores reales en el aviso de módulos simulados.
- src/app/features/casos/case-detail.spec.ts y core/services/registro-api.spec.ts:
  expectativas de enlaces permitidos; se mantiene la cobertura previa.

## Límites, riesgos y siguiente paso

- Falta una revisión manual con una sesión real autorizada de la aplicación.
  No se modificaron registros históricos para comprobar los formularios.
- Si alguna base financiera original es desconocida, no se permite ningún PUT del
  demandado. Resolverlo necesitaría una operación/contrato específico autorizado.
- No hay traslado de sucursal, cambio de grupo, reasignación, eliminación, fusión
  automática de versiones ni operación atómica de múltiples entidades.
- Las garantías de autorización, cálculo y transacción siguen siendo del backend.
- Las limitaciones de documentos y volumen documentadas en 3D/3E siguen vigentes.
- La recarga o expiración descarta borradores por diseño de 3B. No se implementa
  recuperación persistente ni se cambia esa política.
- No se realizó una evaluación completa con lector de pantalla.

Recomendación: revisar informe y capturas; después validar manualmente el recorrido
con una cuenta autorizada y registros de prueba expresamente aprobados. Detenerse
aquí antes de 3G.

No se modificaron backend, PostgreSQL, contratos del servidor, cálculos, matriz de
permisos, secretos, dependencias ni infraestructura del proyecto. No hubo migraciones,
commits, push ni despliegues.
