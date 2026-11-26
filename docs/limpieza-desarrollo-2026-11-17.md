# Limpieza controlada de PostgreSQL de desarrollo

Ejecutada el 17 de noviembre de 2026, con autorización expresa para retirar datos
de prueba. No es una migración de datos reales ni una modificación del esquema.

## Destino verificado

- Base: `webjudicial`, usuario PostgreSQL `webjudicial`.
- Servidor local: `127.0.0.1:5433`, PostgreSQL 17.11.
- Docker Desktop local, contexto `desktop-linux`, transporte named pipe local.
- Proyecto Compose: `webjudicial-dev`, servicio `db`.
- Contenedor: `webjudicial-dev-db-1`, ID
  `f6dadf50fb0f58d40603a855f73d87765bdc7d75f752a309ad9ee681be1cf9bd`.
- Imagen: `postgres:17-alpine`; puerto publicado solo en loopback.
- Las etiquetas Compose apuntan al directorio y `compose.yaml` de este proyecto.
  La configuración no secreta de `.env` coincide con la conexión y la base.

Se revisaron AGENTS.md y Git antes de actuar. Se comprobaron las 16 tablas públicas,
19 claves foráneas, ausencia de triggers de usuario y conexiones existentes.
No se seleccionó otra base, esquema operativo, proyecto o volumen.

## Respaldo previo y restauración probada

Directorio **fuera del repositorio**:

```text
C:\Users\Practicante2026\Documents\FFDL-backups\webjudicial-cleanup-20261117\
```

Archivo principal: `webjudicial-before.dump`, formato custom de `pg_dump`,
46.466 bytes. SHA-256:

```text
7210A693DDBC159A806A42EB248C4C4A99F819F09E1FFD7069447F4B6264F627
```

Se verificó su catálogo con `pg_restore --list` y se restauró realmente con
`pg_restore --exit-on-error` en PostgreSQL 17 aislado. El verificador temporal
usó red desactivada, sin puertos publicados y almacenamiento tmpfs, sin volúmenes
persistentes. Conteos y huellas agregadas de **las 16 tablas coincidieron** con
la base de origen antes de limpiar. Se cerró y eliminó automáticamente únicamente
ese verificador al finalizar; el contenedor original siguió en ejecución.

El directorio externo conserva además catálogo del archivo, esquema antes/después,
huellas de datos antes/después, `cleanup-reviewed.sql`, resultado transaccional y
logs del arranque de validación. No se guardó el dump ni credenciales en Git.
El respaldo contiene el estado anterior, incluidos usuarios y datos de prueba;
debe mantenerse bajo acceso autorizado.

## Operación realizada y conteos

La limpieza se ejecutó en una única transacción con bloqueo exclusivo de las
16 tablas, límites de espera/ejecución y `ON_ERROR_STOP`. Antes de los DELETE,
guardas SQL comprobaron destino, número de tablas, administrador seleccionado y
conteos/huellas contra el respaldo ya restaurado. Cualquier diferencia habría
abortado y revertido todo. Se usaron DELETE en orden de dependencias, sin CASCADE,
TRUNCATE, DROP, cambios de claves, desactivación de restricciones o reinicio de IDs.
La ejecución terminó con **COMMIT**.

| Tabla | Antes | Eliminados | Estado final |
|---|---:|---:|---:|
| actuaciones | 6 | 6 | 0 |
| auditoria | 24 | 24 | 0 |
| casos | 5 | 5 | 0 |
| categorias_documento | 5 | 5 | 0 |
| correlativos_sucursal | 0 | 0 | 0 |
| demandados | 8 | 8 | 0 |
| documentos | 4 | 4 | 0 |
| estados | 4 | 0 | 4 |
| grupos | 1 | 1 | 0 |
| juzgados | 4 | 4 | 0 |
| oficiales | 1 | 1 | 0 |
| roles | 7 | 0 | 7 |
| sucursales | 2 | 2 | 0 |
| tipos_garantia | 1 | 1 | 0 |
| tipos_juicio | 1 | 1 | 0 |
| usuarios | 13 | 12 | 1 |
| **Total eliminado** | | **74** | |

La tabla de auditoría contenía datos cubiertos por la confirmación de que todos
los registros operativos eran de prueba. La trazabilidad de esta limpieza queda
en el respaldo, SQL revisado, log de resultado y este informe, fuera de las
auditorías operativas de prueba retiradas.

## Elementos conservados

- **Administrador ID 2**, activo, rol Admin, alcance global y BCrypt. Se comparó
  la huella de su fila completa antes/después, incluida contraseña, correo, rol,
  versión y fechas: permaneció exactamente igual.
- Siete roles: Admin, Asistente, Asesor legal, Gerente de sucursal, Gerencia
  general, Auditoria y Jefe de operaciones; sin modificaciones de permisos.
- Cuatro estados funcionales: En proceso, Finalizado, Suspendido y Reabierto.
  Se conservaron porque son catálogo funcional y el portal no habilita su creación
  o edición; eliminarlos no permitiría recrearlos desde la aplicación actual.
- Las 16 tablas, 19 claves foráneas, índices, restricciones, propietarios y
  configuración técnica. Los dumps de esquema antes/después coincidieron,
  normalizando únicamente las claves aleatorias `\restrict` de pg_dump.
- Secuencias sin RESTART ni reducción. La validación de altas consumió algunos
  IDs normales; no se retrocedieron para evitar reutilizar identificadores.
- No existían tablas de historial Flyway/Liquibase en esta base; no se creó,
  eliminó ni alteró un historial. Flyway permaneció desactivado.

El Admin ID 1 tenía formato de contraseña anterior a BCrypt; el Admin ID 162
pertenecía al seed. Se conservaron las credenciales existentes del Admin no-seed
ID 2, sin resetear contraseñas ni crear un administrador permanente nuevo.

## Inicialización revisada

`DB_judicial.sql` inserta los siete roles al inicializar una base nueva. No se
volvió a ejecutar ese archivo sobre la base actual ni se recrearon volúmenes.
`AdminBootstrap` solo corre si se activa explícitamente y requiere un rol Admin
existente; no sustituye una cuenta existente incompatible. `DevSeed` requiere
perfil dev, bandera y contraseña explícitos y genera usuarios/expedientes de prueba.

En `.env`, `BOOTSTRAP_ADMIN_ENABLED=false` y `DEV_SEED_ENABLED=false`. No se editó
ese archivo. El arranque de validación forzó ambos inicializadores a false, además
de Flyway, SQL init e importadores. Mantener desactivado el seed también en la
configuración de ejecución del IDE para no volver a generar pruebas al reiniciar.

## Validaciones ejecutadas

1. Arranque real del JAR de Spring Boot en `127.0.0.1:18080`, perfil dev exclusivo,
   con Hibernate validando el esquema y sin seed/bootstrap/migraciones/importadores:
   **correcto**. Se cerró solo este proceso temporal después de verificar.
2. Validación HTTP real con cuenta Admin temporal y contraseña aleatoria solo en
   memoria, sin modificar la cuenta conservada:
   - `/api/auth/me` sin sesión: 401.
   - Obtención de CSRF: 204.
   - Login: 200; sesión autenticada: 200; lectura de roles: 200.
   - Creación sin token CSRF: 403.
   - Creación de sucursal y caso: 201; consulta del caso: 200.
   - Logout: 204; sesión cerrada: 401.
3. Se retiraron específicamente la cuenta, sucursal, caso, contador y auditorías
   creados para la validación. No quedaron registros operativos de esa prueba.
4. Conteos finales: solo Admin ID 2, siete roles y cuatro estados; resto de tablas
   vacías. La fila del administrador siguió idéntica al respaldo tras esa prueba.
5. El backend original en puerto 8080 permaneció activo y devolvió CSRF 204 al
   terminar. No se cerraron otros procesos Java ni se alteró el frontend.
6. Pruebas Maven pertinentes, puramente unitarias:

   ```text
   -Dtest=DevSeedTests,AdminBootstrapTests,SesionCookiesTests verify
   ```

   **10 pruebas aprobadas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS**.
   Compilación/empaquetado correctos. No se ejecutó la suite global ni pruebas
   contra producción. Los avisos de Mockito/agente Java y HTTP 401 de metadatos
   de repositorios no impidieron la verificación.

**Límite de autenticación:** no se dispone de la contraseña del Admin ID 2 en la
configuración revisada. Su actividad, rol y hash se conservaron y comprobaron,
pero el login con esa contraseña habitual debe validarlo el usuario. La prueba
HTTP utilizó exclusivamente la cuenta temporal retirada después, no un cambio
de credenciales ni una afirmación de haber autenticado al Admin conservado.
Tampoco se realizó una revisión visual de navegador.

Los registros de documentos fueron eliminados; no se borraron archivos físicos.
No se modificaron MySQL legacy, otros proyectos, volúmenes, importador histórico,
frontend, secretos o migraciones, ni se inició la carga real. No hubo commits,
push o despliegues. Los cambios locales de Git previos se conservaron.

## Restauración del estado anterior — procedimiento, no ejecutado en la base original

La restauración completa devuelve **también los datos de prueba eliminados** y
reemplaza los objetos/datos del dump. Requiere autorización expresa y un respaldo
del estado vigente antes de ejecutarla, especialmente si ya se cargaron datos reales.

1. Volver a verificar identidad del contenedor, etiquetas Compose y publicación
   local; detener los backends de este proyecto y evitar escrituras concurrentes.
   No detener ni eliminar volúmenes o contenedores de otros proyectos.
2. Validar SHA-256 del archivo contra el valor anterior y listar su contenido.
3. Respaldar primero cualquier estado nuevo que deba conservarse.
4. Copiar el dump y restaurar únicamente `webjudicial` en el contenedor verificado:

   ```powershell
   docker cp 'C:\Users\Practicante2026\Documents\FFDL-backups\webjudicial-cleanup-20261117\webjudicial-before.dump' webjudicial-dev-db-1:/tmp/restore-authorized.dump
   docker exec webjudicial-dev-db-1 pg_restore --clean --if-exists --single-transaction --exit-on-error -U webjudicial -d webjudicial /tmp/restore-authorized.dump
   ```

5. Exigir salida 0, comparar conteos/huellas con `before-fingerprints.txt`, confirmar
   administrador/roles/esquema e iniciar Spring Boot sin seed, bootstrap ni Flyway.
   Verificar autenticación y aplicación antes de reabrir el acceso.

La restauración probada durante esta tarea fue solo en el verificador temporal;
los comandos anteriores **no se ejecutaron contra la base limpiada**.

## Archivos y pendientes

Se añadió únicamente este informe al código versionable. El respaldo, SQL de
limpieza, evidencia y copia de este informe están en el directorio externo indicado.
La herramienta temporal de verificación se dejó en `backend/target/legacy-review/`
(artefactos de trabajo, sin contraseñas incrustadas). No se cambiaron fuentes o `.env`.

Siguiente paso: que el usuario confirme el acceso con el Admin conservado y prepare
los catálogos/sucursales reales mediante el flujo autorizado. No se inició esa
configuración ni la migración histórica; los importadores siguen desactivados.
