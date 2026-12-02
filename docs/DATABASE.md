# Base de datos

## Esquema consolidado

`database/schema.sql` define el estado final del esquema PostgreSQL 17 y
`database/data.sql` inserta únicamente los roles y catálogos base necesarios.
No incluye usuarios de prueba, credenciales, expedientes ni datos financieros.
Hibernate usa `ddl-auto=validate`; Flyway y la inicialización SQL de Spring Boot
permanecen deshabilitados en el arranque normal.

El esquema contiene tablas judiciales, catálogos, auditoría, preparación
financiera Legacy, disposición/suspensiones, evidencia de purga y auditoría de
exportaciones. Conserva campos y restricciones de las migraciones, incluso los
relacionados con funcionalidades que continúan desactivadas.

## Inicialización de una base nueva

Elige un único mecanismo para cada base:

1. **Docker Compose local:** `docker compose up -d db` ejecuta en orden
   `schema.sql` y `data.sql` únicamente cuando PostgreSQL crea un directorio de
   datos vacío. Un volumen existente no se modifica ni vuelve a inicializar.
2. **Spring Boot contra una base vacía:** desde `backend/`, activa el perfil
   de un solo uso `schema-init` para ejecutar los archivos incluidos en el
   artefacto.

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = "schema-init"
   try { .\mvnw.cmd spring-boot:run }
   finally { Remove-Item Env:SPRING_PROFILES_ACTIVE }
   ```

   Detén la aplicación después de inicializar. Usa este perfil exclusivamente
   con bases vacías.
3. **Pruebas:** Testcontainers inicializa PostgreSQL 17 temporal con
   `schema.sql` y después carga `data.sql`. No usa la base de desarrollo ni el
   volumen de Compose.

Con Docker Compose, configura `.env` con `POSTGRES_DB`, `POSTGRES_USER` y
`POSTGRES_PASSWORD`. El backend conectado a esa base usa sus variables
`POSTGRES_*` habituales. La configuración normal no importa SQL al arrancar.

## Bases existentes y migraciones históricas

No ejecutar `schema.sql` ni `data.sql` sobre una base existente. La consolidación
no migra, borra ni reinicializa datos: las bases y volúmenes existentes se
conservan sin cambios. Cualquier actualización de una base existente requiere
un plan incremental separado, respaldo verificado, comparación previa y
autorización explícita; no debe aplicarse este esquema inicial como sustituto.

Los scripts originales permanecen en `database/migrations/` como respaldo
histórico y para pruebas de regresión. No son una cadena automática de creación:
algunas de sus operaciones ya están incorporadas en los esquemas históricos y
no pueden aplicarse literalmente sobre ellos. Flyway sigue deshabilitado y la
ruta no es `classpath:db/migration`; Compose y Testcontainers ya no ejecutan
esas migraciones al inicializar una base nueva.

`006_usuarios_prueba.sql` contiene cuentas QA y no forma parte de
`data.sql`. Se excluyen todos los datos de producción.

## Diferencias y alcance de validación

La copia histórica `database/DB_judicial - copia.bak` ya contiene las columnas
de versión agregadas por 001/002. `database/DB_judicial.sql` ya tiene el catálogo
de categorías que 004/005 reconstruyen. Por eso no existe en el repositorio un
estado pre-migración prístino que permita reproducir el historial sin
reconstrucción. El informe de consolidación documenta la fixture desechable
empleada para la comparación y distingue esa evidencia de una inspección de una
base desplegada.

Consulta también el [informe de comparación](schema-consolidation-report.md)
para los resultados A/B, diferencias físicas no funcionales y pruebas.

## Ampliación M4.2 de cartera

El consolidado incorpora la captura CARTERA por sucursal, cuatro importes
independientes, conteos por formato, publicación versionada e idempotencia en
el evento Legacy existente. `legacy_publicacion_cartera` es el único objeto de
persistencia nuevo; no sustituye las tablas de captura. El formato EXCEL
conserva su alcance por propietario y sus reglas V/F.

Esta ampliación no actualiza una base existente ni habilita el piloto. Las
identidades financieras se aprovisionan exclusivamente en el laboratorio
desechable. Véase [M4.2 · Resultados y límites](m4.2-resultados.md) antes de
planificar cualquier instalación o migración autorizada.

## Desarrollo local con Docker Compose

Usar [`.env.example`](../.env.example) para crear un `.env` local nuevo y reemplazar
los marcadores, sin sobrescribir un archivo existente. Configurar `POSTGRES_DB`, `POSTGRES_USER` y
`POSTGRES_PASSWORD`, sin sobrescribir uno existente ni publicar sus valores.
Desde la raíz:

```powershell
docker compose config --quiet
docker compose up -d db
docker compose ps
```

El puerto se publica solo en loopback: `localhost:5433` por defecto. Si se
cambia `POSTGRES_PORT`, el backend debe utilizar el mismo valor. Spring Boot no
carga `.env` automáticamente; Compose tampoco exporta sus variables al proceso
local del backend. Para un `.env` local de confianza con entradas simples,
cargar únicamente las variables necesarias desde la raíz y arrancar el backend:

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^(POSTGRES_DB|POSTGRES_USER|POSTGRES_PASSWORD|POSTGRES_PORT|SPRING_PROFILES_ACTIVE|SERVER_ADDRESS|BOOTSTRAP_ADMIN_ENABLED|BOOTSTRAP_ADMIN_NOMBRE|BOOTSTRAP_ADMIN_CORREO|BOOTSTRAP_ADMIN_PASSWORD)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
    }
}
Set-Location backend
.\mvnw.cmd spring-boot:run
```

La conexión predeterminada es
`jdbc:postgresql://localhost:${POSTGRES_PORT:5433}/${POSTGRES_DB:webjudicial}`.
`POSTGRES_PASSWORD` debe existir en el entorno del proceso. Hibernate valida el
esquema; Flyway y SQL init permanecen deshabilitados en el arranque normal.

```powershell
docker compose ps
docker compose logs db
docker compose stop
docker compose start
```

`docker compose down` retira contenedores y red, conservando `postgres_data`.
No utilizar `docker compose down -v`: elimina los datos locales. Los scripts de
inicialización solo se ejecutan sobre un directorio de datos vacío; actualizar
una base existente requiere el procedimiento incremental autorizado descrito arriba.

El ejemplo usa `dev` como único perfil para las cookies HTTP del proxy Angular
local y fija `SERVER_ADDRESS=127.0.0.1`. No habilita Legacy, H2B ni datos de prueba.
Bootstrap permanece desactivado: los tres campos comentados de Admin solo se
configuran para un aprovisionamiento inicial autorizado. En un entorno operativo
se conservan HTTPS y cookies seguras, sin reutilizar este perfil local.
