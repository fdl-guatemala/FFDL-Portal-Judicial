# Informe de consolidación del esquema

Fecha de validación: 1 de diciembre de 2026.

Nota posterior: este informe conserva la comparación previa a M4.2. La
ampliación autorizada añade la publicación de cartera por sucursal y lleva el
consolidado a 28 tablas. Véase [M4.2 · Resultados](m4.2-resultados.md) para el
estado y las pruebas posteriores; los conteos originales siguientes son
evidencia histórica.

## Alcance

`database/schema.sql` define 27 tablas, 20 índices explícitos, 19 generadores
IDENTITY, una función y un trigger. Incluye el esquema judicial y los objetos
de preparación Legacy, retención, disposición, suspensiones, evidencia de
purga y auditoría de exportaciones. `database/data.sql` contiene siete roles,
tres estados y cinco categorías de documentos; no inserta usuarios, sucursales
de prueba ni datos judiciales o financieros.

No se añaden roles PostgreSQL, permisos GRANT, extensiones ni vistas: los
scripts versionados no definen ninguno. El lenguaje `plpgsql` disponible en
PostgreSQL es el que requiere el trigger de inmutabilidad.

## Método y resultado A/B

- **A, historial:** PostgreSQL 17.11 temporal. Se tomó
  `database/DB_judicial - copia.bak` como base de trabajo y se retiraron en una
  fixture temporal las seis columnas `version` que ya estaban anticipadas en
  esa copia. Se ejecutaron, sin modificar, todos los 13 scripts de
  `database/migrations/` en orden, incluyendo 006 solo en esta base efímera.
  La migración 006 requirió una sucursal QA sintética con ID 901.
- **B, consolidado:** otra base PostgreSQL 17.11 temporal inicializada solo
  con `schema.sql` y `data.sql`.
- **pg_dump:** `pg_dump --schema-only --no-owner` produjo
  1.723 líneas equivalentes en A y B, sin diferencias tras excluir los tokens
  variables `\restrict` y `\unrestrict` del formato de salida.
- **Catálogos PostgreSQL:** coincidieron relaciones, columnas visibles y su
  orden, tipos/defaults/nulabilidad, restricciones, índices, funciones,
  triggers, configuración y propiedad de secuencias, privilegios de tablas y
  rutinas, y extensiones.
- **Datos iniciales:** coinciden los valores de roles, estados y categorías.
  Los usuarios QA y la sucursal sintética presentes en A por la migración 006
  no se incorporaron a B.

### Diferencia física no funcional

La columna `documentos.categoria_id` tiene `attnum` 12 en A y 11 en B. En A,
la migración 004 crea una columna textual temporal y la 005 la elimina antes de
añadir `categoria_id`, dejando un hueco físico en `pg_attribute`. La
consolidación crea directamente las columnas finales, sin reproducir ese hueco.
El orden visible de columnas, el resultado de `pg_dump`, constraints, índices y
comportamiento son equivalentes; no se considera una diferencia funcional.

La base A es una reconstrucción de laboratorio, no una copia de producción.
La inspección anterior de desarrollo descrita abajo fue de solo lectura;
no se conectó ni modificó ninguna base de producción.

## Inconsistencias y límites identificados

- La copia histórica ya incluye las columnas de versión de 001/002 y
  `DB_judicial.sql` ya tiene el catálogo final de documentos de 004/005; por eso
  ninguna es un punto de partida válido para reejecutar literalmente todo el
  historial sin reconstrucción.
- `legacy_privado.bloquear_lote_excel` es requerido por el código de
  preparación Legacy, pero no está definido en las migraciones versionadas;
  la verificación estricta de esa función aparece en el laboratorio. No se
  agregó ni habilitó esa operación: `legacy.preparacion.enabled` conserva su
  valor desactivado.
- Las propuestas de laboratorio y las funciones experimentales de H2B no se
  incorporaron al esquema. Se conserva el modelo final respaldado por las
  migraciones; no se habilitó ninguna escritura histórica.
- El proyecto declara PostgreSQL 17. La comparación A/B y las pruebas de
  inicialización con Compose y Testcontainers se verificaron en 17.11; la
  inicialización Spring y el arranque normal también se comprobaron en 18.6.
  No se probaron otras versiones mayores.

## Validación del esquema consolidado

- PostgreSQL 17.11 ejecutó los dos scripts desde el punto de inicialización
  de la imagen oficial. El inventario confirmó 27 tablas, 196 restricciones
  (40 claves foráneas), 70 índices totales, 19 secuencias, una función y un
  trigger de aplicación. Quedaron siete roles de aplicación, tres estados,
  cinco categorías y cero usuarios. El catálogo de Flyway quedó ausente.
- El cuerpo de la función de inmutabilidad conserva el literal entre
  comillas simples requerido por el parser SQL de Spring y los saltos de
  línea de la migración 010. La comparación A/B de PostgreSQL confirmó
  el mismo cuerpo de función. `SpringSqlSchemaInitializationTests` verifica
  que Spring envía la función como una sola sentencia.
- Los arranques previos con PostgreSQL 18.6 comprobaron el perfil explícito
  `schema-init`, seguido del arranque ordinario con Hibernate en modo `validate`.
  El esquema se mantuvo equivalente antes y después del arranque ordinario.
- `mvnw.cmd -o verify` compiló y empaquetó el backend en una copia limpia.
  Se aprobaron 878 pruebas y hubo 37 omisiones condicionadas, con cero fallos
  y errores. Tras igualar los saltos de línea de la función, se repitieron
  15 pruebas de inicialización, aislamiento y arranque. Las 15 aprobaron.
- `docker compose config --quiet` y `git diff --check` terminaron correctamente.

## Diferencias de la base de desarrollo

Una inspección anterior de solo lectura identificó 16 de las 27 tablas en la
base de desarrollo original. Faltaban diez tablas Legacy y la tabla de
auditoría de exportaciones, junto con sus objetos dependientes. Los catálogos
de estados y categorías diferían en valores e identificadores. Estos
resultados describen la instancia inspeccionada en ese momento. La validación
actual se hizo exclusivamente en PostgreSQL desechable. Cualquier
actualización de una instancia existente requiere un procedimiento separado.
