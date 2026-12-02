# Frontend Angular

Frontend de webJudicial. Versiones y dependencias: `package.json` y
`pnpm-lock.yaml`. Usar pnpm 12.16.1 mediante Corepack y respetar
[AGENTS.md](AGENTS.md) y las [instrucciones del proyecto](../AGENTS.md).

Desde `frontend/`:

```bash
corepack pnpm install --frozen-lockfile
corepack pnpm start
```

El servidor de desarrollo escucha en `http://localhost:4200`. La configuración
`development` usa `proxy.conf.json`; iniciar el backend por separado según el
[README raíz](../README.md#backend). La autenticación, los permisos y la validación
real permanecen en Spring Boot.

## Compilación y pruebas

```bash
corepack pnpm build
corepack pnpm test --watch=false
```

La compilación genera `dist/`; la caché Angular y las dependencias instaladas no
se versionan. La salida puede regenerarse a partir del código y del lockfile.

Los recorridos E2E existentes se conservan en `docs/` y se ejecutan con sus arneses
Node/JUnit. No hay un target genérico `ng e2e` configurado. Consultar
[pruebas backend](../backend/PRUEBAS.md),
[laboratorio integral M4.5](../docs/m4.5-resultados.md#reproducción-y-evidencias) y
[verificación de asignación M4.6](../docs/m4.6-resultados.md#reproducción-y-evidencia).

La configuración `legacy-lab` solo prepara un build para laboratorios desechables;
no habilita una aplicación operativa. Las banderas y perfiles habituales deben
conservar sus valores desactivados hasta la aprobación correspondiente.

Documentación de referencia: [Angular CLI](https://angular.dev/tools/cli) y
[Vitest](https://vitest.dev/). No instalar ni actualizar dependencias para una
compilación normal si ya están disponibles.

## Interfaz vigente y restricciones de mantenimiento

La fuente obligatoria de diseño y las reglas compartidas están en
[AGENTS.md](AGENTS.md). Referencias técnicas: `case-summary.*`,
`expedientes-table.ts`, `PageHeader`, `FormField`, `ConfirmDialog`, `Pagination`,
`Loading` y `Message`. No duplicar sus estilos internos con `::ng-deep`.

| Pantalla | Marco oficial | Decisiones vigentes |
| --- | --- | --- |
| Panel de control | 24:29 | Tarjetas informativas sin acciones; barras relativas al máximo, no porcentaje de avance; conteos con formato visual; hasta cinco pendientes con enlaces reales. |
| Grupos | 26:2 | Enlaces a expedientes existentes; no agregar membresías o saldos inferidos, conteos ficticios ni acciones del prototipo que no estén implementadas. |
| Sucursales | 25:285 | Listado separado con sus permisos administrativos y correlativos; tablas con desplazamiento interno, sin introducir paginación inexistente. |
| Actuaciones, listado | 24:212 | General significa expediente completo, no crédito grupal. Filtros, orden, paginación y retorno mantienen el contrato de AT6.1. Enlaces de detalle/edición independientes del enlace de fila al expediente. |
| Actuaciones, editor | 26:242 | Mismo editor en página y fichas, asociaciones fijas en edición, autor original y versión; sin sustituir un borrador por una lectura posterior. |

Se conservan Inter y logotipos locales, foco visible, filas alternadas, hover
`#edf3fa`, reducción de movimiento, texto sin truncamiento y fechas sin cambios
de zona horaria. Las vistas móviles derivan de los marcos de escritorio mediante
layout adaptable y scroll propio de tabla; no usan posicionamiento absoluto
estructural. Campos/diálogos de actuaciones usan las clases opt-in
`actuation-field` y `actuation-confirm` de los componentes compartidos.

En edición de actuaciones, solo fecha y descripción cambian. Confirmación,
409, consulta explícita de versión, descarte, incertidumbre, historial y recuperación
tras un guardado confirmado se mantienen. Los errores de lectura posteriores al
éxito no autorizan reenviar POST/PUT. Autor, permisos y auditoría dependen de Spring.
No incorporar adjuntos de Figma sin contrato vigente: la vinculación documental
se rige por [AT1](../docs/at1-documentos-permisos.md) y no por el prototipo.

Pendientes funcionales conservados, sin corregirlos mediante cambios visuales:

- Panel: sus cinco consultas convierten errores en listas vacías; puede mostrar
  cero en fallos/carga y necesita una decisión separada sobre errores parciales.
- Sucursales: una carga inicial fallida puede mostrar simultáneamente error y
  mensaje de lista vacía. Grupos conserva estados de error/vacío separados.
- Completar validación autorizada contra backend real de estas pantallas,
  dispositivos físicos y lectores de pantalla. Las revisiones visuales anteriores
  con respuestas controladas no acreditan por sí solas persistencia ni seguridad.

Se conservan los arneses, capturas y resultados en `docs/`, incluidos
`docs/actuaciones-entrega1/`, y las pruebas de `control-panel`, Grupos, Sucursales
y Actuaciones. Las observaciones automáticas de contraste por solapamiento o
contenido desplazable requieren revisión humana; no constituyen certificación
integral de accesibilidad.
