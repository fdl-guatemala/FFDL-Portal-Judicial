# Base de datos

`database/DB_judicial.sql` contiene el esquema e inserción de roles iniciales; no se detectaron cargas de datos de producción en los scripts SQL. Compose lo monta en modo lectura para inicializar un volumen vacío.

`database/migrations/001_versiones.sql` añade columnas de control de concurrencia. Es manual, transaccional y no idempotente: revisar el esquema actual y preparar un respaldo privado antes de aplicarla, con la aplicación detenida. No ejecutarla si las columnas ya existen. Ver `backend/CONCURRENCIA.md` desde la raíz.

La Fase 2C agrega `database/migrations/002_versiones_actuaciones_documentos_usuarios.sql`: columnas de versión para actuaciones, documentos y usuarios. Es aditiva, transaccional, manual y con espera de bloqueos limitada. No se ha ejecutado sobre bases existentes; su aplicación real necesita autorización adicional. El backend actualizado exige estas columnas antes de arrancar por `ddl-auto=validate`. Respaldo, comprobación de base objetivo, detención de escritores, validación y recuperación están descritos en [CONCURRENCIA.md](../backend/CONCURRENCIA.md).

Flyway está desactivado. No se renombran ni se mueven los SQL: Maven usa `../database` para copiarlos al classpath de pruebas. Esta preparación no aplica scripts ni modifica bases de datos.

La migración manual `database/migrations/004_categorias_documentos.sql` agrega la
categoría textual temporal de documentos. La migración
`database/migrations/005_categorias_documentos_catalogo.sql` la reemplaza por la
FK `documentos.categoria_id` y crea el catálogo administrable
`categorias_documento`; debe aplicarse únicamente después de 004, con respaldo y
la aplicación detenida. No repetir ninguna de las dos migraciones después de un
`COMMIT`.
