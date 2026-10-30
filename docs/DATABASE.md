# Base de datos

`database/DB_judicial.sql` contiene el esquema e inserción de roles iniciales; no se detectaron cargas de datos de producción en los scripts SQL. Compose lo monta en modo lectura para inicializar un volumen vacío.

`database/migrations/001_versiones.sql` añade columnas de control de concurrencia. Es manual, transaccional y no idempotente: revisar el esquema actual y preparar un respaldo privado antes de aplicarla, con la aplicación detenida. No ejecutarla si las columnas ya existen. Ver `backend/CONCURRENCIA.md` desde la raíz.

Flyway está desactivado. No se renombran ni se mueven los SQL: Maven usa `../database` para copiarlos al classpath de pruebas. Esta preparación no aplica scripts ni modifica bases de datos.
