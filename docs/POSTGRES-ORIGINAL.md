# PostgreSQL para webJudicial (desarrollo local)

Esta configuración levanta PostgreSQL 17 con Docker Compose. Compose ejecuta
`database/schema.sql` y `database/data.sql` solamente cuando la imagen oficial
inicializa un directorio de datos vacío.

## Requisitos

- Docker Desktop con Compose.
- Archivo `.env` local con `POSTGRES_DB`, `POSTGRES_USER` y `POSTGRES_PASSWORD`.
  No sobrescribas un `.env` existente ni publiques sus valores.

## Inicio

Desde la raíz del repositorio:

```powershell
docker compose config --quiet
docker compose up -d db
docker compose ps
```

El puerto se publica en loopback: `localhost:5433` por defecto. Si se cambia
`POSTGRES_PORT`, configura el backend con el mismo puerto.

Los scripts de inicialización no vuelven a ejecutarse sobre volúmenes existentes.
No importes `schema.sql` manualmente sobre tablas ya creadas ni borres volúmenes
para actualizar una base. Revisa [la guía de base de datos](DATABASE.md) para el
perfil de inicialización de Spring Boot y la estrategia para bases existentes.

## Conexión del backend

Spring Boot usa por defecto `jdbc:postgresql://localhost:${POSTGRES_PORT:5433}/${POSTGRES_DB:webjudicial}` y requiere que `POSTGRES_PASSWORD` esté definido en el entorno del proceso. Compose no exporta las variables automáticamente al proceso local de Spring Boot.

En una terminal PowerShell, carga solo las variables necesarias desde el `.env`
local de confianza y arranca el backend:

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^(POSTGRES_DB|POSTGRES_USER|POSTGRES_PASSWORD|POSTGRES_PORT)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
    }
}
Set-Location backend
.\mvnw.cmd spring-boot:run
```

Hibernate valida el esquema con `ddl-auto=validate`. Flyway y la inicialización
automática de Spring Boot están deshabilitados en el arranque normal.

## Operación segura

```powershell
docker compose ps
docker compose logs db
docker compose stop
docker compose start
```

`docker compose down` elimina contenedores y red, pero conserva el volumen
`postgres_data`. No uses `docker compose down -v`: eliminaría los datos locales.
Para una actualización de una base existente, detente y sigue un procedimiento
incremental aprobado; no ejecutes el esquema inicial.
