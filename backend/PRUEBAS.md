# Configuracion aislada de pruebas

Requisitos: JDK 25, Docker en ejecucion y acceso inicial a Maven Central/Docker Hub.
No se necesitan variables de PostgreSQL, JWT ni credenciales de desarrollo.

Desde `backend`:

```powershell
.\mvnw.cmd test
```

En IntelliJ: recargar el proyecto Maven tras cambiar el POM. Ejecutar los tests
de `src/test/java` con JUnit, o el objetivo Maven `test`. Usar el modulo backend
y JDK 25. No es necesario seleccionar un perfil ni configurar una BD local.
El procesamiento Maven de recursos de test debe estar habilitado: copia el
esquema existente de `../database/DB_judicial.sql` a `test-db` en el classpath.
Si el runner de IntelliJ no copia estos recursos, delegar la ejecucion a Maven.

El classpath de pruebas tiene configuracion independiente y un inicializador
registrado en `META-INF/spring.factories`, utilizado por los contextos Spring Boot
tambien fuera de Maven. Fuerza el perfil exclusivo `test`, conexion y credenciales
del contenedor y desactiva AdminBootstrap, DevSeed, Flyway y SQL init de Spring.
Una guarda previa a crear los beans rechaza cambios de conexion o reactivaciones.
La URL de reserva apunta a un puerto cerrado, nunca a la configuracion local.

Testcontainers 2.0.5 (version gestionada por Spring Boot) crea PostgreSQL 17 Alpine
con puerto aleatorio, credenciales efimeras y sin montar volumenes existentes.
El esquema se inicializa una vez por contenedor con el SQL de produccion sin
modificarlo. Hibernate solo valida. No hay H2 ni fallback a una BD externa.
Si Docker, la imagen o el script no estan disponibles, los contextos fallan;
las pruebas no se omiten automaticamente.

Se comparte un contenedor nuevo por JVM para la suite; no se reutiliza entre
ejecuciones y se elimina al cerrar la JVM (Testcontainers/Ryuk tambien realiza
limpieza). Las pruebas de integracion existentes mantienen transacciones con
rollback. JUnit se ejecuta sin paralelismo para evitar interferencias entre
contextos y fixtures. Las futuras pruebas que escriban deben conservar rollback.
Las pruebas unitarias puras usan mocks y no arrancan Docker.

Todos los cambios de infraestructura y dependencias son de alcance `test`;
no afectan al artefacto de produccion, Docker Compose ni sus datos/volumenes.
