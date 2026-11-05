# Bloque 2 · Etapa 1: consulta general de actuaciones

Fecha: 2026-11-05. Implementación exclusivamente frontend, pendiente de validación manual del usuario.

## Funcionalidades

- `/actuaciones`: GET real del listado autorizado; fecha, descripción, expediente identificado por sucursal + correlativo, alcance general/individual y demandado relacionado.
- `/actuaciones/:id`: GET real de la actuación y de sus relaciones; enlaces al expediente, al demandado y al historial existente de 3G.
- Búsqueda sin distinguir mayúsculas o acentos, filtros de expediente, demandado, alcance y fechas inclusivas; orden por fecha e ID, ascendente o descendente.
- Paginación local de 10, 25 o 50 registros. Los parámetros `q`, `casoId`, `demandadoId`, `alcance`, `desde`, `hasta`, `orden`, `page` y `size` representan el estado en la URL. El detalle conserva los parámetros para volver al listado.
- Tres consultas en bloque por carga del listado (`actuaciones`, `casos`, `demandados`), sin consultas individuales por fila. Los filtros locales no provocan nuevas consultas.
- Estados separados de carga, vacío, filtros sin coincidencias y error. Un fallo de relaciones tampoco se transforma en un listado vacío.
- Cancelación de lecturas al cambiar contexto y ocultación inmediata de datos de una identidad anterior, incluso antes de procesar su respuesta pendiente.
- Acceso al listado desde el menú, manteniendo el acceso existente a actuaciones por expediente.

El filtro por demandado es estricto: muestra solo actuaciones individuales de esa persona. No se confunde con `GET /api/actuaciones?demandadoId=…`, cuyo contrato de historial también incluye las actuaciones generales.

`/actuaciones/nuevo` y `/actuaciones/:id/editar` conservan las páginas de integración pendiente y los permisos existentes. No se ofrecen acciones de creación o edición en las páginas nuevas. El editor y los flujos de 3G no se modificaron.

## Archivos de código y pruebas

Modificados:

- `src/app/core/services/actuaciones-api.ts`: lectura del listado.
- `src/app/core/services/casos-consulta-api.ts`: lectura independiente de casos, reutilizada por su carga existente.
- `src/app/core/services/ficha-api.ts`: listado autorizado de demandados sin filtro obligatorio; conserva el filtro por expediente existente.
- `src/app/components/sidebar/sidebar.ts`: acceso a Actuaciones.
- `src/app/features/actuaciones/actuaciones.routes.ts`: listado y detalle reales; escritura pendiente.
- `src/app/features/auxiliary/integration-routes.spec.ts`: mantiene las expectativas de pendiente solo en las rutas que siguen pendientes.
- `src/app/app.spec.ts`: adapta los dobles de servicios a la consulta nueva dentro de la prueba de navegación general.

Agregados:

- `src/app/features/actuaciones/actuaciones-consulta.ts`: composición de consultas, resolución de relaciones, comprobaciones de alcance y estados de lectura. Sin caché entre identidades y sin datos financieros en el estado de presentación.
- `src/app/features/actuaciones/actuaciones-list.ts` y `.html`: listado y filtros de URL.
- `src/app/features/actuaciones/actuacion-detail.ts` y `.html`: detalle de solo lectura.
- `src/app/features/actuaciones/actuaciones-read.scss`: estilos compartidos de las dos páginas.
- `src/app/features/actuaciones/actuaciones-lectura.spec.ts`: pruebas de esta etapa.

Evidencia adicional: `docs/bloque2-etapa1/review.cjs`, `review.json` y cinco capturas PNG.

No se modificaron backend, PostgreSQL, autenticación, reglas financieras, permisos, dependencias ni infraestructura. No se ejecutaron migraciones, commits, push ni despliegues. Se conservaron los cambios locales previos.

## Verificación ejecutada

| Comprobación | Resultado |
| --- | --- |
| Suite frontend completa, ejecución final | **472 pruebas aprobadas en 20 archivos**, salida 0 |
| `pnpm build` | Correcta, producción, salida 0; carga inicial 303,59 kB |
| Pruebas de listado y detalle | HTTP controlado, relaciones en bloque, siete roles, ámbito de sucursal, correlativos iguales en distintas sucursales, búsqueda, filtros de URL, fechas, orden y paginación |
| Errores y respuestas tardías | Errores HTTP y de relaciones diferenciados de vacío; cancelación al cambiar ID; respuesta de una identidad anterior ocultada; reintento explícito |
| Recuperación de sesión | Session e interceptores reales con HTTP controlado; navegación inicial con `/me` pendiente conserva la URL y espera antes de consultar actuaciones |
| Chrome local, `/me` retrasado 500 ms | Listado, detalle, retorno con filtros y recargas correctos; una petición a `/me` por carga |
| Chrome local, alcance y permisos | Asistente recibe solo su sucursal; detalle ajeno no disponible; Gerencia general y Auditoria consultan globalmente; escritura sigue pendiente |
| Presentación | 1440 px y 390 px, sin desbordamiento horizontal de la página; tabla desplazable en móvil |
| axe-core 4.10.3 | Cero infracciones y cero comprobaciones incompletas en las cinco capturas; etiquetas WCAG 2 A/AA y WCAG 2.1 A/AA |
| Errores JavaScript en la revisión de navegador | Ninguno |

La primera ejecución específica encontró un doble de `CasosConsultaApi` que aún no tenía el método de listado; se actualizó la prueba de navegación. Las ejecuciones completas posteriores aprobaron, incluida la ejecución final con todas las pruebas nuevas.

Se utilizó un solo worker para evitar la contención ya observada en esta máquina, sin modificar límites de tiempo ni la configuración del repositorio. Desde `frontend`, PowerShell:

```powershell
$actuacionesTestConfig = Join-Path ([System.IO.Path]::GetTempPath()) 'ffdl-actuaciones-vitest.mjs'
Set-Content -LiteralPath $actuacionesTestConfig -Value 'export default { test: { maxWorkers: 1, fileParallelism: false } };' -Encoding utf8
pnpm test --watch=false --runner-config=$actuacionesTestConfig
pnpm build
```

## Capturas y reproducción

- [Listado escritorio](docs/bloque2-etapa1/listado-escritorio.png)
- [Listado móvil](docs/bloque2-etapa1/listado-movil.png)
- [Detalle escritorio](docs/bloque2-etapa1/detalle-escritorio.png)
- [Detalle móvil](docs/bloque2-etapa1/detalle-movil.png)
- [Error de consulta](docs/bloque2-etapa1/error-escritorio.png)
- [Resultados del navegador](docs/bloque2-etapa1/review.json)

Las capturas y verificaciones de navegador usan datos ficticios **exclusivamente en el script de prueba**, mediante interceptación HTTP de todas las peticiones a `/api/*`. La aplicación consume los endpoints reales y no incorpora esos datos ni utiliza MockStore. Estas capturas no constituyen una prueba autenticada contra Spring Boot ni una certificación completa de accesibilidad.

Desde la raíz, con la aplicación local en el puerto 4200:

```powershell
node frontend/docs/bloque2-etapa1/review.cjs
```

Para añadir axe, definir `AXE_SCRIPT` con la ruta a una copia local de `axe.min.js` antes de ejecutar el script. La comprobación ejecutada usó una copia temporal de axe-core 4.10.3, sin instalar dependencias en el proyecto. La carpeta de capturas se sobrescribe con cada ejecución.

## Limitaciones y validación manual pendiente

- La paginación es local: los endpoints devuelven arrays completos. El volumen de descarga crecerá con los registros autorizados.
- Un fallo en cualquiera de las consultas del listado impide presentar el conjunto como completo; se muestra error y reintento.
- La sucursal se identifica por su ID real. El autor se muestra mediante el ID devuelto por el backend; no se consulta el módulo de usuarios para resolver nombres.
- La consistencia de las relaciones se comprueba entre respuestas independientes. Un cambio concurrente que deje una relación sin resolver produce un error explícito y permite volver a consultar.
- La revisión autenticada contra Spring Boot y la validación en Firefox quedan pendientes con cuentas existentes autorizadas. No se crearon usuarios ni registros para prepararlas.

Comprobaciones manuales necesarias:

1. Con Spring Boot activo, iniciar sesión como Admin en Firefox. Abrir `/actuaciones`, contrastar filas con la respuesta de red y recargar varias veces; comprobar un solo `/me` y que no aparece una denegación incorrecta.
2. Aplicar búsqueda, expediente, demandado, alcance y fechas; cambiar orden, tamaño y página. Recargar, abrir un detalle y volver: deben conservarse los parámetros y resultados esperados.
3. Abrir directamente una actuación general y otra individual reales. Verificar fecha, descripción, expediente, demandado y enlaces a las fichas e historial existentes.
4. Repetir con usuario de sucursal: solo debe recibir datos de su sucursal. Un ID ajeno debe continuar rechazado por Spring Boot y no mostrar datos relacionados.
5. Comprobar Gerencia general y Auditoria: consulta global sin acciones de escritura nuevas.
6. Simular lentitud y desconexión en las herramientas del navegador: no debe aparecer un vacío falso. Restablecer conexión y reintentar; comprobar que una respuesta anterior no sustituye el contexto actual.
7. Verificar móvil o emulación a 390 px: filtros utilizables, desplazamiento horizontal de tabla y enlaces accesibles mediante teclado.
8. Confirmar que `/actuaciones/nuevo` y `/actuaciones/:id/editar` siguen pendientes, y que las actuaciones desde fichas conservan los flujos reales de 3G.

No avanzar a la segunda etapa hasta la revisión y aprobación del usuario.
