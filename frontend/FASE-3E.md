# Fase 3E — Fichas reales de solo lectura

Implementada el 04/11/2026. Alcance aprobado: ficha de expediente, ficha individual,
actuaciones y metadatos de documentos. Se conservan 3A/3B/3C/3D, incluidos cambios
locales y archivos sin seguimiento encontrados al iniciar. No se inicia 3F.

## Resultado y navegación

- Las rutas /casos/:id y /casos/registrados/:id comparten la ficha real. La segunda
  conserva los enlaces del registro de 3C y del listado de 3D.
- /demandados/:id carga la ficha individual sin depender de un listado previo.
  Desde el caso se añade ?casoId=N como contexto esperado; nunca se usa como
  autorización. Las pestañas se conservan en ?tab=general, demandados, finanzas,
  actuaciones o documentos, según la ficha.
- Se conserva la política de sesión de 3B: recargar requiere autenticarse otra vez.
  Se comprobó el retorno a la ficha individual y su pestaña después del login.
- Fichas sin formularios, escritura, edición, eliminación, descarga ni datos simulados.
  Se retira la plantilla individual simulada que quedó sin uso.
- Información del proceso en tarjeta, demandados en tarjetas individuales, resumen
  financiero individual, pestañas enlazables, cronología y documentos relacionados.
- Importes tomados del backend, sin sumas ni fórmulas. Cero se presenta como importe;
  null como «Desconocido». Total a cobrar conserva exactamente el valor recibido.
  «Costas procesales» corresponde a su campo real, sin inventar «gastos y costas».
- Fechas de calendario sin conversión de zona horaria. Autores por ID cuando no
  existe nombre en el contrato. No se solicitan usuarios ni auditoría simulada.

## Contratos y seguridad

| Lectura GET | Uso |
| --- | --- |
| /api/casos/{id} | Datos del expediente autorizado |
| /api/demandados/{id} | Identidad y caso real del demandado |
| /api/demandados?casoId=N | Demandados del caso |
| /api/grupos/{id} | Grupo indicado por el caso; no se consulta si no existe |
| /api/actuaciones?casoId=N | Actuaciones generales e individuales del caso |
| /api/actuaciones?casoId=N&demandadoId=D | Historial general e individual seleccionado |
| /api/documentos?casoId=N | Metadatos disponibles del caso |
| Catálogos existentes de 3C | Etiquetas reales; ID explícito si falta una etiqueta |

Antes de consultar se valida el ID positivo dentro del rango de Integer. En la
ficha individual se obtiene el demandado, se verifica su ID y, si existe contexto
casoId, su pertenencia. Después se consulta el caso y se comprueban la relación y
la sucursal operativa. Solo entonces se solicitan las secciones. Un contexto
incompatible bloquea la ficha sin solicitar actuaciones ni documentos.

Las respuestas relacionadas se restringen adicionalmente al caso. La ficha
individual presenta actuaciones y documentos generales (demandadoId null) y del
demandado seleccionado; excluye otros demandados. En la ficha del caso se muestran
todos los alcances, identificando expresamente al demandado individual. El conteo
de tarjetas cuenta actuaciones individuales y nunca inventa cero si la sección falla.

La autorización definitiva sigue en Spring Boot. Se revisaron AccesoExpedientes,
ActuacionService, DocumentoService y los controladores/DTO existentes: validan
lectura por rol/sucursal; el historial individual valida la relación caso-demandado.
No se modificaron estos archivos, guards, permisos ni reglas de otros roles.
Los filtros de Angular son defensa de presentación, nunca autorización.

Al cambiar identidad, alcance, caso o contexto esperado, se ocultan los datos
anteriores inmediatamente y switchMap cancela las solicitudes anteriores.
Al destruir la vista también se cancelan. Cambiar solo la pestaña no recarga HTTP.
No hay caché compartida entre identidades ni reintentos automáticos.

Carga, vacío, error y reintento de demandados, grupo, catálogos, actuaciones y
documentos son independientes. El reintento de una sección solo repite esa sección.
Un error de actuaciones no elimina los documentos ni la información principal.
Se reutilizan los interceptores y errores seguros de 3B; nunca se muestra la
respuesta cruda del servidor como mensaje de error.

### Documentos y límite del contrato actual

FichaApi proyecta cada respuesta a una lista explícita de metadatos seguros:
ID, casoId, demandadoId, nombre, tipo, tamaño, autor, fecha y versión.
No copia ruta al estado de la ficha, al DOM, a enlaces ni a registros de consola.
El panel de cronología muestra un resumen; la pestaña Documentos muestra todos
los metadatos permitidos. No existe ninguna acción de descarga.

**Límite existente:** DocumentoDto todavía incluye ruta en la respuesta HTTP.
Angular puede descartarla, pero no impedir que aparezca en las herramientas de
red del navegador. Eliminar esa exposición en el transporte requiere un cambio
de contrato/backend separado y expresamente autorizado. No se realizó aquí.

No se asocian archivos a actuaciones por fecha, nombre o posición. El esquema
actual no dispone de esa relación. La carga/descarga y esa vinculación siguen
pendientes. El panel lateral es una lista de documentos, no una asociación inventada.

## Comparación visual real con Figma

Se utilizó la habilidad figma-design-to-code y se consultaron contexto completo y
capturas de los dos marcos:

- [1:107 — Detalle de caso](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL?node-id=1-107).
- [1:195 — Ficha individual y cronología](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL?node-id=1-195).

Se inspeccionaron capturas reales de Chrome frente a esas referencias. Se respeta:
cabecera y breadcrumb; tarjeta del proceso en cuatro columnas; tarjetas horizontales
de demandados con avatar, saldo, conteo y enlace; resumen individual en cuatro
columnas; barra de pestañas con selección amarilla; cronología con línea, puntos,
fechas e insignias; documentos a la derecha en escritorio.

La primera comparación detectó bordes heredados en las pestañas y márgenes globales
sobre la cronología. Se corrigieron localmente, sin cambiar estilos de otros módulos.
La auditoría inicial dejó contraste incompleto por pseudoelementos de la cronología;
se sustituyeron por borde de lista y marcadores decorativos aria-hidden. La última
pasada no dejó infracciones ni comprobaciones incompletas.

Se revisaron 1440×1000, 768×1000 y 390×1000. En tableta/móvil se apilan documentos
debajo de la cronología, las tarjetas se redistribuyen y las pestañas pasan a dos
filas. No hay desbordamiento horizontal. El menú móvil conserva la implementación
anterior. Se verificaron Inter local, logotipo cargado y caja efectiva 182×58 en
escritorio y 145×47 en móvil, sin sustituciones de activos.

Diferencias intencionales: cuatro pestañas reales sin auditoría simulada; retorno
en lugar de edición; número real de demandados; «General del expediente» en lugar
de «Grupal»; descripción real de actuación sin inventar un título adicional;
autores por ID; metadatos sin «Ver» ni asociación inexistente. El panel documental
puede crecer para acomodar información real. No se copian datos ilustrativos de Figma.
La comparación preserva la distribución y jerarquía; no se afirma identidad píxel a píxel.

Evidencia revisable en [docs/3e-visual/](docs/3e-visual/):

- [Caso, escritorio](docs/3e-visual/caso-1440.png) y [móvil](docs/3e-visual/caso-390.png).
- [Demandado, escritorio](docs/3e-visual/demandado-1440.png) y [móvil](docs/3e-visual/demandado-390.png).
- Pestañas, tableta, recarga, foco por teclado y error independiente.
- review.json contiene resultados de Axe y geometría; review.cjs reproduce la
  revisión CDP con Chrome en el puerto 9228 y servidor local en 4200. Requiere el
  archivo local Axe de la revisión 3B (.angular/review-3b/axe.min.js, versión 4.10.3).

Las capturas usan transporte HTTP interceptado con fixtures exclusivamente en el
script de revisión. No hay fixtures en las fichas ni sustituciones de API en
producción. Esta evidencia no demuestra lectura autenticada de datos de la
aplicación en PostgreSQL.

## Pruebas y verificaciones

| Comprobación ejecutada | Resultado final |
| --- | --- |
| TypeScript aplicación, tsc -p tsconfig.app.json --noEmit | Sin errores |
| TypeScript pruebas, tsc -p tsconfig.spec.json --noEmit | Sin errores |
| pnpm test --watch=false | 217 pruebas aprobadas, 13 archivos |
| pnpm build | Compilación de producción correcta |
| backend/mvnw.cmd verify | BUILD SUCCESS; 339 pruebas, 0 fallos, 0 errores, 0 omitidas |
| Chrome y Axe 4.10.3 | 16 estados; 0 infracciones, 0 incompletas |
| Geometría de las 16 capturas | Sin desbordamiento de página ni IDs duplicados |
| Teclado | Foco visible y apertura de ficha con Enter |
| Navegación | Caso → demandado → caso, pestañas y recarga tras autenticarse |
| git diff --check | Sin errores de espacios |
| Estado de backend/ y database/ | Sin cambios |

Las 23 pruebas nuevas cubren carga directa, IDs inválidos, pertenencia e identidad
de demandado, alcance/sucursal, relaciones ajenas, orden de historial con desempate,
generales e individuales, descarte de ruta y ausencia de enlaces, cero/null,
importes sin cálculo, errores 401/403/404/500, reintentos por sección, cambios de
identidad/caso, cancelación al destruir y pestañas sin nuevas consultas.

Se adaptaron las pruebas de navegación, login y detalle registrado a las nuevas
lecturas HTTP. Se conserva la cobertura de transporte de RegistroApi y fases previas.
La base anterior era de 194 pruebas; el resultado final añade 23.

Durante el trabajo hubo fallos nuevos en expectativas de las fichas simuladas,
fixtures HTTP incompletos y una expectativa que no contemplaba el espacio no
separable del formato monetario. Se corrigieron y se repitió la suite completa.
Una ejecución simultánea agotó la memoria de un worker; la suite final se ejecutó
con VITEST_MAX_WORKERS=1, sin cambiar configuración ni dependencias del proyecto.
Los avisos iniciales de presupuesto CSS se revisaron reduciendo reglas redundantes,
sin aumentar el presupuesto ni cambiar la distribución.

Maven ejecutó las pruebas existentes contra PostgreSQL 17 aislado de Testcontainers.
Se comprobó previamente su configuración de pruebas: ddl-auto=validate, Flyway
deshabilitado y sin conexión a bases existentes. No se ejecutaron migraciones
contra bases de la aplicación ni se tocaron volúmenes Docker existentes.

## Archivos de esta fase

- src/app/core/services/ficha-api.ts: servicio GET y proyección segura de documentos.
- src/app/features/casos/case-detail.ts, .html y nuevo .scss: ambas fichas compartidas.
- src/app/features/casos/case-detail.spec.ts: 23 pruebas nuevas.
- src/app/features/casos/registro/registrado.ts: conserva la ruta 3C usando la ficha.
- src/app/features/demandados/defendant-detail.ts: reutiliza la ficha.
- src/app/features/demandados/defendant-detail.html: plantilla simulada retirada.
- src/app/features/demandados/demandados.routes.ts: identifica la ficha individual.
- src/app/app.ts: excluye fichas reales del aviso de módulos simulados.
- src/app/app.spec.ts, features/auth/login.spec.ts y core/services/registro-api.spec.ts:
  adaptación de pruebas anteriores.
- FASE-3E.md y docs/3e-visual/: informe y evidencia.

## Riesgos, pendientes y siguiente paso

- Verificar manualmente con una sesión autorizada de la aplicación los dos tipos de
  ficha y datos reales. Los tests HTTP y capturas de prueba no sustituyen esa revisión.
- DocumentoDto sigue enviando ruta por HTTP: suprimirla en transporte necesita
  otra autorización para backend. La ficha no la muestra ni conserva.
- Documentos se solicitan por caso completo porque ese es el contrato existente.
  No hay paginación de historial/documentos; evaluar volumen antes de producción,
  junto con los límites de listado documentados en 3D.
- Descarga, carga de archivos, vinculación documento-actuación y cualquier auditoría
  adicional quedan fuera de 3E. Otros módulos todavía conservan su modo simulado.
- La auditoría de accesibilidad cubre los estados descritos, no certifica el producto
  completo ni incluye evaluación con lector de pantalla.

Recomendación: revisar este informe y las capturas, y realizar la comprobación
autenticada de ambas fichas. Detenerse aquí antes de 3F.

No se realizaron commits, push, despliegues, cambios de dependencias, secretos,
backend, base de datos, infraestructura ni permisos.
