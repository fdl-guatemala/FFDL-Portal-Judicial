# AT5 · Consolidación técnica

La referencia de comparación es [AT4](at4-verificacion-suites.md). Se
conservaron los contratos de AT1–AT3, incluidas la inmutabilidad de los
archivos, las fórmulas financieras, la incertidumbre del alta y la
auditoría de cambios efectivos.

## Cambios por hallazgo

| Hallazgo | Cambio y criterio |
| --- | --- |
| A17 | `LimitesReportes` enlaza un único cupo configurable, el global, con valor máximo de uno. Conserva `exportacionesSimultaneasPorUsuario` en el catálogo JSON como valor derivado del cupo global. La clave de configuración individual era redundante y deja de enlazarse. Se conserva el semáforo por proceso, la respuesta 429 al ocuparlo y los límites de memoria, tamaño y tiempo. |
| A18 | `FichaApi.expediente` reutiliza las lecturas del caso y del demandado y valida la pertenencia y la sucursal antes de solicitar datos relacionados. Ficha y editor mantienen su propio contexto y cancelación. `RegistroApi` llama a las lecturas existentes de `FichaApi`. La ficha usa `DocumentosApi.listar` y mantiene su lista permitida de metadatos. `ConfirmDialog` gestiona una sola respuesta pendiente y la cancela al destruirse. Los editores mantienen sus mensajes, revalidación de versión, recuperación, guardado y navegación. |
| A19 | `CatalogoListadoEstado` comparte la carga, cancelación, error, filtro y ajuste de página de Juzgados, Oficiales y ambos Tipos. Sus componentes conservan las rutas, los mensajes y las acciones de cada catálogo. Categorías de documentos y Estados conservan sus recorridos particulares. En Java, cada servicio sigue usando `CatalogoCondicion`, `CatalogoReferencias` y los controles de acceso existentes en el mismo orden. |
| A21 | Se separó la resolución de lecturas del editor, la respuesta modal y el estado del listado porque ya tenían varios consumidores con el mismo contrato. Se conservan juntos los pasos transaccionales del motor y del controlador H2B y el estado de selección y revisión de Excel. La extracción por tamaño no justificaba el riesgo de cambiar bloqueos, caducidad, recuperación o auditoría. `ConsultaReporte` sigue validando el contrato de consultas con los DTO y catálogos existentes. |
| A22 | Se retiraron `clearGroup`, cuatro imports sin lectura de Angular, el import Java sin uso de `DateTimeParseException`, listados JPA sin alcance y la búsqueda residual de categorías por nombre. El antiguo alta de documentos por DTO ya se había retirado en AT1. Las pruebas de autoría de actuaciones y documentos consultan el dato persistido mediante `JdbcTemplate` de prueba, sin filtrar la fila por el servicio autorizado. Se retiraron propiedades JWT sin consumidor de los fixtures modificados y se conservó la generación de JWT para pruebas negativas. |
| A23 | Se retiró `spring-boot-starter-security-oauth2-resource-server` de producción y se declaró `spring-security-oauth2-jose` con alcance de pruebas. Se retiró `spring-boot-starter-flyway-test` tras verificar sus tres dependencias. Flyway ya está declarado y el starter de pruebas JPA conserva los starters de pruebas general y JDBC. Actuator permanece por su contrato de monitorización. |

Los listados Java por dominio conservan sus controles de concurrencia,
ETag, referencias y auditoría. Las comprobaciones redundantes por diseño
antes y después de los bloqueos siguen en su sitio. El registro y los
editores mantienen sus validaciones de ruta y sus mensajes particulares.

Se actualizaron `README.md`, `AGENTS.md` y `docs/ESTADO_PROYECTO.md` para
reflejar las sesiones de servidor y la inicialización aislada de pruebas.
OAuth2, JOSE y Nimbus ya no aparecen en el JAR productivo. La
autenticación por sesión y el rechazo de Bearer siguen cubiertos por
`AuthSecurityTests`.

## Verificación del 1 de diciembre de 2026

- `mvnw.cmd -o verify` terminó correctamente con **866 pruebas aprobadas**,
  35 omisiones condicionadas y cero fallos. Coincide con AT4. El primer
  intento aprobó las mismas pruebas y encontró un bloqueo de Windows al
  reempaquetar el JAR abierto. La repetición usó una copia para el arranque.
- El JAR empaquetado arrancó en PostgreSQL 17.11 desechable desde una
  copia separada. CSRF devolvió 204 con cookie y Bearer devolvió 401.
  El informe de autoconfiguración confirmó que Flyway no cumplía la
  condición de activación y la base de prueba carecía de historial Flyway.
- Angular aprobó **828 pruebas** de 56 archivos, igual que AT4. El
  compilador TypeScript con `--noUnusedLocals` terminó sin errores.
  Angular compiló con los mismos tres avisos SCSS de AT4.
- Reportes aprobó **12 pruebas**, igual que AT4, con Chrome y PostgreSQL
  aislados. El escenario mixto conservó 49,984 filas y 499,860 celdas.
  Observó un pico de 664.1 MiB con un heap máximo de 2,304 MiB.
  AT4 observó 635.7 MiB en ese escenario sintético.

Los registros locales están en `backend/target/at5-backend-verificado.log`,
`at5-angular-final.log`, `at5-angular-build.log`, `at5-reportes.log`,
`at5-jar-smoke-final.log` y `at5-jar-final.txt`.

### Repetición aislada de Legacy y H2B

La autorización posterior limitó la repetición a los arneses de AT4,
con PostgreSQL desechable y datos sintéticos. Las suites comunes de
AT5 ya habían ejecutado sus pruebas de Legacy y planificación histórica.

- **Legacy.** Antes de cargar los fixtures, se verificó que el Docker
  local publicara el puerto nuevo solo en loopback, que los datos
  estuvieran en `tmpfs` y que el montaje de SQL fuera de solo lectura.
  La conexión JDBC se construyó con ese puerto y nombres aleatorios de
  bases de laboratorio. El arnés comprobó PostgreSQL 17, la identidad de
  la instancia y sus testigos. Usó TLS temporal y una copia de trabajo
  bajo `backend/target`.
- **H2B.** El arnés validó que Testcontainers publicara solo en
  `127.0.0.1`, usara un puerto distinto de 5432 y 5433 y conectara a una
  base nueva de PostgreSQL 17 con nombre aleatorio. Las comprobaciones
  se ejecutaron antes de instalar fixtures. El servidor se enlazó a
  loopback en un puerto asignado y con el perfil
  `historical-decisions-lab`. Flyway y el inicializador SQL de Spring
  permanecieron deshabilitados. Se repitió la combinación de AT4 y se
  aislaron las ramas 7A y 7B en ejecuciones adicionales, porque con 7F
  habilitado el arnés selecciona el recorrido de integrantes y
  resolución.

| Laboratorio | AT4 | Repetición AT5 |
| --- | --- | --- |
| Legacy · persistencia, evaluación y purga | 44 aprobadas | 44 aprobadas |
| Legacy · navegador, configuración, bloqueo y deriva | 29 aprobadas | 29 aprobadas |
| Legacy · HTTP | 8 aprobadas | 8 aprobadas |
| H2B · configuración combinada de AT4 | 1 aprobada | 1 aprobada |
| H2B · ramas 7A y 7B ejecutadas por separado | — | 2 aprobadas |

Las ejecuciones comparables conservaron los conteos de AT4, sin fallos,
errores ni omisiones. Legacy 3E.3 reprodujo las ocho observaciones de
AT4 sobre la ventana de revocación A08. Ninguna cambió en la repetición.
[Línea base y hallazgo pendiente](at4-verificacion-suites.md#problema-funcional-pendiente)

Se confirmó el retiro del contenedor Legacy y de los tres contenedores
PostgreSQL de H2B al finalizar. Los registros de la repetición están en
`backend/target/at5-legacy-setup.log`, `at5-legacy-persistencia.log`,
`at5-legacy-navegador.log`, `at5-legacy-http.log`, `at5-h2b.log`,
`at5-h2b-7a.log` y `at5-h2b-7b.log`.
