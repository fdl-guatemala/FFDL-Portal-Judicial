# Validación frontend final

Ejecutada sobre el código de trabajo tras recuperar las dependencias exactas del
lockfile y reanudar el servidor local. Sin cambios de versiones o scripts aprobados.

| Verificación | Resultado final |
|---|---|
| Formularios, contratos y filtros relacionados, 5 archivos | 165/165 aprobadas |
| Suite completa, 45 archivos | 728 aprobadas, 1 fallida, total 729 |
| Build de producción | Aprobado; advertencias de presupuesto SCSS existentes |
| Login en copia aislada con regla de fecha anterior | 18 aprobadas, la misma 1 fallida |
| Servidor local restaurado | HTTP 200 en localhost:4200 |

El fallo conservado es `login.spec.ts`, prueba «adapta menú y cabecera a identidad
real sin selector ficticio», línea 276: espera que exista el enlace `/roles` y
obtiene null. Es la misma aserción en la copia con los archivos funcionales de fecha
anteriores. Login y sidebar conservan sus cambios locales anteriores; no se cambia
su menú o permisos para hacer pasar la aserción.

La copia de contraste contiene los cinco archivos funcionales anteriores desde
HEAD: expediente-api.ts, registro-form.ts, edicion-form.ts, casos.config.ts y
case-summary.ts. El resto se copia del trabajo local, incluido el login existente.
Tiene su propio node_modules, package.json, lockfile y pnpm-workspace.yaml. No es
una comparación histórica completa del producto. Esta reproducción comprueba que
la aserción de `/roles` no depende del cambio de fecha opcional.

Una ejecución intermedia bajo carga registró adicionalmente un timeout de 5 segundos
en «protege borrador al salir de /casos/80», de actuaciones/actuacion-routes.spec.ts. Esa
prueba no se modificó, ni se aumentó su timeout. La repetición secuencial completa
no lo reprodujo: solo conserva el fallo del login. Se registra como intermitencia
observada, sin afirmar que se haya identificado su causa exacta.

Comandos ejecutados desde frontend:

```text
pnpm test --watch=false --include=src/app/features/casos/registro/registro.spec.ts --include=src/app/features/casos/registro/fecha-traslado-opcional.spec.ts --include=src/app/features/casos/edicion/record-editor.spec.ts --include=src/app/features/casos/case-summary.spec.ts --include=src/app/core/models/expediente-api.spec.ts
pnpm test --watch=false
pnpm build
```

Logs en backend/target/h2a1-stabilization:

- frontend-related-completed.log: 165 aprobadas.
- frontend-global-completed.log: 728 aprobadas / 1 fallida.
- frontend-build-completed.log: compilación aprobada.
- frontend-login-baseline-completed.log: 18 aprobadas / 1 fallida.

Las primeras ejecuciones bloqueadas por el sandbox y las interrumpidas por la
sincronización de dependencias no se contabilizan como exitosas. La recuperación
del entorno y la invariancia del lockfile se describen en el informe principal.
Las advertencias SCSS no se corrigieron modificando estilos fuera del alcance.

La compatibilidad se comprobó con HttpTestingController en Angular y una prueba
MockMvc del endpoint `/api/casos/registro-completo` en PostgreSQL aislado: fecha
null, presentación independiente y auditoría null. No se presenta como una prueba
de navegador contra datos reales ni como importación histórica ejecutada.
