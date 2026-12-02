# Estado técnico de webJudicial

> Registro histórico de las revisiones indicadas en cada sección; no describe
> todo el estado actual. Para instalación y contratos vigentes, usar
> [el índice](README.md), [M4.6](m4.6-resultados.md) y las guías por dominio.
> Se conserva por su inventario, decisiones y evidencia de estado previo.


## Actualización 01/12/2026 · Cierre AT8

La auditoría técnica cerró con 18 hallazgos corregidos, seis mitigados,
uno pendiente y uno aceptado justificadamente. La matriz A01–A26, las
verificaciones y métricas consolidadas y los pendientes priorizados se
mantienen en el [informe de cierre AT8](at8-cierre-auditoria.md).

La repetición general aprobó 875 pruebas de backend y 829 de Angular.
El ensayo aislado de inicialización aprobó las 14 comprobaciones del esquema,
catálogos y privilegios.

M4 sigue pendiente. Legacy y H2B conservan su configuración operativa
desactivada. El esquema consolidado de `database/schema.sql` y
`database/data.sql` es la referencia para instalaciones nuevas. La
sustitución de la base de desarrollo sigue **NO-GO** hasta conciliar estructura,
catálogos y privilegios, y completar los requisitos de cambio y reversión.
[Informe del esquema](schema-consolidation-report.md#diferencias-de-la-base-de-desarrollo)

## Actualización 03/11/2026 — Fase 2C

Actuaciones, documentos y usuarios incorporan @Version Long y versión esperada
en PUT. DELETE de usuarios exige `?version=`. Se conservan permisos, bloqueos,
auditoría transaccional y protección del último Admin. Nueva migración manual 002
creada; NO aplicada a bases existentes. SQL inicial actualizado para bases nuevas.
Verificación final `mvnw.cmd -o verify`: **BUILD SUCCESS**, 339 pruebas, 0 fallos,
0 errores y 0 omitidas (03/11/2026, 07:43). Incluye 34 casos nuevos y la regresión
completa; integración y migraciones exclusivamente en PostgreSQL temporal de
Testcontainers. Registro: `backend/target/fase2c-verify-final.log`.
Detalles y archivos modificados: [concurrencia](../backend/CONCURRENCIA.md).
Angular, integración externa y reglas judiciales pendientes permanecen fuera del alcance.

## Actualización 03/11/2026 — Fase 2B.2

Implementada la conservación de al menos un Admin activo en UsuarioService con
bloqueo pesimista del rol Admin y validación antes de auditar. Se permiten cambios
propios si queda otro Admin y se conserva la prohibición de autoeliminación.
El catálogo rechaza renombrar Admin. Sin cambios de esquema, frontend, bootstrap,
DevSeed ni validaciones JWT. Pruebas añadidas de concurrencia, auditoría y rollback.
Verificación final: `mvnw.cmd -o verify` con **BUILD SUCCESS**, 305 pruebas,
0 fallos, 0 errores y 0 omitidas (03/11/2026, 03:09). Incluye 21 casos nuevos
y regresión completa, con integración en PostgreSQL 17 de Testcontainers.
Detalles: [último Admin activo](ultimo-admin-activo.md).
El informe del 30/10/2026 que sigue es histórico.


Fecha de revisión: 30/10/2026. Alcance: copia local, código, configuración, reportes y PostgreSQL en lectura.
Único archivo creado/modificado en esta revisión: `ESTADO_PROYECTO.md`. No se arrancó la aplicación ni se ejecutaron seeds, migraciones o pruebas.
Convenciones: **IMPLEMENTADO** = existe código; **PROBADO** = evidencia histórica de pruebas aprobadas; **PARCIAL** = alcance incompleto; **PENDIENTE** = no implementado o sin aprobación. PROBADO no significa apto para producción.
Para abreviar rutas: **SRC** = `backend/src/main/java/com/ffdl/webjudicial`; **TEST** = `backend/src/test/java/com/ffdl/webjudicial`. Todas las rutas son relativas a la raíz del proyecto.

## 1. INFORMACIÓN GENERAL

- Objetivo observable: gestionar expedientes judiciales de FFDL por sucursal, con demandados, actuaciones, seguimiento, metadatos documentales y trazabilidad. No es un motor de decisiones jurídicas.
- Arquitectura: monolito REST Spring Boot; módulos por dominio, con `controller`, `dto`, `service`, `repository`, `entity`. JPA/PostgreSQL; autorización HTTP y delimitación de acceso en servicios/repositorios.
- Módulos: `auth`, `usuarios`, `roles`, `sucursales`, `casos`, `grupos`, `demandados`, `actuaciones`, `documentos`, `auditoria`, `estados`, `tiposjuicio`, `tiposgarantia`, `oficiales`; `config` y `dev` son transversales.
- Backend: **IMPLEMENTADO / PROBADO históricamente**, con las limitaciones indicadas más adelante. Entrada: `SRC/WebjudicialApplication.java`.
- Frontend: **PENDIENTE en esta copia**. No existen `package.json`, `angular.json`, fuentes de interfaz ni pruebas de navegador. La mención de Angular en documentación no prueba una implementación disponible.
- Git: el ejecutable fue localizado, pero `git status --short` y `git branch --show-current` responden «not a git repository». No hay `.git` en raíz ni en `backend`/`database`; rama, commit y cambios locales frente a una base son **no verificables**.

| Componente | Versión/evidencia |
| --- | --- |
| Java | Objetivo 25 en `backend/pom.xml`; reportes históricos: 25.0.5.0.3 |
| Spring Boot | 4.1.2; artefacto `com.ffdl:webjudicial:0.0.1-SNAPSHOT` |
| Maven | Distribución 3.10.0; wrapper 3.3.4 en `backend/.mvn/wrapper/maven-wrapper.properties` |
| PostgreSQL | Imagen `postgres:17-alpine`; servidor consultado: 17.11 |
| Persistencia/web | Spring Data JPA/Hibernate, MVC, Validation, driver PostgreSQL; versiones subordinadas al BOM de Boot |
| Seguridad | Spring Security, sesiones del servidor con cookies y CSRF, BCrypt |
| Otros | Actuator, DevTools; Flyway y soporte PostgreSQL declarados, pero migración deshabilitada |
| Pruebas | JUnit Jupiter/parametrizadas, Mockito, AssertJ, MockMvc y utilidades de Spring Boot |

No hay dependencias de Angular, MySQL, FoxPro, almacenamiento externo, OpenAPI, Testcontainers o JaCoCo en el POM revisado.

## 2. BASE DE DATOS

**Consulta actual de lectura:** `BEGIN READ ONLY`, catálogos y agregados, `COMMIT`; sin escrituras. Se verificaron las 13 tablas públicas y los catálogos de roles/estados. La descripción estructural siguiente procede de `database/DB_judicial.sql` y las entidades; no sustituye una auditoría exhaustiva de todas las restricciones del servidor.

| Tabla | Propósito y relaciones principales |
| --- | --- |
| `sucursales` | Catálogo de oficinas; código único; referencia de casos y usuarios |
| `roles` | Nombres únicos de roles de usuarios; siete iniciales en SQL |
| `estados` | Nombre único y `es_final`; referencia opcional de casos |
| `tipos_juicio` | Catálogo de tipos de juicio; nombre único |
| `tipos_garantia` | Catálogo de garantías; nombre único |
| `oficiales` | Catálogo de oficiales; nombre único |
| `grupos` | Código único y nombre; vinculación opcional y única desde casos |
| `usuarios` | Correo único, hash, rol obligatorio, sucursal opcional, activo y fecha de creación |
| `casos` | Sucursal obligatoria, correlativo, grupo y catálogos opcionales, fechas e indicadores |
| `demandados` | Caso obligatorio, nombre, importes `numeric(12,2)` y referencias de origen |
| `actuaciones` | Caso, fecha, descripción y autor obligatorios; demandado opcional |
| `documentos` | Caso, ruta, nombre, tipo, tamaño y autor; demandado opcional; solo metadatos |
| `auditoria` | Actor obligatorio, acción, tabla, ID del registro y JSONB anterior/nuevo; fecha |

- PK por identidad: enteros, salvo auditoría con `bigint`. No se declaran cascadas de eliminación en el SQL.
- Casos: `UNIQUE(sucursal_id, correlativo)` y `UNIQUE(grupo_id)`; permiten repetir correlativo entre sucursales. Grupo es opcional, un grupo no se comparte entre casos.
- FK de casos a sucursales/grupos/catálogos; demandados a casos; actuaciones/documentos a casos, demandados y usuarios; auditoría a usuarios.
- Importes de demandados: varios `CHECK >= 0`; `saldo_sistema` no tiene esa restricción. Tamaño documental: positivo. Correlativo positivo se valida en DTO, no mediante CHECK SQL.
- No existe FK compuesta que garantice que el demandado y la actuación/documento pertenecen al mismo caso: se comprueba en Service. `auditoria.registro_id` no tiene FK polimórfica al registro auditado.
- Índices sobre estado/traslado/grupo de casos, caso/nombre de demandados, caso/fecha de actuaciones, relaciones documentales y tabla/registro de auditoría.
- Hibernate: `ddl-auto=validate`, `open-in-view=false`; no crea ni actualiza tablas. `actualizadoEn` usa `@UpdateTimestamp`; el SQL tiene valor por defecto, sin trigger de actualización declarado.
- Flyway permanece deshabilitado por defecto. Los scripts versionados están en `database/migrations/` y su ejecución es controlada. El SQL inicial se usa en una base nueva.
- Docker Compose ejecuta únicamente PostgreSQL, con volumen `postgres_data`, inicialización SQL montada en lectura y puerto limitado a loopback. Volúmenes existentes no reciben nuevas estructuras automáticamente.
- Riesgos: evolución manual del esquema, ausencia de control de concurrencia explícito y divergencia potencial entre esquema de entidad y SQL. `ddl-auto=validate` no equivale a verificar toda la integridad de negocio.

## 3. AUTENTICACIÓN Y AUTORIZACIÓN

Evidencia en `SRC/config/SecurityConfig.java`, `SRC/auth/service/SesionService.java` y `SRC/auth/security/{SesionFilter,AccesoExpedientes,SecurityErrors}.java`.

- `POST /api/auth/login` autentica correo y contraseña y crea una sesión del servidor. El cliente usa la cookie de sesión y obtiene la identidad vigente mediante `GET /api/auth/me`.
- Cada petición protegida comprueba el usuario activo y su contexto efectivo. Un cambio de rol o sucursal invalida el contexto previo conforme al contrato de sesión.
- BCrypt mediante PasswordEncoder existente; se rechazan hashes legados no reconocidos. Contraseñas: no vacías y máximo 72 bytes UTF-8; sin política adicional de complejidad.
- La cookie de sesión es HttpOnly y Secure por defecto. `GET /api/auth/csrf` prepara el token de CSRF para las escrituras. `POST /api/auth/logout` revoca la sesión.
- Los DTO de contraseña admiten escritura y ocultan hashes en las respuestas. Las pruebas negativas generan tokens Bearer de prueba para comprobar su rechazo.

| Rol real en PostgreSQL | Acceso efectivo |
| --- | --- |
| 1 Admin | Global; administra usuarios/catálogos; crea grupos independientes; traslada casos y reasigna demandados bajo condiciones; lee auditoría |
| 2 Asistente | Lee/crea/edita expedientes de su sucursal; sin traslado ni reasignación de demandados |
| 3 Asesor legal | Mismo alcance operativo por sucursal |
| 4 Gerente de sucursal | Lectura de expedientes de su sucursal; sin escrituras |
| 5 Gerencia general | Lectura global de expedientes; sin escrituras |
| 6 Auditoria | Lectura global de expedientes; **no** acceso al endpoint de auditoría, reservado a Admin |
| 7 Jefe de operaciones | Lectura global de expedientes; sin escrituras |

- Ningún rol puede eliminar casos, grupos, demandados, actuaciones o documentos: se niega en HTTP y Service.
- La escritura de catálogos depende del recurso y la operación. Usuarios tiene CRUD HTTP exclusivo de Admin, incluida eliminación física sujeta a FK. [Matriz efectiva de catálogos](at1-documentos-permisos.md)
- Grupos huérfanos: visibles solo para Admin. Asistente y Asesor legal editan grupos vinculados a su sucursal y crean grupos mediante un caso de esa sucursal; la creación independiente y las operaciones especiales de vinculación siguen reservadas a Admin.
- Asistente, Asesor legal y Gerente de sucursal sin sucursal no pueden consultar expedientes; recursos ajenos se resuelven como 404. Los lectores globales no requieren sucursal. Un parámetro enviado no amplía acceso.
- La vista previa del Admin es siempre de lectura y permite fichas individuales dentro del alcance efectivo; conserva el contexto al recargar y descarta respuestas antiguas al cambiar de contexto.
- `UsuarioService` obliga a suministrar contraseña también en PUT; cambiar nombre/rol requiere volver a enviarla y se genera otro hash. No hay endpoint de cambio de contraseña separado ni auditoría general de administración de usuarios.
- Pendientes operativos de despliegue y endurecimiento: HTTPS/proxy, política CORS para frontend, limitación de intentos y MFA si se requiere.
- Las escrituras de catálogos se verifican en HTTP y en sus servicios. Roles y sucursales exigen escritura administrativa. Los cuatro catálogos operativos y las categorías de documentos usan las comprobaciones de escritura y eliminación de catálogos. Estados deniega escrituras en ambas capas.

## 4. API REST

Evidencia: controladores en `SRC/<modulo>/controller/`, DTO y servicios homólogos. No confundir métodos declarados con permisos efectivos.
Convención: L=GET colección; O=GET `/{id}`; C=POST colección; U=PUT `/{id}`; D=DELETE `/{id}`. Base común `/api`.

| Módulo / ruta | Operaciones efectivas y filtros |
| --- | --- |
| `/auth/login`, `/auth/me` | POST público / GET autenticado, respectivamente |
| `/usuarios` | L/O/C/U/D, solo Admin |
| `/roles` | L/O autenticados; C/U/D Admin |
| `/sucursales` | L/O autenticados; C/U/D Admin |
| `/estados` | L/O autenticados; C/U/D denegados |
| `/tiposJuicio` | L/O autenticados; C/U Admin o editores con sucursal; D Admin sin referencias |
| `/tiposGarantia` | L/O autenticados; C/U Admin o editores con sucursal; D Admin sin referencias |
| `/oficiales` | L/O autenticados; C/U Admin o editores con sucursal; D Admin sin referencias |
| `/juzgados` | L/O según alcance de lectura; C/U Admin o editores con sucursal; D Admin sin referencias |
| `/categorias-documentos` | L/O autenticados; C/U Admin o editores con sucursal según código vigente; D Admin sin referencias. Alias `/categorias-documento`. Ratificación funcional pendiente |
| `/casos` | L/O/C/U bajo alcance; no D; traslado por PUT, sin endpoint separado |
| `/grupos` | L/O/U bajo alcance; C Admin; no D |
| `/demandados` | L/O/C/U bajo alcance; filtro opcional `casoId`; no D |
| `/actuaciones` | L/O/C/U bajo alcance; `casoId` y/o `demandadoId`; no D |
| `/documentos` | L/O y U de metadatos públicos, C multipart, GET `/{id}/ver` y `/{id}/descargar`; filtro opcional `casoId`; D denegado |
| `/auditoria` | Solo L/O Admin; filtros opcionales `tabla`, `registroId`; C/U/D declarados pero HTTP los deniega |

- Respuestas usuales: C=201 con Location, lectura/PUT=200, D permitido=204; validación DTO=400, no autenticado=401, denegación=403, inexistente/ajeno=404, conflicto=409.
- `IntegridadExpedienteHandler` convierte DataIntegrityViolationException a 409 solo en casos/grupos/demandados. No hay manejo homogéneo equivalente para todos los módulos; violaciones FK en catálogos/usuarios pueden terminar en 500.
- Los contratos usan JSON, fechas `yyyy-MM-dd` y timestamps sin zona. Los ID y campos de creación y autoría son de solo lectura. Login devuelve `usuario`, `expiresAt`, `persistente` y el contexto de sesión, junto con la cookie.
- PUT copia el DTO completo, no implementa PATCH. Booleanos primitivos omitidos se interpretan como false; campos opcionales null pueden borrar relaciones/valores. El cliente debe enviar el estado completo deliberadamente.
- Validación: correlativo e IDs positivos; fechas/nombres obligatorios según DTO; longitudes y precisión monetaria. Importes opcionales específicos de demandados se convierten a cero; saldo de sistema admite negativos.
- Listados son arrays sin paginación ni búsqueda textual general. No hay documentación OpenAPI generada ni versionado de API. Errores de negocio y de seguridad no comparten un contrato universal.
- Actuator es dependencia presente, pero las rutas no autorizadas explícitamente se deniegan; no hay exposición configurada de health para operación externa.

## 5. LÓGICA DE NEGOCIO

Evidencia principal: `SRC/casos/service/{CasoService,RelacionesExpediente}.java`, `SRC/demandados/service/DemandadoService.java`, `SRC/actuaciones/service/ActuacionService.java` y repositorios respectivos.

- Expedientes: sucursal y correlativo únicos en combinación; actualización excluye el propio ID en la comprobación de duplicados. Estado, grupo y varios catálogos son opcionales; referencias informadas deben existir y ser accesibles.
- Traslado de caso: solo Admin, conserva correlativo, expediente judicial y relaciones; rechaza modificar esos campos/IDs simultáneamente y comprueba unicidad en destino. Otros campos escalares todavía se copian del PUT.
- El cambio de sucursal modifica visibilidad de caso, grupo, demandados, actuaciones y documentos porque sus consultas derivan alcance del caso. No se generan nuevos hijos ni se renumera automáticamente.
- Reasignación de demandado: solo Admin, ambos casos de la misma sucursal, ninguno con `demandaPresentada=true` ni fecha de presentación; sin actuaciones ni documentos referidos al demandado. Conflictos=409; otros roles no cambian `casoId`.
- El bloqueo de presentación anterior aplica a reasignación, **no** impone coherencia al guardar cualquier caso. Un caso aún puede tener booleano/fecha contradictorios.
- Actuación GENERAL: `demandadoId=null`; INDIVIDUAL: un solo ID perteneciente al caso. No existe columna tipo ni arreglo/intermedia de demandados.
- Historial de caso: todas sus actuaciones visibles. Historial de demandado: individuales propias más generales de su caso actual; excluye actuaciones de otros demandados. Orden fecha e ID descendentes.
- El autor de actuación y documento se obtiene de la sesión al crear. La edición conserva al autor original y la auditoría identifica al editor.
- Las relaciones caso/demandado inconsistentes se rechazan al escribir y se excluyen de consultas visibles de actuaciones/documentos; ocultarlas no repara datos externos inconsistentes.
- Estados: solo se valida existencia de `estadoId`; no hay máquina de estados, sincronización automática ni bloqueo por `esFinal`. Fechas futuras, orden traslado/presentación y compatibilidad de indicadores no se validan globalmente.
- `actualizadoEn`: automático mediante Hibernate, read-only; no sirve como versión de concurrencia ni historial y no se incluye como causa de auditoría.
- Auditoría de casos: `CREAR` con snapshot nuevo; `MODIFICAR` solo por cambios efectivos; `TRASLADO` conserva el evento previo y ahora incluye snapshots completos, sin evento duplicado. Incluye campos de negocio y referencias, admite nulls.
- Auditoría de actuaciones: `CREAR` y `MODIFICAR`; incluso un PUT sin cambios puede registrar modificación. Demandados: `CAMBIO_CASO` con IDs anterior/nuevo; no hay auditoría de toda su edición normal.
- Escritura y auditoría comparten transacción REQUIRED; fallo propagado causa rollback. Documentos, usuarios, grupos y catálogos no tienen auditoría automática equivalente.
- `AuditoriaService` conserva métodos de edición/eliminación internos; HTTP los bloquea. No hay garantía append-only en BD ni evidencia de trazabilidad para escrituras SQL externas.
- No existen `@Version`, bloqueos pesimistas ni aislamiento adicional explícito. Los checks previos y FK simples no eliminan carreras entre reasignaciones y creación de relaciones.

## 6. ESTADO DE LAS FASES

| Fase/área | Estado y evidencia | Completado | Pendiente / problema conocido |
| --- | --- | --- | --- |
| 1: autenticación | IMPLEMENTADO y probado por `AuthSecurityTests` | Sesiones, CSRF, BCrypt, login/me/logout, bootstrap y usuario activo | Endurecimiento productivo |
| 2: autorización | IMPLEMENTADO / PROBADO histórico; SecurityConfig, AccesoExpedientes, AutorizacionSucursalTests | Roles, alcance por sucursal, lectura global, eliminación restringida | Seguridad de futuras llamadas internas; ampliar pruebas concurrentes |
| 3.1: traslados/reasignaciones | IMPLEMENTADO / PROBADO histórico; CasoService, DemandadoService | Condiciones confirmadas, auditoría, visibilidad, conflictos | Carreras de concurrencia; pruebas de restauración de registros preexistentes |
| 3.2: actuaciones | IMPLEMENTADO y probado por `ActuacionService` y sus pruebas | Alta en el expediente, historial individual conservado, autor de sesión y auditoría | Paginación |
| 3.3: reglas/auditoría | PARCIAL; CasoService y FASE-3.3-REVISION.md | Auditoría de casos, timestamps automáticos, pruebas de permisos/rollback | Reglas judiciales y transiciones sin aprobación ni implementación |
| Documentos | PARCIAL / metadatos PROBADOS históricamente | JSON, referencias, autor y visibilidad | Binarios, descarga, storage, verificación de tamaño/tipo reales y auditoría |
| FoxPro/MySQL | PENDIENTE | Solo campos de origen en demandados | No conectores, proceso de importación ni sincronización |
| Frontend | PENDIENTE en esta copia | Contratos REST disponibles | No UI, integración de sesión ni pruebas E2E |
| Pruebas integrales | PARCIAL / suite backend histórica aprobada | MockMvc, servicios, PostgreSQL, contextos y mocks | CI, BD efímera, concurrencia, carga y flujo de navegador |
| Despliegue | PARCIAL local | Compose de BD y ejecución backend desde IDE/Maven | Sin imagen backend, TLS/proxy, pipeline, copias/restauración verificadas o perfil prod |

## 7. PRUEBAS

Fuentes: `TEST/auth/*Tests.java`, `TEST/WebjudicialApplicationTests.java`; evidencia histórica: `backend/target/surefire-reports/TEST-*.xml`.
Última ejecución verificable por estos reportes: **30/10/2026, aproximadamente 11:51–11:52 (hora local)**. Se verificaron tests/failures/errors/skipped de cada XML, no se confió solo en documentación.

| Suite (clase) | Instancias históricas aprobadas | Cobertura funcional observada |
| --- | ---: | --- |
| ActuacionServiceTests | 6 | General/individual, autor, snapshots, relaciones, historial y eliminación |
| AdminBootstrapTests | 4 | Activación, creación/idempotencia y credenciales incompatibles |
| AuthSecurityTests | 47 | MockMvc, JWT, BCrypt, permisos HTTP y usuarios; no es suite de BD real completa |
| AutorizacionSucursalTests | 71 | Integración PostgreSQL/MockMvc: sucursales, relaciones, transferencias, auditoría, historiales y rollback |
| CasoServiceTests | 6 | Traslado, duplicados, snapshots, creación y no-op |
| DemandadoServiceTests | 9 | Admin, sucursal, referencias y presentación/fecha en ambos casos |
| DevSeedTests | 4 | Perfiles, contraseña, catálogos e idempotencia; repositorios simulados |
| WebjudicialApplicationTests | 1 | Carga del contexto con bootstrap deshabilitado |
| **Total** | **148** | **0 fallos, 0 errores, 0 omitidas** |

- **Ejecución en esta revisión: ninguna.** Maven modifica `target`; integración inserta fixtures en la BD configurada y consume secuencias aunque haga rollback. Se respetó la restricción de modificar solo el informe.
- No asumir que esos resultados prueban cambios posteriores a los reportes: no existe commit/hash de código asociado verificable en esta copia.
- Actualmente las integraciones usan MockMvc y PostgreSQL de Testcontainers. El inicializador de pruebas instala los SQL de fixtures y protege el destino aislado. [Pruebas recientes](at4-verificacion-suites.md)
- Tests de rollback terminan/revierten también la transacción que creó las fixtures: evidencian rollback conjunto, pero no prueban exhaustivamente restauración de datos preexistentes tras una llamada transaccional independiente.
- Falta: concurrencia y escrituras paralelas, migraciones, cobertura numérica instrumentada, catálogos completos, manejo homogéneo de errores, carga/paginación, almacenamiento real, sincronización externa y E2E.

## 8. CONFIGURACIÓN Y DESPLIEGUE

Evidencia: `compose.yaml`, `backend/src/main/resources/application.properties`, `application-dev.properties`, `SRC/dev/DevSeed.java`, `SRC/auth/config/AdminBootstrap.java`.
- Compose observado: contenedor PostgreSQL saludable, loopback 5433→5432; volumen persistente. No se modificó ni reinició durante esta revisión.
- Backend escucha en 8080; JDBC apunta a localhost con parámetros de entorno; dentro de otro contenedor requeriría cambiar host a `db`. No hay TLS configurado en el repositorio.
- El perfil de pruebas usa una conexión independiente provisionada por Testcontainers. El seed operativo está desactivado por defecto.

| Uso | Variables de entorno (solo nombres) |
| --- | --- |
| Conexión PostgreSQL / Compose | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` |
| Bootstrap Admin opcional | `BOOTSTRAP_ADMIN_ENABLED`, `BOOTSTRAP_ADMIN_NOMBRE`, `BOOTSTRAP_ADMIN_CORREO`, `BOOTSTRAP_ADMIN_PASSWORD` |
| Seed de desarrollo opcional | `SPRING_PROFILES_ACTIVE`, `DEV_SEED_ENABLED`, `DEV_SEED_PASSWORD` |

- Compose usa los parámetros de PostgreSQL. El archivo `.env` de Compose debe cargarse por separado si Spring Boot se ejecuta desde el IDE.
- Bootstrap: opt-in, sin perfil exclusivo; crea Admin solo si correo libre; no convierte ni reemplaza contraseñas existentes; verifica compatibilidad si ya existe. Debe apagarse tras aprovisionar.
- Seed: exige `dev` como único perfil, bandera y contraseña; usa roles existentes y dos sucursales de menor ID; normalmente 11 cuentas y dos casos/demandados. BCrypt y omisión de correos existentes, sin sobrescritura; casos identificados por marcador. Transaccional y sin cambios de esquema.
- Perfil exclusivo protege el seed, pero no verifica que la conexión apunte realmente a una BD de desarrollo. Idempotencia depende de correos/marcadores; no ejecutar concurrentemente.
- Producción: pendientes host y credenciales segregados, TLS, permisos mínimos de BD, rotación, monitorización/health, política de backups y restauración, contenedorización backend y despliegue automatizado.
- Contradicciones documentales: `README.md` recomienda `DB_PASSWORD`, pero el código usa `POSTGRES_PASSWORD`; `AUTH_PHASE1.md` menciona HTTPS y Angular, sin implementación TLS/frontend disponible. No interpretar esas frases como entregables terminados.
- `backend/FASE-3.3-REVISION.md` sigue siendo propuesta; `DEV-SEED.md` y `ACTUACIONES.md` describen alcances concretos, no una certificación de producción. No se modificaron estos documentos.

## 9. INTEGRACIONES

- Única integración de datos ejecutable encontrada: PostgreSQL mediante JPA/JDBC. No hay dependencias MySQL/FoxPro, segunda datasource, lectura DBF, jobs de sincronización ni APIs de sistemas antiguos en las fuentes revisadas.
- `Demandado.origenDatos` y `referenciaOrigen` son metadatos de procedencia; su existencia no implementa una integración.
- No hay almacenamiento externo de documentos, mensajería, correo o servicios remotos implementados en el árbol disponible.
- Para FoxPro/MySQL faltan contrato de origen, mapeos/identificadores, acceso seguro, estrategia de importación, idempotencia, conciliación, tratamiento de errores y definición de fuente de verdad. No se debe suponer conexión fuera de esta copia.

## 10. DECISIONES PENDIENTES

Catálogo real consultado el 30/10/2026, exclusivamente en lectura:

| ID | Nombre | esFinal |
| --- | --- | --- |
| 1 | En proceso | false |

- Agregados actuales: un caso con estado 1, demanda presentada, fecha registrada y `conLugar=true`; dos casos sin estado y con esos indicadores desactivados/sin fecha. Esto no establece una correspondencia normativa.
- Matriz propuesta entre estados existentes: **1→1: permitir conservar estado**. No hay más estados para definir otras transiciones sin inventar catálogo; `estadoId=null` continúa permitido técnicamente.
- Confirmar coherencia global booleano/fecha, dependencia de `conLugar` respecto de presentación, fechas futuras y excepciones. No confundirlas con el bloqueo ya confirmado para reasignar demandados.
- Recomendaciones aún no aprobadas: no exigir presentación posterior al traslado; no tratar cancelado/desistido/archivado como excluyentes; no bloquear por esFinal; no sincronizar automáticamente estado e indicadores.
- Confirmar catálogo definitivo, asignación/eliminación de estado, transiciones y correcciones/reaperturas. No crear estados ni restricciones sin aprobación institucional.
- Documentos: decidir storage local/externo, acceso, retención, límites, tipos y controles de seguridad antes de implementar binarios.
- Otras decisiones: alcance del frontend, contrato FoxPro/MySQL, entorno productivo, política de cuentas y si el rol Auditoria debe leer el endpoint de auditoría. Hoy no lo hace.

## 11. PROBLEMAS Y RIESGOS

### Críticos

- **No se confirmó una vulnerabilidad crítica explotable en esta revisión estática y de lectura.** Tampoco se certifica seguridad productiva: no hubo pentest, análisis de dependencias ni revisión de infraestructura externa.
- Bloqueo de liberación: esta copia carece de trazabilidad Git verificable y de despliegue productivo demostrado; no puede acreditarse una versión reproducible/segura solo con los archivos actuales.

### Importantes

- Integridad concurrente: checks previos sin locks/versionado y sin FK compuesta caso/demandado; una carrera podría dejar relaciones inconsistentes. Las consultas que las ocultan no previenen ni reparan ese escenario; falta prueba concurrente.
- Auditoría parcial: no cubre todo CRUD, es mutable desde servicios/BD y no registra cambios SQL externos. No prometer una bitácora completa e inalterable.
- Autenticación productiva sin rate limiting visible, TLS configurado, revocación individual ni invalidación por cambio de contraseña. Se requiere arquitectura de despliegue y política, no asumir una brecha ya explotada.
- Regla judicial no confirmada: se aceptan combinaciones de indicadores/fechas sin máquina de estados. Es una ausencia deliberada de reglas, no autorización para inventarlas.
- PUT completo puede desmarcar booleanos/borrar opcionales omitidos. Errores FK no uniformes; borrado de usuarios/catálogos referenciados puede fallar sin respuesta 409 normalizada.
- Tests de integración usan configuración de BD general y secuencias no transaccionales; aislarlos antes de CI o uso contra bases con información real.
- Sin migraciones operativas ni verificación de restauración; volumen persistente no equivale a copia de seguridad. Configuración documental de contraseña desactualizada.

### Mejoras futuras

- Paginación/búsqueda, OpenAPI, contrato uniforme de errores, pruebas de carga y métricas; evaluar consultas adicionales/lazy loading al crecer los listados.
- Configuración CORS/cliente, sesiones de frontend y tratamiento de concurrencia de edición; separar cambios de contraseña del PUT de usuario.
- Verificar timestamp devuelto después del flush: `actualizadoEn` es automático, pero el DTO de actualización se construye antes del commit; no garantiza siempre devolver la nueva marca persistida.

## 12. PRÓXIMOS PASOS

1. **Restablecer trazabilidad y pruebas aisladas:** recuperar/inicializar repositorio con autorización, identificar baseline, preparar BD efímera y CI; reproducir las 148 pruebas sin tocar datos reales.
2. **Resolver concurrencia y errores de integridad:** acordar estrategia de bloqueo/versionado, probar carreras y rollback sobre registros previamente persistidos; cualquier cambio SQL requiere autorización.
3. **Confirmar reglas de fase 3.3 con FFDL:** aprobar catálogo, transiciones, fechas e indicadores; después implementar solo reglas definitivas en Service y sus pruebas, conservando roles/sucursales.
4. **Completar cliente frontend para el alcance probado:** login, sesión, listados y formularios completos, historial y errores; añadir pruebas E2E y cerrar contrato CORS/API antes de extender funcionalidades.
5. **Planificar producción e integraciones por etapas:** TLS, secretos, migraciones, backup/restauración y despliegue; definir primero contratos de documentos y FoxPro/MySQL y luego implementar sin dar por existente ninguna integración.
