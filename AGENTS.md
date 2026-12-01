# AGENTS.md — FFDL Portal Judicial

## 1. Contexto del proyecto

FFDL Portal Judicial (webJudicial) es un sistema para
administrar expedientes judiciales de créditos de FFDL
Guatemala.

El proyecto ya contiene código funcional. NO debe
reconstruirse desde cero.

Equipo de desarrollo: 2 personas.

Objetivos:
- Gestionar expedientes judiciales por sucursal.
- Administrar demandados y grupos de crédito.
- Registrar actuaciones y documentos.
- Conservar trazabilidad y auditoría.
- Aplicar permisos por rol y sucursal.
- Integrar datos del sistema antiguo FoxPro/MySQL.
- Ofrecer una interfaz Angular conectada al backend.

## 2. Tecnologías existentes

Backend:
- Java 25.
- Spring Boot 4.1.2.
- Spring Security.
- Sesiones del servidor con cookies seguras y CSRF.
- BCrypt.
- Spring Data JPA.
- Maven Wrapper.
- JUnit y Testcontainers.

Base de datos:
- PostgreSQL 17.
- Docker Compose.
- Migraciones SQL controladas.

Frontend:
- Angular 22.
- TypeScript 6.
- SCSS.
- pnpm 12.16.1.

Repositorio:
- Monorepo Git.
- GitHub.
- Frontend desplegado mediante Vercel.

Conservar las versiones existentes salvo que exista una
necesidad técnica justificada y autorizada.

## 3. Arquitectura

Backend: monolito modular por dominio.

Estructura general:
- controller
- dto
- entity
- repository
- service

Mantener separación de responsabilidades.

No introducir microservicios, patrones complejos,
frameworks adicionales ni dependencias innecesarias.

Frontend:
- Organización por funcionalidades.
- Componentes reutilizables en components/.
- Servicios compartidos en core/.
- Rutas con carga diferida cuando corresponda.

Respetar también frontend/AGENTS.md.

## 4. Reglas de negocio

### Expedientes

- Cada expediente pertenece a una sucursal.
- La identificación lógica es sucursal + correlativo.
- Un correlativo puede repetirse en distintas sucursales.
- No puede repetirse dentro de una misma sucursal.
- La fecha de traslado jurídico es opcional; conservar fechas válidas y admitir
  NULL si está ausente, sin generar fechas ni sustituirla por la de presentación.
- Conservar las relaciones entre casos, demandados,
  grupos, actuaciones y documentos.

### Demandados

- Cada demandado pertenece a un expediente.
- Los importes financieros son individuales.
- No asumir que integrantes de un crédito grupal
  tienen saldos iguales.
- No permitir reasignaciones que comprometan el
  historial judicial.

### Grupos

- Los grupos representan agrupaciones de crédito.
- El código del grupo es único según el esquema actual.
- Actualmente su sucursal se deduce del caso relacionado.
- La tabla grupos no tiene sucursal_id.

Decisión funcional:
- Admin: administración global.
- Asistente y Asesor legal: consultar, crear y modificar grupos
  de su propia sucursal.
- Ningún rol puede eliminar físicamente grupos.
- Asistente y Asesor legal no pueden trasladarlos ni cambiar
  su vinculación mediante operaciones reservadas a Admin.

La creación por Asistente y Asesor legal se realiza mediante
el registro completo o la vinculación de un grupo nuevo a un
caso de su sucursal, en la misma transacción. La sucursal se
deduce del caso. La creación independiente sigue reservada a Admin.

No realizar cambios de esquema sin autorización.

### Actuaciones

- Pertenecen a un expediente.
- Pueden afectar al expediente completo o a
  un demandado individual.
- El historial debe conservar fechas y autores.
- No confundir crédito grupal con alcance de actuación.

### Documentos

- Deben conservar su relación con el expediente.
- El objetivo es vincularlos también con la actuación
  que originó cada documento.
- Actualmente esa relación todavía no existe.
- La carga y descarga autorizada de archivos ya está disponible.

## 5. Seguridad y permisos

Roles existentes:
1. Admin
2. Asistente
3. Asesor legal
4. Gerente de sucursal
5. Gerencia general
6. Auditoria
7. Jefe de operaciones

Reglas:
- Admin tiene alcance global.
- Asistente y Asesor legal tienen permisos equivalentes de
  creación, consulta y modificación en su propia sucursal,
  salvo operaciones especiales reservadas a Admin.
- Gerente de sucursal solo tiene lectura de su sucursal.
- Gerencia general, Auditoria y Jefe de operaciones tienen
  lectura global, sin permisos de escritura.
- La administración de usuarios y la escritura de roles y sucursales se
  reservan a Admin. Estados es de consulta para todos los roles autorizados.
- Admin, Asistente y Asesor legal con el alcance operativo correspondiente
  pueden crear y editar Tipos de juicio, Tipos de garantía, Oficiales y
  Juzgados. Solo Admin puede eliminarlos si no tienen referencias.
- Categorías de documentos conserva su permiso efectivo de creación y edición
  para esos mismos roles y de eliminación para Admin si no tiene referencias.
  La ratificación funcional de ese catálogo está pendiente.
- La lectura del módulo de auditoría sigue reservada a Admin.
- Ningún rol puede eliminar físicamente casos, demandados,
  actuaciones, documentos o grupos. La baja lógica está pendiente.
- No permitir acceso fuera del alcance efectivo de cada rol.
- La autorización real debe ejecutarse en Spring Boot.
- Las restricciones visuales de Angular no sustituyen
  las verificaciones del backend.

No modificar permisos de otros roles sin autorización.

Validar permisos tanto en rutas HTTP como en los
servicios donde corresponda.

No confiar en identificadores de usuario o sucursal
proporcionados por el cliente.

La vista previa conserva la sesión del Admin original y siempre
es de solo lectura, incluso si selecciona Admin. El rol y la
sucursal efectivos proceden del contexto temporal del servidor.
Permitir fichas individuales autorizadas, conservar el contexto
al recargar y descartar datos/respuestas al cambiar de contexto,
también entre pestañas. Volver a Admin restaura el acceso original.
Conservar CSRF, revisión de contexto, caducidad y bloqueos existentes.

## 6. Integridad y concurrencia

Se utiliza @Version en:
- casos
- demandados
- grupos

Conservar el versionado optimista y las validaciones
de concurrencia existentes.

Cuando exista conflicto:
- No sobrescribir modificaciones.
- Conservar los datos anteriores.
- Responder con el error apropiado.
- Mantener la integridad transaccional.

Respetar restricciones UNIQUE, claves foráneas y
bloqueos existentes.

No eliminar datos ni modificar relaciones de manera
destructiva.

## 7. Auditoría

Registrar cambios relevantes con:
- Usuario responsable.
- Fecha y hora.
- Entidad afectada.
- Acción realizada.
- Valores anteriores y nuevos cuando corresponda.

Las operaciones críticas y su auditoría deben
mantenerse en la misma transacción.

Antes de implementar auditoría adicional, revisar
la existente para evitar duplicaciones.

## 8. Base de datos

El esquema principal está en:
database/DB_judicial.sql

Las migraciones están en:
database/migrations/

Reglas:
- No borrar tablas.
- No eliminar registros existentes.
- No recrear bases de datos con información.
- No modificar volúmenes Docker.
- No ejecutar migraciones automáticamente.
- No asumir que Flyway está habilitado.
- No usar ddl-auto=create ni update.

Preferir migraciones incrementales y compatibles.

Toda migración debe explicar:
- Objetivo.
- Cambios propuestos.
- Compatibilidad.
- Riesgos.
- Validación.
- Procedimiento de recuperación.

## 9. Frontend

El frontend combina módulos integrados con Spring Boot
y módulos pendientes. Verificar cada funcionalidad;
no asumir que una pantalla ya está conectada.

Conservar:
- Componentes reutilizables.
- Estructura por funcionalidades.
- Rutas existentes.
- Formularios.
- Tablas.
- Filtros.

Identidad visual:
- Azul: #00234B
- Amarillo: #FFDE6A
- Blanco: #FFFFFF

La fuente visual oficial y obligatoria del frontend es:
https://www.figma.com/design/elduU9d8AJ2YnjV0eVsBrA/FFDL-%7C-Portal-Judicial-%E2%80%94-Propuesta-de-interfaz?node-id=0-1&p=f

Antes de crear o modificar visualmente una pantalla,
consultar su marco correspondiente en ese archivo,
incluyendo estructura, tipografía Inter, colores,
componentes y espaciado. Las capturas de conversaciones
son evidencia complementaria; no sustituyen el marco.

Adaptar la referencia a Angular y reutilizar los
componentes y recursos existentes. No trasladar el
posicionamiento absoluto del prototipo sin adaptarlo.

Figma gobierna la presentación. Los contratos HTTP,
reglas de negocio, permisos, autenticación, auditoría y
protecciones de concurrencia del sistema gobiernan el
funcionamiento y deben conservarse.

No copiar datos ficticios, identidades de demostración
ni funciones pendientes del prototipo. Conservar las
funcionalidades reales que no aparecen en Figma mediante
una adaptación coherente y documentar las diferencias.

Verificar diseño adaptable, accesibilidad WCAG AA y
estados de carga, error y ausencia de datos.

No asumir que una funcionalidad diseñada en Figma
ya está implementada.

## 10. Pruebas

Cada modificación relevante debe incluir pruebas.

Backend:
- Pruebas unitarias.
- Pruebas de integración.
- Pruebas de autorización.
- Pruebas de integridad.
- Pruebas de concurrencia cuando corresponda.

Comando:
cd backend
./mvnw verify

En Windows:
mvnw.cmd verify

Frontend:
cd frontend
pnpm build
pnpm test --watch=false

Las pruebas de integración usan PostgreSQL aislado
mediante Testcontainers.

No ejecutar pruebas contra bases de producción.

No afirmar que las pruebas pasan si no se ejecutaron.

Si alguna prueba falla, identificar si el problema
es nuevo o ya existía.

## 11. Procedimiento obligatorio

Antes de modificar código:

1. Revisar el estado del repositorio.
2. Leer las clases y archivos relacionados.
3. Identificar funcionalidades existentes.
4. Revisar pruebas relevantes.
5. Evaluar riesgos.
6. Proponer el cambio mínimo necesario.

Durante la implementación:

1. Respetar la arquitectura actual.
2. Evitar duplicación de lógica.
3. Mantener compatibilidad.
4. Agregar validaciones.
5. Incorporar pruebas relevantes.
6. Evitar cambios fuera del alcance solicitado.

Después:

1. Ejecutar pruebas.
2. Revisar errores.
3. Verificar que no se afectaron otros módulos.
4. Resumir los cambios realizados.
5. Informar los pendientes.

## 12. Restricciones

NO realizar automáticamente:
- git commit
- git push
- merge
- despliegues
- migraciones sobre bases existentes
- eliminación de datos
- cambios de infraestructura
- modificaciones de secretos

Estas acciones requieren autorización expresa.

No modificar archivos .env reales.

No sobrescribir cambios existentes del usuario.

No actualizar dependencias sin justificación.

No ejecutar acciones destructivas.

## 13. Forma de trabajar

Trabajar por fases.

No comenzar una fase nueva hasta que el usuario
revise los resultados de la anterior.

Si falta una decisión de negocio importante,
detener la implementación y solicitar confirmación.

Al terminar una tarea, entregar:

1. Resumen de cambios.
2. Archivos modificados.
3. Pruebas ejecutadas y resultados.
4. Riesgos identificados.
5. Pendientes.
6. Recomendación del siguiente paso.

Responder en español, con explicaciones técnicas
precisas y fáciles de entender.
