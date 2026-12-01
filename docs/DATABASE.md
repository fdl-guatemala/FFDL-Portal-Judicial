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

Para instrucciones de conexión y operación local, consulta
[PostgreSQL para desarrollo](POSTGRES-ORIGINAL.md).

Consulta también el [informe de comparación](schema-consolidation-report.md)
para los resultados A/B, diferencias físicas no funcionales y pruebas.
