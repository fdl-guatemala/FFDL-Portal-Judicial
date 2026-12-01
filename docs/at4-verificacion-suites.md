# AT4 · Contratos y estabilidad de las pruebas

## Línea base después de AT1–AT3

| Suite completa | Resultado inicial |
| --- | --- |
| Backend, `mvnw.cmd -o verify` | 901 reportadas, 866 aprobadas, 35 omitidas por condiciones existentes, sin fallos |
| Angular, `ng test --watch=false` | 828 reportadas, 827 aprobadas y un fallo en la expectativa de un enlace directo a Roles |

La suite común de backend ya incluye los fixtures de documentos corregidos en
AT1, el cálculo financiero de AT2 y las expectativas de alta actualizadas en
AT3. Pasaron los contratos de multipart, categoría obligatoria, aislamiento de
sucursal, versión y auditoría. Los timeouts de catálogos eran intermitentes y
esta ejecución inicial no los reprodujo.

## Cambios de pruebas

- El menú se comprueba contra el recorrido vigente. El Admin ve «Usuarios y
  roles» en `/usuarios` y abre Roles desde su pestaña. Se conserva la
  cobertura de esa pestaña, del menú por rol y de la denegación de acceso
  directo a la edición de roles para usuarios sin permiso. Los guards, rutas
  y permisos de backend siguen siendo los vigentes.
- Los dos archivos de catálogos comparten una espera a `NavigationEnd`
  registrada antes de la interacción. En la prueba de cabecera se responden
  las solicitudes HTTP simuladas antes de esperar la estabilidad del
  fixture. En los guards se espera la apertura del diálogo mediante su
  callback. Se mantienen las comprobaciones de Atrás y Adelante, identidad
  de la cabecera, cancelación y confirmación, restricciones por rol y ETag.
  La duración máxima de las pruebas permanece igual.

## Verificación final del 1 de diciembre de 2026

| Suite completa | Resultado tras los cambios |
| --- | --- |
| Backend, `mvnw.cmd -o verify` sobre PostgreSQL 17.11 desechable | **866 aprobadas**, 35 omitidas por las condiciones previas, sin fallos ni errores |
| Angular, `ng test --watch=false` | **828 aprobadas** en 56 archivos, sin omisiones |
| Angular, compilación de producción | Correcta, con tres avisos SCSS preexistentes |

Los archivos de ejecución ordinaria quedan en `backend/target/at4-backend-base.log`,
`at4-backend-final.log`, `at4-angular-base.log`, `at4-angular-final.log` y
`at4-angular-build.log`.

## Laboratorios separados

- **Legacy.** El laboratorio aislado reutilizó los fixtures SQL, los
  testigos de instancia, las dos identidades JDBC y el arnés de Chrome.
  El PostgreSQL 17 se ejecutó en un contenedor desechable con acceso
  local y TLS temporal. Pasaron **81 pruebas** sin omisiones: 44 de
  persistencia, evaluación y purga, 29 de navegador, configuración,
  bloqueo y deriva, y 8 de contrato HTTP. Se retiró el contenedor al
  terminar. El ensayo físico de réplica del arnés nativo 3C.4D queda
  fuera de estas suites JUnit y requiere los clústeres portátiles del
  arnés.
- **H2B.** El laboratorio PostgreSQL 17 de Testcontainers pasó con 7A, 7B,
  7E y 7F habilitados en ese proceso de prueba. Ejecutó registro, importación,
  resolución de pendientes e integrantes con datos sintéticos.
- **Reportes.** Pasaron 12 pruebas, incluido Chrome contra Angular y Spring
  en puertos locales, planes PostgreSQL y exportación de carga. El escenario
  mixto procesó 49,984 filas y 499,860 celdas en 10,753 ms con pico observado
  de 635.7 MiB y heap máximo de 2,304 MiB. Son mediciones sintéticas.

Los resultados de laboratorio se guardaron en `backend/target/at4-h2b.log`,
`at4-reportes.log`, `at4-legacy-persistencia.log`,
`at4-legacy-navegador.log` y `at4-legacy-http.log`.

## Omisiones de la suite común

En la suite base, 27 omisiones corresponden a puertas de Legacy,
tres a Reportes y una a H2B. Los resultados de los laboratorios se
registran por separado. Las tres puertas históricas 2, 5A y 5F requieren
sus respectivos destinos JDBC sintéticos y quedan fuera de H2B. La
prueba que requiere un respaldo externo para reproducir la migración 008
queda omitida. La suite común sí ejecuta la comprobación sintética de
esa migración. Se conservan las condiciones y la cobertura existentes.

## Problema funcional pendiente

El escenario de revocación de Legacy 3E.3 reprodujo A08. Si la revocación
llega tras la última lectura de autorización y antes del commit
financiero, la operación aún puede confirmar con 201. Las peticiones
posteriores de la sesión revocada se deniegan. Corregir esa ventana
requiere acordar la garantía de revocación y cómo coordinar las dos
transacciones. El comportamiento queda documentado para esa fase.
[Hallazgo A08](auditoria-tecnica.md)
