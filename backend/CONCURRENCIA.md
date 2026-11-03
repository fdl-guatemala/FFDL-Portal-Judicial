# Versionado y concurrencia

## Ampliacion Fase 2C: actuaciones, documentos y usuarios

Los seis modulos usan ahora `@Version Long` y el mismo contrato de version
esperada: GET/POST/PUT devuelven `version`; POST no la exige ni la asigna desde
el cliente; PUT la exige en el JSON. Ausente/negativa en PUT: 400; obsoleta: 409.
La autorizacion y visibilidad se validan antes de comparar con el estado actual.
Los controladores conservan rutas, campos obligatorios y permisos anteriores.

DELETE de usuarios requiere `DELETE /api/usuarios/{id}?version={version}`.
Para un destino autorizado, existente y distinto del actor: version ausente,
negativa, no numerica o fuera de rango Long produce 400; obsoleta produce 409.
El Service exige tambien version en llamadas internas; no existe una sobrecarga
que permita omitirla. La autoeliminacion sigue prohibida (403) antes de comparar
version; un usuario inexistente sigue produciendo 404. Parametros no convertibles
se rechazan por MVC antes de entrar al Service. Las FK y el ultimo Admin siguen
protegidos. DELETE de actuaciones y documentos permanece prohibido.

Se conservan los bloqueos de actuaciones/documentos y sus relaciones, las recargas
y revalidaciones de pertenencia. UsuarioService conserva el bloqueo comun de la
fila Admin antes de autorizar y modificar. El versionado individual no sustituye
el bloqueo del ultimo administrador activo. No se modifica su tiempo de espera.
Los conflictos concurrentes de UsuarioController tambien se traducen a 409.

Versiones.exigir se ejecuta antes de cambiar datos o auditar. El flush anterior
a construir el DTO devuelve la version persistida. Los eventos permanecen en la
misma transaccion: conflicto de JPA, fallo de auditoria o error posterior revierten
datos, version y eventos. Se conserva la auditoria previa a cambiar rol/estado del
propio actor y no se registran contrasenas ni hashes. No se cambia la politica de
auditoria de actuaciones ni la regeneracion BCrypt existente: una actualizacion
de usuario puede incrementar version aunque sus valores administrativos coincidan.

### Compatibilidad y Angular futuro

Los PUT antiguos sin version dejan de ser validos; DELETE de usuarios tambien
cambia su contrato. Actualizar todos los consumidores antes de reabrir escrituras.
No mezclar escritores antiguos y nuevos: el backend antiguo no incrementa las
columnas nuevas. No hay actualizacion Angular en esta fase.

Ante 409, Angular debera conservar los datos del formulario, avisar del conflicto
y permitir consultar el registro actual para revisar las diferencias. No reemplazar
silenciosamente la version ni reenviar automaticamente el formulario antiguo.
El contador tecnico no reconstruye historia ni congela las entidades relacionadas.
Documentos sigue administrando metadatos, sin incorporar almacenamiento de archivos.

### Migracion 002: aplicacion manual FUTURA, no ejecutada en bases existentes

Objetivo: agregar version bigint NOT NULL DEFAULT 0 CHECK (version >= 0) a
actuaciones, documentos y usuarios. Script de aplicacion unica:
`database/migrations/002_versiones_actuaciones_documentos_usuarios.sql`.
No modifica 001, IDs, relaciones, fechas ni valores historicos. Cada fila previa
comienza en version 0; no se reconstruyen revisiones pasadas ni eventos de auditoria.
El SQL de inicializacion incluye las seis columnas para bases nuevas.

Procedimiento para una futura ventana AUTORIZADA:

1. Crear un respaldo privado de la base y verificar su restauracion en un entorno
   separado. Registrar cantidades de filas y esquema previo sin divulgar secretos.
2. Verificar host, puerto y nombre de la base objetivo mediante una conexion de
   lectura. Confirmar que las columnas de 001 ya existen y las tres de 002 no.
   No aplicar 001 o 002 sobre tablas que ya tengan sus columnas; no usar el SQL
   de inicializacion para actualizar bases con informacion.
3. Detener todas las instancias escritoras y procesos externos. No basta cerrar
   formularios. Obtener autorizacion expresa antes de aplicar a una base existente.
4. Ejecutar desde la raiz con conexion explicitamente seleccionada y credenciales
   fuera del comando/repositorio: `psql -X --dbname="<conexion-verificada>" -v ON_ERROR_STOP=1 -f database/migrations/002_versiones_actuaciones_documentos_usuarios.sql`.
   El marcador debe sustituirse por una conexion comprobada; no contiene una
   autorizacion para ejecutar el comando en esta fase.
   El script usa BEGIN/COMMIT y lock_timeout de 5s. Nunca se aplica al arrancar;
   Flyway continua deshabilitado.
5. Verificar las tres columnas, NOT NULL, DEFAULT 0 y CHECK; comparar cantidades,
   IDs, relaciones, fechas y valores de negocio. Las versiones iniciales deben ser
   0 y no nulas. Conservar auditoria y credenciales exactamente como estaban.
6. Instalar backend y consumidores compatibles antes de reabrir escrituras.
   `ddl-auto=validate` exige las columnas nuevas ANTES de arrancar este backend.

Riesgos: ALTER TABLE requiere bloqueos exclusivos; si no los obtiene a tiempo,
falla. La operacion es aditiva pero no elimina la necesidad de una ventana y
respaldo. No reintentar automaticamente ni ocultar columnas existentes con IF NOT
EXISTS, porque podria encubrir una estructura incorrecta.

Recuperacion: si cualquier sentencia falla, la transaccion no debe confirmarse;
psql con ON_ERROR_STOP y desconexion revierte la transaccion pendiente. En una
sesion interactiva ejecutar ROLLBACK antes de continuar y comprobar el esquema.
Si la migracion confirma y falla el despliegue, mantener escritores detenidos;
se puede volver al backend anterior conservando las columnas adicionales, pero
no se conserva entonces la nueva garantia de formularios. No borrar columnas
automaticamente. Una restauracion de respaldo requiere autorizacion y evaluacion
de escrituras posteriores para evitar perdida de datos.

### Verificacion Fase 2C

VersionesModulosTests cubre contratos HTTP/Service, POST sin version y con una
version enviada ignorada, PUT actual/antiguo/ausente/negativo, carreras de edicion,
conflictos JPA sin bloqueos de Service, rollback de datos/version/auditoria,
cambios administrativos y DELETE versionado. MigracionVersionesModulosTests
ejecuta el script real solo en un esquema temporal de Testcontainers y compara
historicos; tambien fuerza un error intermedio para comprobar rollback del DDL.
Se conservan las regresiones de ultimo Admin, JWT, bootstrap y DevSeed.
Resultado final de `mvnw.cmd -o verify` (03/11/2026): **BUILD SUCCESS**,
339 pruebas, 0 fallos, 0 errores y 0 omitidas; duracion 07:43.
Se agregan 34 casos a las 305 pruebas previas: 30 de VersionesModulosTests,
2 de MigracionVersionesModulosTests y 2 de manejo HTTP en AuthSecurityTests.
Las regresiones existentes permanecen aprobadas. La ejecucion preliminar tambien
termino correctamente (337 pruebas), antes de incorporar los dos casos HTTP finales.
Registro final: `backend/target/fase2c-verify-final.log`.

### Archivos de la Fase 2C

Rutas Java relativas a `backend/src/main/java/com/ffdl/webjudicial/`:

- `actuaciones/entity/Actuacion.java`, `actuaciones/dto/ActuacionDto.java`,
  `actuaciones/service/ActuacionService.java`.
- `documentos/entity/Documento.java`, `documentos/dto/DocumentoDto.java`,
  `documentos/service/DocumentoService.java`.
- `usuarios/entity/Usuario.java`, `usuarios/dto/UsuarioDto.java`,
  `usuarios/service/UsuarioService.java`, `usuarios/controller/UsuarioController.java`.
- `casos/controller/IntegridadExpedienteHandler.java`.

Esquema y recursos: `database/DB_judicial.sql`,
`database/migrations/002_versiones_actuaciones_documentos_usuarios.sql` (nuevo),
`backend/pom.xml`.

Pruebas relativas a `backend/src/test/java/com/ffdl/webjudicial/`:

- Nuevas: `concurrencia/VersionesModulosTests.java` y
  `concurrencia/MigracionVersionesModulosTests.java`.
- Adaptadas: `concurrencia/ConcurrenciaTests.java`, `auth/ActuacionServiceTests.java`,
  `auth/AuthSecurityTests.java`, `auth/AutorizacionSucursalTests.java`,
  `auth/ProteccionServiciosTests.java`, `auth/UltimoAdminServiceTests.java`,
  `auth/UltimoAdminTests.java`.

Documentacion: `backend/CONCURRENCIA.md`, `docs/DATABASE.md`,
`docs/ESTADO_PROYECTO.md`. Se preservan los cambios previos del repositorio.

## Contrato de casos, demandados y grupos

GET y POST/PUT devuelven `version` (entero largo, inicialmente 0). POST no requiere
version y no copia al registro un valor enviado por el cliente. PUT exige la
version de la ultima lectura, ademas del resto del DTO completo habitual:

```json
{"casoId": 10, "nombre": "Nombre corregido", "version": 3}
```

El ejemplo corresponde al PUT de un demandado. Para casos y grupos se mantienen
sus campos propios y se agrega igualmente `version`.
Sin version o con un valor negativo: HTTP 400. Version desactualizada: HTTP 409,
sin modificar datos ni registrar una auditoria exitosa. Volver a consultar y
resolver los cambios antes de reenviar; no reintentar automaticamente un
formulario antiguo sustituyendo solo su version. Los DTO de respuesta contienen
la version persistida tras el flush. Un PUT sin cambios efectivos puede conservar
version; `actualizadoEn` no sustituye este control. No hay campo version editable
en entidades ni se asigna el valor recibido del cliente al atributo `@Version`.

## Bloqueos

Solo las escrituras coordinan filas: actuacion/documento propio en edicion,
demandados involucrados, casos involucrados y grupos involucrados, en ese orden;
IDs ascendentes en cada conjunto. Se recargan las entidades al adquirir bloqueo
y se revalidan acceso por sucursal y pertenencia. Las lecturas no toman esos
bloqueos. El tiempo de espera PostgreSQL queda limitado a 5 segundos por bloqueo;
los conflictos de version y bloqueo se traducen a HTTP 409. Las restricciones
UNIQUE siguen siendo la proteccion final para correlativos y asignacion de grupo.
Es un protocolo de los servicios: SQL externo que no lo respete no queda protegido.
Auditoria y cambios conservan la misma transaccion; cualquier fallo causa rollback.

## Migracion manual de una base existente

Script: `database/migrations/001_versiones.sql` (desde la raiz del proyecto).
No se ejecuta automaticamente y no se aplico a la base de desarrollo durante
esta implementacion. El SQL de inicializacion ya incluye las columnas para bases
nuevas y para el contenedor temporal de pruebas.

1. Respaldar la base y comprobar que la restauracion es viable. Detener todas las
   instancias escritoras de la aplicacion y otros procesos que modifiquen tablas.
2. Comprobar conexion/identidad de la base objetivo y que las tres columnas aun no
   existan. El script es de aplicacion unica; no oculta ejecuciones repetidas.
3. Ejecutar con credenciales suministradas de forma segura, sin incluirlas en el
   repositorio ni en el comando (desde la raiz):

```text
psql -X -v ON_ERROR_STOP=1 -f database/migrations/001_versiones.sql
```

4. Si no obtiene los bloqueos en 5 segundos, la migracion falla y se revierte;
   resolver la actividad concurrente antes de repetir. No reintentar a ciegas.
5. Verificar columnas `bigint NOT NULL DEFAULT 0` en casos, demandados y grupos,
   comparando cantidades de registros con las previas. Cada fila previa conserva
   sus valores y recibe version 0. No se eliminan ni recrean tablas.
6. Desplegar el backend nuevo y los clientes que envian version antes de reabrir
   escrituras. Hibernate sigue en `validate`: el backend nuevo requiere migracion.

## Pruebas

Con Docker activo, desde `backend`: `./mvnw test` (Windows: `.\mvnw.cmd test`).
`ConcurrenciaTests` usa conexiones/transacciones independientes, latches y
observacion de espera real en PostgreSQL temporal; cubre ediciones, traslado,
reasignacion frente a actuaciones/documentos en ambos ordenes, correlativos y
grupos. Sus fixtures comprometidas se eliminan por IDs propios solo dentro del
contenedor, sin conexiones a desarrollo. Las otras pruebas conservan rollback.
