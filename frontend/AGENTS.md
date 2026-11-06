## Referencia visual obligatoria de FFDL

Aplicar la fuente visual oficial y las salvaguardas de la sección 9 de `../AGENTS.md`:
https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL-%7C-Portal-Judicial-%E2%80%94-Propuesta-de-interfaz?node-id=0-1&p=f

Antes de cualquier cambio visual:

1. Identificar y consultar el marco correspondiente directamente en Figma, con su contexto y render; no trabajar únicamente desde capturas de conversaciones.
2. Inspeccionar componentes, estilos, tipografía y recursos existentes para reutilizarlos con Angular y SCSS. Conservar `#00234B`, `#FFDE6A` y `#FFFFFF`, y la tipografía del diseño.
3. Mantener conexiones reales, filtros, permisos, autenticación y concurrencia. No importar datos ficticios ni activar funciones pendientes del prototipo.
4. Documentar las adaptaciones necesarias para funcionalidades reales ausentes en Figma y para diferencias entre el prototipo y los contratos del backend.
5. Comparar el resultado con el marco en navegador, incluyendo escritorio, tableta, móvil, teclado, contraste y estados de carga, error y vacío. Si no hay referencia móvil, documentar la adaptación derivada.

Marcos comprobados para iniciar cada revisión (consultar nuevamente al modificar la pantalla):

| Ruta | Marco oficial |
| --- | --- |
| `/actuaciones` | `24:212` · «08 · Registro de actuaciones» |
| `/actuaciones/nuevo` | `26:242` · «16 · Registrar actuación» |
| `/actuaciones/:id/editar` | Adaptación de `26:242`; conserva asociaciones y utiliza `ActuacionEditor` |

Las demás pantallas deben utilizar sus respectivos marcos, identificados antes de implementarlas. No extender automáticamente una revisión a otros módulos.

## Coherencia visual e interactividad

«Resumen de expedientes» es la referencia técnica para futuras tablas y
listados: revisar `src/app/features/casos/case-summary.*` y
`src/app/features/casos/components/expedientes-table.ts` antes de implementar
hover, filas clicables, botones, tablas y encabezados, filtros, espaciado,
colores, foco y adaptación responsive. Reutilizar primero los componentes
y estilos Angular compartidos; evitar variantes visuales innecesarias.
Conservar el mismo hover, transición y respeto de movimiento reducido,
las filas alternadas, la navegación accesible y las acciones independientes.
Figma sigue gobernando el diseño propio de cada pantalla; esta referencia
técnica asegura su coherencia con la aplicación existente. No modificar
otras pantallas únicamente para aplicar un ajuste local.

## Permisos efectivos

Aplicar la matriz vigente de `../AGENTS.md`: Asistente y Asesor legal
crean, consultan y modifican en su sucursal; Gerente de sucursal solo
consulta en su sucursal; Gerencia general, Auditoria y Jefe de operaciones
solo consultan globalmente. Conservar las operaciones exclusivas de Admin.
La creación de grupos para los dos editores utiliza un caso de su sucursal;
no habilitar creación independiente ni traslados. No habilitar eliminación
física de casos, demandados, actuaciones, documentos o grupos.

Los guards deben esperar `/api/auth/me` y usar el rol efectivo. La vista
previa siempre es de solo lectura y permite `/demandados/:id` autorizado,
incluidos acceso directo y recarga. Mantener revisión de contexto,
cancelación de respuestas antiguas y sincronización entre pestañas.
La seguridad efectiva también debe verificarse por HTTP y en servicios.

You are an expert in TypeScript, Angular, and scalable web application development. You write functional, maintainable, performant, and accessible code following Angular and TypeScript best practices.

## TypeScript Best Practices

- Use strict type checking
- Prefer type inference when the type is obvious
- Avoid the `any` type; use `unknown` when type is uncertain

## Angular Best Practices

- Always use standalone components over NgModules
- Must NOT set `standalone: true` inside Angular decorators. It's the default in Angular v20+.
- Do NOT set `changeDetection: ChangeDetectionStrategy.OnPush` explicitly. `OnPush` is the default in Angular v22+.
- Use signals for state management
- Implement lazy loading for feature routes
- Do NOT use the `@HostBinding` and `@HostListener` decorators. Put host bindings inside the `host` object of the `@Component` or `@Directive` decorator instead
- Use `NgOptimizedImage` for all static images.
  - `NgOptimizedImage` does not work for inline base64 images.

## Accessibility Requirements

- It MUST pass all AXE checks.
- It MUST follow all WCAG AA minimums, including focus management, color contrast, and ARIA attributes.

## Components

- Keep components small and focused on a single responsibility
- Use `input()` and `output()` functions instead of decorators
- Use `model()` for two-way bound properties with `[(prop)]` syntax instead of pairing `input()` with `output()`
- Use `computed()` for derived state
- Use `linkedSignal()` for state derived from multiple reactive sources that must stay synchronized
- Prefer inline templates for small components
- Prefer Signal Forms (`@angular/forms/signals`) for new forms. They are stable in Angular v22+ and provide signal-based state, type-safe field access, and schema-based validation
- When not using Signal Forms, prefer Reactive forms instead of Template-driven ones
- Do NOT use `ngClass`, use `class` bindings instead
- Do NOT use `ngStyle`, use `style` bindings instead
- Do NOT import `CommonModule`, import only the directives and pipes the template uses, such as `AsyncPipe` or `DatePipe`
- When using external templates/styles, use paths relative to the component TS file.

## State Management

- Use signals for local component state
- Use `computed()` for derived state
- Keep state transformations pure and predictable
- Do NOT use `mutate` on signals, use `update` or `set` instead

## Templates

- Keep templates simple and avoid complex logic
- Use native control flow (`@if`, `@for`, `@switch`) instead of `*ngIf`, `*ngFor`, `*ngSwitch`
- Use the async pipe to handle observables
- Do not assume globals like (`new Date()`) are available.

## Services

- Design services around a single responsibility
- Use the `providedIn: 'root'` option for singleton services
- Prefer the `@Service` decorator over `@Injectable({providedIn: 'root'})` for new singleton services (Angular v22+)
- Use the `inject()` function instead of constructor injection
