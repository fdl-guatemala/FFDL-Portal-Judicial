# Estabilización H2A.1 — pruebas, frontend y propuesta de mora

17 de noviembre de 2026. Se conservaron los cambios locales. No se importaron
expedientes/actuaciones, no se modificaron saldos o Excel, no se ejecutaron macros,
no se aplicaron nuevas migraciones locales y no se inició H2B. Los importadores
siguen desactivados por defecto y exclusivamente DRY-RUN.

## Clasificación comprobada de los 8 fallos y 17 errores

Se leyeron los tres XML completos de Surefire que contenían las 25 incidencias,
además de los informes TXT y log global. Se conservó su evidencia en target antes
de repetir las pruebas. Cada prueba parametrizada tiene identidad clase + nombre
incluyendo su índice, no se agruparon como si fueran una sola incidencia.

Para comprobar procedencia se preparó una copia aislada del backend actual y del
DDL, conservando el resto de código local, y se repusieron únicamente Caso.java,
CasoDto.java, CasoService.java y DB_judicial.sql anteriores a H2A.1 desde HEAD
`399095f5793cb73f084c6d8fdca30994998e69f8`. El diff previo de esos archivos solo
contenía el cambio de nulabilidad y auditoría de H2A.1. No se restauraron archivos
del directorio de trabajo ni se usó reset/stash. Es un contraste controlado de
H2A.1, no la afirmación de haber ejecutado una copia histórica completa del producto.

Se ejecutaron en esa copia AutorizacionSucursalTests, VersionesModulosTests y
MigracionVersionesModulosTests, usando PostgreSQL aislado de Testcontainers y
propiedad temporal de almacenamiento de documentos. Resultado: **153 pruebas,
8 fallos y 17 errores**. Las 25 pruebas fallan con el mismo tipo y primer mensaje
que en la entrega anterior y en la suite actual.

| Causa comprobada | Fallos | Errores |
|---|---:|---:|
| Categoría nula al leer documentos de fixtures | 0 | 15 |
| Fixtures de migración sin categoria_id obligatorio | 0 | 2 |
| Expectativas del contrato HTTP de documentos | 6 | 0 |
| Expectativa de estado HTTP en operación de grupo | 1 | 0 |
| Validación/expectativa de nombre de grupo | 1 | 0 |
| Total | 8 | 17 |

**0 de estas 25 incidencias fueron introducidas por H2A.1.** Por la restricción
de corregir solo regresiones comprobadas, no se cambiaron esos servicios, permisos,
fixtures o aserciones para hacer desaparecer sus errores. Continúan pendientes.

[Inventario individual de los 25 resultados](docs/historico-h2a.1/estabilizacion/INCIDENCIAS-PRUEBAS.md)
y [CSV con mensajes antes/después](docs/historico-h2a.1/estabilizacion/incidencias-suite.csv).

## Frontend adaptado a la fecha opcional

Se revisaron AGENTS.md raíz y frontend. Los cambios son de contrato y validación;
no se rediseñaron pantallas, estilos, estructura o componentes visuales.

- CasoDto declara `fechaTrasladoJuridico: string | null`; los contratos derivados
  de alta/edición heredan esa nulabilidad.
- El formulario compartido de registro/edición conserva el validador de fechas
  presentes e invalida fechas imposibles, texto y formatos ambiguos; quita solo
  Validators.required del traslado. La configuración compartida indica required=false.
- El payload convierte el campo vacío a null. No utiliza fechas actuales, de
  presentación o por defecto. `fillCase` muestra un null del backend como entrada
  vacía, preservando null al guardar; permite completarlo o volver a vaciarlo.
- Los filtros por fecha excluyen casos sin fecha si existe un límite de fecha;
  sin esos límites los casos siguen visibles. Se evita comparar el texto "null"
  como si fuera una fecha. No se alteraron los otros filtros ni permisos.

Pruebas agregadas cubren ausencia, fecha válida/inválida, presentación independiente,
precarga null, completar/borrar, relaciones y versiones conservadas, POST del
registro completo y PUT de edición con null, y filtros. Se agregó además una prueba
HTTP real del registro completo en PostgreSQL aislado: responde 201 y audita null.

Se ajustaron dos expectativas antiguas por el contrato aprobado: el tipo de fecha
acepta null y la prueba de formulario inválido usa `2026-02-30` en lugar de vacío,
que ahora es válido. No se eliminó la comprobación de que una fecha inválida impide
guardar. Ninguna de las 25 pruebas fallidas backend se alteró.

## Resultados de verificación

Backend relacionado: **115 pruebas aprobadas, 0 fallos, 0 errores, BUILD SUCCESS**.
Incluye las 114 anteriores y el nuevo contrato HTTP de registro completo con null.

Backend global final: **597 pruebas, 8 fallos, 17 errores**. Es la misma lista de
25 incidencias reproducidas en el contraste anterior; el test adicional explica
el aumento desde 596. La suite global no está verde.

Comandos, usando Maven 3.10.0 instalado, Java 25 y repositorio local existente:

```text
mvn -o -Dapp.documentos.storage-path=target/h2a1-test-document-storage -Dtest=Historical*Tests,CorrelativoProposalTests,FechaTrasladoOpcional*,CasoServiceTests,SolicitudesPresentacionTests,ConcurrenciaTests verify
mvn -o -Dapp.documentos.storage-path=target/h2a1-test-document-storage verify
```

La propiedad de documentos es exclusiva de estas ejecuciones: evita el fallo de
arranque ya documentado; no cambia su configuración permanente. Los tests no usan
webjudicial local. Los resultados backend están en target/h2a1-stabilization/
related-final-with-contract.log, global-final-with-contract.log y baseline.log.

Frontend relacionado, cinco archivos de contratos/formularios/filtros:
**165 pruebas aprobadas**. Se ejecutaron con `pnpm test --watch=false --include=...`.
El build de producción `pnpm build` compila los contratos con nulabilidad.
Los resultados finales completos se registran en
docs/historico-h2a.1/estabilizacion/VALIDACION-FRONTEND.md.

El fallo del menú `/roles` en login se reprodujo también en una copia aislada con
los cinco archivos funcionales de fecha anteriores: **19 pruebas, 18 aprobadas y
la misma aserción fallida**. Se conservó el login y los cambios locales de sidebar;
no se cambiaron permisos o menú para ocultar la discrepancia. Esta reproducción
usa instalación propia de dependencias, sin compartir node_modules con el proyecto.

## Incidencia y recuperación del entorno de verificación

La primera copia frontend compartía node_modules mediante junction. pnpm detectó
el cambio de ruta e intentó resincronizar; esto dejó dependencias incompletas.
Se retiró solo la junction creada para esta comprobación y se restauraron paquetes
desde el lockfile congelado, con los scripts aprobados ya existentes del proyecto.
Un ng serve previo retenía Sass en Windows: se verificaron su comando, hijos de
este proyecto y puerto 4200; se detuvo y reinició el mismo ng serve en oculto tras
la recuperación. El servidor volvió a responder HTTP 200 en el puerto original.
No se modificaron package.json, pnpm-lock.yaml ni pnpm-workspace.yaml.

SHA-256 del lockfile antes y después:
`79B41B18D65D9CF6CD2F2299820DC1B840DB18D2563CF724FEFDF2918E56A2F5`.
Las copias posteriores usan dependencias propias. Las pruebas interrumpidas por
ese incidente no se presentan como aprobadas. Una ejecución global concurrente
registró además timeout en navegación; se documentan las repeticiones en el informe
frontend final, sin aumentar timeouts ni cambiar esa prueba para ocultarlo.

## Mora: impacto potencial, ninguna conversión aplicada

35 valores de mora en 35 expedientes. Comparación HALF_UP a dos decimales:

| Indicador de mora | Diferencia |
|---|---:|
| Máxima diferencia individual absoluta | 0.004971 |
| Acumulada con signo | -0.004728629998961 |
| Acumulada absoluta | 0.076986370000539 |

Hay 16 candidatos mayores y 19 menores. El saldo, las costas y el total originales
se contrastaron con las expresiones explícitas del libro y sus cachés, sin evaluar
fórmulas arbitrarias. La cadena incluye costas calculadas sobre saldo + cobranza:
no se debe estimar todo el impacto del total usando únicamente el delta de mora.

Manteniendo costas, el escenario afecta dos totales visibles en +0.01 y -0.01.
Siguiendo la cadena explícita del libro, cuatro totales visibles podrían cambiar
(tres +0.01 y uno -0.01), efecto visible neto **+0.02**, aunque el cambio exacto
acumulado de esa cadena es -0.0052014929988571. Son escenarios diferentes y no
reglas de negocio aprobadas. No se modificó el cálculo financiero de la aplicación.

[Propuesta financiera, metodología, diferencias por origen y riesgos](docs/historico-h2a.1/estabilizacion/MORA-PROPUESTA.md).
Se propone conservar originales y mantener revisión hasta aprobar explícitamente
la precisión, redondeo y autoridad de costas/totales. No se aplicó conversión a
estos 35 ni a los siete residuos de capital/gastos. No se habilitó persistencia.

## Archivos de esta estabilización

Modificados en frontend: core/models/expediente-api.ts y su spec;
features/casos/registro/registro-form.ts y registro.spec.ts;
features/casos/edicion/edicion-form.ts y record-editor.spec.ts;
features/casos/casos.config.ts; case-summary.ts y su spec.
Nuevo: registro/fecha-traslado-opcional.spec.ts.

Backend: se agregó una prueba a FechaTrasladoOpcionalHttpTests.java; no se cambió
implementación funcional backend, migraciones o cálculos. Nueva herramienta offline
tools/HistoricalMoraImpact.java. Nuevos informes bajo docs/historico-h2a.1/estabilizacion/
y este documento; referencias agregadas a HISTORICO-H2A.1.md.
Las copias de contraste y logs están bajo target y no son producto desplegable.
Los importes originales se mantienen solo en el archivo privado externo descrito
en el informe financiero, sin copiar Excel al repositorio.

## Riesgos, reversión y pendientes

La suite global conserva problemas anteriores de documentos/grupos; no afirmar
estabilidad global ni ocultarlos. Los tests frontend usan transporte simulado,
complementado por MockMvc/PostgreSQL aislado del mismo endpoint. No se ejecutó un
recorrido navegador real con importes o expedientes históricos importados.

Revertir solo esta estabilización: retirar las modificaciones puntuales de fecha
en el frontend y sus pruebas nuevas/ajustadas, la prueba HTTP agregada, herramienta
y documentación nueva, revisando cambios posteriores. Conservar trabajo previo en
registro.spec.ts y record-editor.spec.ts; no restaurar archivos completos ni usar
reset/stash. Conservar la migración 007 y la fecha opcional del backend: no aplicar
SET NOT NULL para revertir únicamente esta tarea. No hay Excel o saldos que restaurar.

Pendientes para autorización separada: corrección de fallos anteriores, decisión
financiera sobre las dos alternativas de totales y revisión de las fichas/identidades.
No iniciar H2B ni habilitar importación real con base en este diagnóstico.
