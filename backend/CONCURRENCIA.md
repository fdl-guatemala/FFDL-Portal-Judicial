# Versionado y concurrencia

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
