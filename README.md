# webJudicial

Aplicación de gestión de expedientes judiciales, actuaciones, documentos, usuarios y auditoría. Monorepo con API Spring Boot y frontend Angular conectado en los módulos integrados. Legacy y H2B conservan sus controles de laboratorio y requisitos de habilitación operativa.

Tecnologías: Java 25, Spring Boot 4.1.2, Maven Wrapper, PostgreSQL 17, Angular 22, TypeScript 6, pnpm 12.16.1, Vitest y Docker Compose.

```text
backend/          API, Maven Wrapper y pruebas
frontend/         Angular y pnpm-lock.yaml
database/         Esquema SQL y migraciones manuales
docs/             Guías e informes
compose.yaml      PostgreSQL local
compose.prod.yaml Capa de despliegue de PostgreSQL, Spring Boot y Caddy
.env*.example     Plantillas por entorno, sin secretos reales
.gitignore
README.md
```

## Requisitos

JDK 25, Node.js 24.19 o compatible con las dependencias del proyecto, pnpm 12.16.1, Docker con Compose y Git. Maven Wrapper requiere acceso a Maven Central en su primera ejecución. Instalar paquetes solo si faltan.

## PostgreSQL local

Desde la raíz, copiar [`.env.example`](.env.example) a `.env` **solo si todavía no
existe** y sustituir el marcador de contraseña. La plantilla configura HTTP local
con `dev` como único perfil y loopback; no es una configuración de producción.
Configurar `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` y, si corresponde,
`POSTGRES_PORT`. No sobrescribir un archivo existente ni publicar sus valores.
La autenticación utiliza sesiones del servidor con cookies y CSRF.

```powershell
$dev = @('--env-file','.env','-f','compose.yaml','-f','compose.override.yaml')
docker compose @dev config --quiet
docker compose @dev up -d db
docker compose @dev ps
```

PostgreSQL escucha en localhost:5433 por defecto. Compose ejecuta `database/schema.sql` y `database/data.sql` solo al inicializar un volumen vacío. No volver a importar el esquema sobre tablas existentes. `docker compose @dev stop db` detiene el servicio y conserva el volumen.

## Docker para laboratorio y producción

Usar Docker Compose v2.24.4 o posterior. Indicar explícitamente las capas
Compose para excluir el override de desarrollo. Cada entorno usa su propio nombre
de proyecto, volúmenes, directorio de documentos y credenciales.

| Entorno | Configuración | Puertos del host |
| --- | --- | --- |
| Desarrollo | `compose.yaml` con el override local y [`.env.example`](.env.example) | PostgreSQL en loopback. Angular y Spring Boot se ejecutan localmente. Spring Boot usa el perfil `dev`. |
| Laboratorio | Proyecto `webjudicial-deploy-lab`, `.env` seguido de `.env.lab` según [su plantilla](.env.lab.example) | Caddy en `127.0.0.1:80` y `127.0.0.1:443`. |
| Producción | `compose.ubuntu.yaml` sobre las capas de despliegue y [plantilla de variables](.env.production.example) | Caddy en 80 y 443 de la IP privada aprobada para `SERVER_BIND_IP`. El despliegue queda pendiente de la validación institucional. |

El arranque espera una consulta SQL local de PostgreSQL, después HTTP 204 en
`/api/auth/csrf` y acceso al almacenamiento como usuario de Spring Boot.
La sonda de Caddy comprueba el HTML de Angular mediante HTTPS y valida la
cadena con la CA del entorno. La red interna `data` conecta Spring Boot con PostgreSQL.
`proxy`, también interna, conecta Caddy con Spring Boot. Solo Caddy está en
`edge` y publica puertos. Cada contenedor usa `json-file`, con rotación de
10 MB y un máximo de tres archivos.

La capa de despliegue fija el perfil `deployment`, conserva cookies seguras y
CSRF, desactiva el bootstrap de Admin, Flyway y la inicialización SQL, y usa
Hibernate en modo `validate`. Requiere una base ya aprovisionada mediante el
procedimiento autorizado. El directorio de documentos debe existir y permitir
lectura, escritura y acceso al usuario del contenedor (UID 10001). En Ubuntu,
asignar permisos específicos de propietario, grupo o ACL. En Docker Desktop,
comprobar el acceso efectivo desde el contenedor.

Restringir el acceso a los archivos `.env*` reales y al daemon Docker. Los
operadores con acceso a Docker pueden inspeccionar las variables de los
contenedores. Mantener credenciales, certificados privados y copias de seguridad
fuera de Git y del contexto de compilación. Proteger el volumen `caddy_data`
porque contiene las claves de la CA del laboratorio.

### Verificación del laboratorio

Desde PowerShell en la raíz del repositorio:

```powershell
$lab = @('-p','webjudicial-deploy-lab','--env-file','.env','--env-file','.env.lab','-f','compose.yaml','-f','compose.prod.yaml')
docker compose @lab config --quiet
docker compose @lab build app caddy
docker compose @lab up -d --wait --wait-timeout 180 db app caddy
docker compose @lab ps db app caddy
```

Conservar el proyecto, los volúmenes, el directorio de documentos y sus
credenciales durante las recreaciones. Registrar una comprobación de solo lectura
de los datos y del Admin activo antes y después de recrear. Usar `docker inspect`
con salida filtrada para revisar las redes, la publicación de puertos y las
opciones de rotación. Validar que Caddy no resuelva ni alcance PostgreSQL.

Extraer únicamente `/data/caddy/pki/authorities/local/root.crt` del contenedor
de Caddy y usar ese certificado público para verificar el HTTPS del laboratorio
con el nombre configurado en `SERVER_HOST`. Si Schannel informa un estado de
revocación desconocido para la CA local, usar un cliente TLS que acepte la CA
explícitamente y valide el nombre del servidor, como Node.js. Comprobar `/`, una recarga directa
de `/casos`, la carga de un bundle de Angular, `GET /api/auth/csrf` (204 y
cookie `__Host-XSRF-TOKEN` con `Secure`) y `GET /api/auth/me` sin sesión (401).
Comprobar también que una solicitud de inicio de sesión sin token CSRF recibe
403 antes de procesar credenciales.

La [guía de despliegue en Ubuntu](docs/d61-despliegue-ubuntu.md) reúne la
instalación, el TLS institucional, el checklist, la reversión y los bloqueos
para habilitar producción.

El [ensayo D4.2 de respaldo y recuperación](docs/d42-respaldo-laboratorio.md)
utiliza proyectos Docker propios y datos sintéticos.

## Backend

Compose lee `.env`, pero Spring Boot no lo carga automáticamente. Configurar
las variables del backend en el entorno de la terminal o del IDE; la
[guía de conexión local](docs/DATABASE.md#desarrollo-local-con-docker-compose)
recoge el procedimiento y los comandos de inicio. Desde `backend`:

```powershell
.\mvnw.cmd spring-boot:run
```

API en `http://localhost:8080`. Hibernate valida el esquema; Flyway está desactivado. Las migraciones de `database/migrations/` son manuales: revisar [la guía de base de datos](docs/DATABASE.md) antes de aplicarlas. No se ejecutan durante esta preparación.

## Frontend

En otra terminal:

```powershell
Set-Location frontend
corepack pnpm install --frozen-lockfile
corepack pnpm start
```

Abrir `http://localhost:4200`. Se conserva pnpm como gestor existente y su lockfile; no es necesario generar package-lock.json.

## Compilación y pruebas

Desde `backend`:

```powershell
.\mvnw.cmd verify
```

En Linux/macOS: `./mvnw verify`.

Las pruebas de integración requieren Docker y crean un PostgreSQL temporal con credenciales efímeras, sin usar el volumen de Compose. Ver [aislamiento de pruebas](backend/PRUEBAS.md).

Desde `frontend`:

```powershell
corepack pnpm build
corepack pnpm test --watch=false
```

## Variables

| Variable | Uso |
| --- | --- |
| POSTGRES_DB | Base local; predeterminado webjudicial |
| POSTGRES_USER | Usuario local; predeterminado webjudicial |
| POSTGRES_PASSWORD | Contraseña obligatoria, compartida por Compose y backend |
| POSTGRES_PORT | Puerto local; predeterminado 5433 |
| BOOTSTRAP_ADMIN_ENABLED | false por defecto; habilita creación inicial de administrador |
| BOOTSTRAP_ADMIN_NOMBRE / CORREO / PASSWORD | Requeridas al habilitar bootstrap |
| DEV_SEED_ENABLED / PASSWORD | Datos ficticios locales, desactivados por defecto |
| SPRING_PROFILES_ACTIVE | dev como único perfil para HTTP local; no habilita seeds automáticamente |
| SERVER_ADDRESS | 127.0.0.1 en el ejemplo para limitar el backend local a loopback |

Consultar [seed local](backend/DEV-SEED.md) antes de habilitarlo.

## Git y mantenimiento

Revisar los cambios antes de publicarlos:

```bash
git status --short --untracked-files=all
git diff --check
git diff
```

Mantener fuera de Git `.env`, credenciales, respaldos, archivos generados y datos
locales. Los commits, push, despliegues y cambios de bases existentes requieren
la autorización indicada en [AGENTS.md](AGENTS.md).

Los comandos del backend requieren ejecutarse desde `backend/` y los de Angular
desde `frontend/`. El único workspace Node vigente está en `frontend/`, con su
propio `package.json`, `pnpm-workspace.yaml` y lockfile; no ejecutar instalaciones
Node desde la raíz. Guías e historial: [índice de documentación](docs/README.md).

Si una credencial real llegó a Git, borrarla del árbol actual no la retira de los
commits anteriores. Rotar los secretos afectados y revisar accesos antes de
publicar; cualquier saneamiento del historial requiere una autorización separada.
