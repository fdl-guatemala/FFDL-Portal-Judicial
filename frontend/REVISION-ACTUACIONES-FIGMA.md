# Revisión visual de /actuaciones

Fecha: 2026-11-05. Alcance: norma visual permanente y listado general de actuaciones. Pendiente de validación manual del usuario.

## Fuente oficial y persistencia

Se consultaron directamente el contexto, los estilos y el render del [marco 24:212 · 08 · Registro de actuaciones](https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA?node-id=24-212). La referencia de escritorio mide 1440 × 930. Las capturas de conversaciones no se utilizaron como fuente única.

`AGENTS.md`, sección 9, establece ahora el archivo oficial obligatorio, las salvaguardas funcionales y la verificación adaptable y accesible. `frontend/AGENTS.md` concreta el procedimiento y registra `/actuaciones → 24:212`. Las futuras pantallas deberán consultar sus propios marcos antes de modificarlas.

## Implementación

- Ruta de navegación, título «Actuaciones judiciales» a 29 px, subtítulo a 13 px e Inter existente.
- Márgenes, tarjeta de filtros blanca, bordes, radios, espaciados, cabecera de tabla de 45 px, filas alternas y pastillas de alcance basados en el marco.
- Tabla de siete columnas: Fecha, Alcance, Caso, Demandado, Descripción, Registrado por y Acción.
- Fecha `dd/MM/yyyy` solo para presentación: se conserva el ISO en datos, filtros y atributo `datetime`, sin convertir zonas horarias.
- Reutilización de `PageHeader`, `SearchBar` y `Pagination` mediante opciones compatibles. Las variantes nuevas se activan expresamente en el listado; los valores predeterminados de los demás módulos se conservan.
- CSS separado del detalle para evitar cambiar su apariencia mediante el archivo anteriormente compartido.
- Conservación de búsqueda inmediata, todos los filtros, parámetros URL, orden, paginación, enlaces y tres consultas en bloque. No se modificaron servicios HTTP.
- Corrección de accesibilidad limitada al listado: después de una navegación de filtros conserva el foco del control frente al enfoque del título que realiza `App`. La aplicación raíz no se modificó; no se restaura el foco si el componente fue destruido o el usuario lo movió a otro control.

## Adaptaciones deliberadas respecto a Figma

1. «General» sustituye a «Grupal» para conservar la distinción de negocio entre alcance y tipo de crédito.
2. «Registrado por» muestra el ID real recibido; no se inventan nombres ni roles del autor ni se consulta el módulo de usuarios.
3. Se conservan sucursal y correlativo para distinguir expedientes. En alcance general se indica «Todo el expediente».
4. Se conserva una segunda fila para expediente, demandado y orden. El marco solo muestra parte de los filtros funcionales. El filtrado continúa inmediato y «Limpiar filtros» realiza una acción real; no se añade un botón «Filtrar» decorativo.
5. Se conserva la paginación real aunque no figure en este marco. Las filas pueden crecer por descripciones o referencias reales, y no se limita el listado a las cinco filas de demostración del diseño.
6. No se añade «Registrar actuación»: creación y edición continúan pendientes. Tampoco se copian identidades de demostración, datos del prototipo ni el aviso «Prototipo · Datos ficticios».
7. El gris `#64748B` del marco no alcanza el contraste mínimo sobre `#F4F6FA`, según axe. La variante nueva utiliza `#617187` en textos secundarios sobre esos fondos. Azul `#00234B`, amarillo `#FFDE6A` y blanco `#FFFFFF` se conservan.
8. El marco consultado es de escritorio. Las presentaciones de 768 y 390 px son adaptaciones derivadas: filtros reorganizados y tabla desplazable con región identificada y accesible por teclado.
9. Las diferencias preexistentes del menú y cabecera compartidos se documentan, pero no se reorganizan aquí: identidad y cierre de sesión reales, rutas autorizadas y accesos existentes se conservan. Se reutiliza el logotipo local y su contenedor de 182 × 58 px; no se modifican recursos de marca.

## Archivos afectados

- `AGENTS.md` y `frontend/AGENTS.md`.
- `src/app/components/page-header/page-header.ts`.
- `src/app/components/search-bar/search-bar.ts`.
- `src/app/components/pagination/pagination.ts`.
- `src/app/features/actuaciones/actuaciones-list.ts`, `.html` y nuevo `.scss`.
- `src/app/features/actuaciones/actuaciones-lectura.spec.ts`.
- Este informe y `docs/actuaciones-figma/`: script, resultados JSON y seis capturas.

Se preservaron los cambios locales existentes. No se modificaron backend, PostgreSQL, permisos, autenticación, contratos, auditoría, concurrencia, reglas financieras ni dependencias. No se ejecutaron commits, push, migraciones ni despliegues. No se avanzó a otras pantallas ni a creación/edición.

## Verificación

- Regresión frontend completa final: **475 pruebas aprobadas en 20 archivos**, con un worker y sin alterar timeouts.
- Compilación de producción: `pnpm build`, correcta.
- Pruebas adicionales: presentación de fecha sin alterar ISO, columnas y autor real, reutilización de componentes, búsqueda y limpieza en URL sin HTTP adicional, y conservación del foco con `App` real.
- Chrome: búsqueda con teclado, Tab, foco visible, recarga con `/me` retrasado 500 ms, una recuperación por carga, filtros conservados al ir al detalle y volver, alcance de sucursal, lectores globales, errores y reintento.
- axe-core 4.10.3: cero infracciones y cero comprobaciones incompletas para etiquetas WCAG 2 A/AA y 2.1 A/AA en escritorio, tableta, móvil, carga, error y vacío. No sustituye la validación manual completa.
- Sin desbordamiento horizontal de la página ni excepciones JavaScript en esas comprobaciones. El desplazamiento horizontal necesario queda dentro de la tabla.

Para repetir la suite, desde `frontend`, en PowerShell:

```powershell
$figmaTestConfig = Join-Path ([System.IO.Path]::GetTempPath()) 'ffdl-actuaciones-vitest.mjs'
Set-Content -LiteralPath $figmaTestConfig -Value 'export default { test: { maxWorkers: 1, fileParallelism: false } };' -Encoding utf8
pnpm test --watch=false --runner-config=$figmaTestConfig
pnpm build
```

## Evidencia visual

- [Escritorio, 1440 px](docs/actuaciones-figma/listado-escritorio.png)
- [Tableta, 768 px](docs/actuaciones-figma/listado-tableta.png)
- [Móvil, 390 px](docs/actuaciones-figma/listado-movil.png)
- [Carga](docs/actuaciones-figma/cargando-escritorio.png)
- [Error](docs/actuaciones-figma/error-escritorio.png)
- [Vacío por filtros](docs/actuaciones-figma/vacio-escritorio.png)
- [Resultado del navegador y axe](docs/actuaciones-figma/review.json)

Las capturas usan respuestas HTTP interceptadas exclusivamente en el script de prueba. No son datos de producción ni datos importados desde Figma. La aplicación mantiene sus consultas a Spring Boot y no incorpora mocks nuevos.

Para reproducirlas desde la raíz, con el frontend local en 4200:

```powershell
# Opcional: apuntar AXE_SCRIPT a una copia local de axe.min.js para incluir axe.
node frontend/docs/actuaciones-figma/review.cjs
```

La ejecución verificada utilizó una copia temporal de axe-core 4.10.3; no se instalaron dependencias en el proyecto.

## Validación manual pendiente

En Firefox y con una cuenta real de Spring Boot: revisar la correspondencia visual con 24:212, escribir varias palabras sin perder foco, usar Tab, combinar filtros, cambiar página/tamaño, recargar, abrir detalle y volver. Repetir con usuario de sucursal y lector global, y revisar carga lenta, desconexión y vacío real.

Las comprobaciones autenticadas de navegador de este informe son con HTTP interceptado. No se afirma una nueva comprobación autenticada contra Spring Boot. La validación visual del usuario y las demás pantallas quedan pendientes de autorización independiente.
