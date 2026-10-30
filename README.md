# webJudicial

Aplicación de gestión de expedientes judiciales, actuaciones, documentos, usuarios y auditoría. Monorepo con API Spring Boot y prototipo Angular con datos simulados; la integración del frontend con la API está pendiente.

Tecnologías: Java 25, Spring Boot 4.1.2, Maven Wrapper, PostgreSQL 17, Angular 22, TypeScript 6, pnpm 12.16.1, Vitest y Docker Compose.

```text
backend/          API, Maven Wrapper y pruebas
frontend/         Angular y pnpm-lock.yaml
database/         Esquema SQL y migraciones manuales
docs/             Guías e informes
compose.yaml      PostgreSQL local
.env.example      Plantilla sin credenciales reales
.gitignore
README.md
```

## Requisitos

JDK 25, Node.js 24.19 o compatible con las dependencias del proyecto, pnpm 12.16.1, Docker con Compose y Git. Maven Wrapper requiere acceso a Maven Central en su primera ejecución. Instalar paquetes solo si faltan.

## PostgreSQL local

Desde la raíz, crear `.env` **solo si todavía no existe**:

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

Editar `.env`: elegir `POSTGRES_PASSWORD` y reemplazar `JWT_SECRET` por un secreto aleatorio en Base64 de al menos 32 bytes. La plantilla JWT es un marcador deliberadamente inválido. No publicar `.env`.

```powershell
docker compose config --quiet
docker compose up -d db
docker compose ps
```

PostgreSQL escucha en localhost:5433 por defecto. Compose ejecuta `database/DB_judicial.sql` solo al inicializar un volumen vacío. No volver a importar el esquema sobre tablas existentes. `docker compose stop` detiene el servicio conservando datos; no borrar volúmenes.

## Backend

Compose lee `.env`, pero Spring Boot no lo carga automáticamente. Configurar las variables en IntelliJ o exportarlas al entorno de la terminal. Para un `.env` local de confianza con entradas simples `NOMBRE=valor`, desde la raíz:

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
    }
}
Set-Location backend
.\mvnw.cmd spring-boot:run
```

API en `http://localhost:8080`. Hibernate valida el esquema; Flyway está desactivado. Las migraciones de `database/migrations/` son manuales: revisar [la guía de base de datos](docs/DATABASE.md) antes de aplicarlas. No se ejecutan durante esta preparación.

## Frontend

En otra terminal:

```powershell
Set-Location frontend
pnpm install --frozen-lockfile
pnpm start
```

Abrir `http://localhost:4200`. Se conserva pnpm como gestor existente y su lockfile; no es necesario generar package-lock.json.

## Compilación y pruebas

Desde `backend`:

```powershell
.\mvnw.cmd verify
```

Las pruebas de integración requieren Docker y crean un PostgreSQL temporal con credenciales efímeras, sin usar el volumen de Compose. Ver [aislamiento de pruebas](backend/PRUEBAS.md).

Desde `frontend`:

```powershell
pnpm build
pnpm test --watch=false
```

## Variables

| Variable | Uso |
| --- | --- |
| POSTGRES_DB | Base local; predeterminado webjudicial |
| POSTGRES_USER | Usuario local; predeterminado webjudicial |
| POSTGRES_PASSWORD | Contraseña obligatoria, compartida por Compose y backend |
| POSTGRES_PORT | Puerto local; predeterminado 5433 |
| JWT_SECRET | Secreto Base64 obligatorio, al menos 32 bytes aleatorios |
| JWT_TTL | Duración del token; PT1H por defecto |
| BOOTSTRAP_ADMIN_ENABLED | false por defecto; habilita creación inicial de administrador |
| BOOTSTRAP_ADMIN_NOMBRE / CORREO / PASSWORD | Requeridas al habilitar bootstrap |
| DEV_SEED_ENABLED / PASSWORD | Datos ficticios locales, desactivados por defecto |
| SPRING_PROFILES_ACTIVE | Usar dev únicamente para el seed local |

Consultar [seed local](backend/DEV-SEED.md) antes de habilitarlo.

## Git y GitHub

Un único repositorio raíz, sin commits ni remotos. Revisar antes del primer commit:

```powershell
git status --short --untracked-files=all
git add --dry-run .
git add .
git diff --cached --stat
git diff --cached
# Tras verificar que no hay secretos:
git commit -m "Preparar monorepo webJudicial"
```

Posteriormente, crear un repositorio vacío en GitHub y conectar su URL con `git remote add origin <URL>`. La publicación se realizará por separado cuando se autorice. No se ha ejecutado push.

Guías e historial: [índice de documentación](docs/README.md).
