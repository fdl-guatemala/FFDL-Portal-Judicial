# webJudicial

Aplicación de gestión de expedientes judiciales, actuaciones, documentos, usuarios y auditoría. Monorepo con API Spring Boot y frontend Angular conectado en los módulos integrados. Legacy y H2B conservan sus controles de laboratorio y requisitos de habilitación operativa.

Tecnologías: Java 25, Spring Boot 4.1.2, Maven Wrapper, PostgreSQL 17, Angular 22, TypeScript 6, pnpm 12.16.1, Vitest y Docker Compose.

```text
backend/          API, Maven Wrapper y pruebas
frontend/         Angular y pnpm-lock.yaml
database/         Esquema SQL y migraciones manuales
docs/             Guías e informes
compose.yaml      PostgreSQL local
.env.example      Variables locales de ejemplo, sin secretos reales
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
docker compose config --quiet
docker compose up -d db
docker compose ps
```

PostgreSQL escucha en localhost:5433 por defecto. Compose ejecuta `database/schema.sql` y `database/data.sql` solo al inicializar un volumen vacío. No volver a importar el esquema sobre tablas existentes. `docker compose stop` detiene el servicio conservando datos; no borrar volúmenes.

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
