# D5 — Validación integral del despliegue

Las pruebas de despliegue usan una instancia nueva de Docker Desktop con
`compose.yaml` y `compose.prod.yaml`. La capa exclusiva del ensayo asigna puertos
de loopback efímeros a Caddy. PostgreSQL, el directorio de documentos y los
volúmenes de Caddy se crean para el proyecto aleatorio D5. Maven ejecuta sus
integraciones en PostgreSQL efímeros de Testcontainers.

## Matriz de verificación

| Área | Evidencia |
| --- | --- |
| HTTPS y Angular | CA interna y nombre verificados por el cliente HTTPS, redirección 308, bundle y recarga de ruta. Chrome con un perfil nuevo completó el formulario de login y navegó por Expedientes, Reportes, Usuarios y Actuaciones. Se comprobó la recarga autenticada y se revisaron excepciones del navegador y respuestas 5xx de los flujos. |
| Autenticación y sesiones | Invitado y contraseña incorrecta 401. Login sin CSRF 403. Cookies `__Host-` con `Secure`, sesión con `HttpOnly` y `SameSite=Lax`. Se comprobó el cierre de sesión y la invalidación de la cookie anterior al reiniciar Spring Boot. |
| Roles y sucursales | Siete roles y ocho cuentas sintéticas en dos sucursales. Se comprobó lectura local y global, fichas de otra sucursal y denegación de escrituras a los roles de lectura. |
| Expedientes, demandados, grupos y actuaciones | Alta de expediente, vinculación de grupo nuevo y alta de demandado y actuación. Lectura de relaciones dentro del alcance y bloqueo de eliminación física. |
| Documentos | Carga multipart, rechazo de formato inválido 400, descarga byte a byte, bloqueo por sucursal y prohibición de eliminación física. |
| Catálogos, usuarios y auditoría | Consulta de estados y categorías. Alta de tipo de juicio por editor y eliminación por Admin. Alta de usuario por Admin, respuesta sin secretos y auditoría reservada a Admin. |
| Reportes Excel | Vista previa limitada a la sucursal, exportación XLSX con dos hojas y validación de entrada incorrecta 400. La suite de backend cubre contenidos, límites y auditoría de exportaciones. |
| Concurrencia | Dos PUT simultáneos con la misma versión devolvieron un 200 y un 409. La lectura posterior confirmó que se conservó el cambio ganador. Se comprobó el 404 de un identificador inexistente. |
| Legacy y H2B | Las rutas Legacy de preparación y consulta rechazaron solicitudes. H2B respondió 404 con `MIGRATION_DISABLED` a consulta y ejecución. Los conteos de lotes y expedientes quedaron iguales durante estos intentos. |
| Interrupción y reinicio | Con Spring Boot detenido, Caddy devolvió 502 para la API y sirvió Angular. El reinicio de los tres servicios conservó IDs, montajes y el documento. La sesión se renovó tras reiniciar Spring Boot. |
| Recreación | PostgreSQL, Spring Boot y Caddy recibieron IDs nuevos y terminaron `healthy`. Se conservaron montajes, CA de Caddy, expediente, cuenta y bytes del documento. |
| Estado operativo | Solo Caddy publicó puertos. Se verificó la separación de la red de PostgreSQL y la rotación `10m/3`. Los logs recientes del arranque final no mostraron errores críticos. Se observaron avisos del dialecto explícito de Hibernate y de formato, confianza interna y protocolos del listener HTTP de Caddy. |

## Pruebas y rendimiento

- Maven `verify`: 960 casos descubiertos, 920 aprobados, 40 omitidos por
  condiciones de sus fixtures y cero fallos o errores en la ejecución base.
- La ejecución complementaria aprobó 15 pruebas, ocho de ellas omitidas en
  la base. Incluyó registros H2B en Testcontainers, reportes en navegador y
  mediciones AT6, R3 y R5.3. Los 32 casos aún omitidos requieren fixtures
  especializados de Legacy o histórico, o un respaldo histórico específico.
- Angular: compilación de producción y 868 pruebas aprobadas en 58 archivos.
  Permanecen los tres avisos de presupuesto SCSS de Usuarios, Actuaciones y
  el detalle de expediente. El paquete inicial fue de 339,64 kB.
- La medición HTTPS usa 20 peticiones tras calentar cada ruta y el fixture D5
  pequeño. Sirve como referencia del entorno de laboratorio para repetir la
  comparación. Los resultados históricos de AT6 y R5.3 se midieron con otras
  cargas y condiciones.

| Ruta HTTPS después de recrear | Mediana | p95 |
| --- | ---: | ---: |
| Listado paginado de expedientes | 81 ms | 106 ms |
| Listado paginado de actuaciones | 29 ms | 79 ms |
| Catálogo de reportes | 37 ms | 73 ms |

La medición AT6 registró 6 consultas JPA para expedientes por sucursal y
globales, y 5 para documentos por sucursal. Sus medianas fueron 237, 664 y
151 ms. Las exportaciones R5.3 de 49.984 filas tardaron 17,00, 19,27 y 18,91 s
en sus tres modalidades, con picos de heap entre 586,8 y 679,1 MiB. Superaron
los 8,94–12,09 s de la referencia documentada. Repetir la medición en el mismo
host y bajo carga equivalente antes de atribuir la diferencia a una regresión.
En el fixture grande AT6, el listado global sin paginar de expedientes devolvió
20,3 MB y tardó 1.387 ms. La ruta paginada de 25 devolvió 4,5 kB en 44 ms.

## Corrección de despliegue

En la primera inicialización con un volumen vacío y las suites en ejecución,
PostgreSQL agotó los intentos de la sonda antes de habilitar TCP. El servidor
terminó de inicializar y la sonda volvió a funcionar. Se añadió
`start_period: 60s` en `compose.yaml` para dar tiempo a la fase de arranque y se
repitió la inicialización con otro volumen nuevo. Se conservó la consulta SQL
de salud y la dependencia `service_healthy`.

Docker puede reasignar un puerto publicado dinámicamente al reiniciar Caddy.
El cliente del ensayo vuelve a consultar el puerto, conserva su cookie para
comprobar el comportamiento de la sesión y valida de nuevo el certificado.
El despliegue con puertos fijos conserva su configuración.

## Veredictos

- **Laboratorio · GO.** La configuración Docker, las suites base y
  complementaria y el flujo HTTPS completaron sus verificaciones.
- **Producción · NO-GO.** Quedan pendientes el certificado institucional,
  DNS, red interna, VPN y firewall, así como dimensionamiento y repetición
  de pruebas de rendimiento en Ubuntu. También se mantiene pendiente la
  aprobación del origen, el destino externo y la política de respaldos
  operativos de D4.3.

## Reproducción

Desde PowerShell en la raíz, con Docker, Node.js 22 y Chrome:

```powershell
$d5 = Join-Path ([IO.Path]::GetTempPath()) ('webjudicial-d5-' + [guid]::NewGuid().ToString('N'))
node tools/d5/lab.mjs init $d5
node tools/d5/e2e.mjs $d5
node tools/d5/browser.mjs $d5
```

Si Chrome se instaló en otra ruta, configurar `D5_CHROME`. La comprobación TLS
primero verifica la CA y el nombre con Node. El navegador usa un perfil
temporal y una excepción limitada al SPKI del certificado que se acaba de
validar. El ensayo conserva los artefactos sintéticos y los dos proyectos
probados para inspección.

[Configuración de pruebas del backend](../backend/PRUEBAS.md) ·
[Línea base de rendimiento AT6](at6-rendimiento.md)
