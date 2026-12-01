# Migraciones históricas

Estos scripts se conservan sin cambios como respaldo del historial y para
pruebas de regresión explícitas. No son el mecanismo de inicialización de bases
nuevas: algunas operaciones ya están incorporadas en los esquemas históricos y
no se pueden volver a aplicar sobre ellos.

El arranque normal de Spring Boot mantiene Flyway deshabilitado y no ejecuta
scripts SQL. Compose y Testcontainers usan `database/schema.sql` y
`database/data.sql`. Las pruebas de migración que necesitan estos archivos los
invocan de forma explícita en PostgreSQL desechable.

No ejecutar estos scripts sobre bases existentes ni sobre una base recién
inicializada con el esquema consolidado. Toda actualización de una base
existente requiere un procedimiento incremental independiente y autorizado.
