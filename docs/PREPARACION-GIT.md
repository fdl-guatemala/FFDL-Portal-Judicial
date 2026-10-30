# Preparación del monorepo

## Cambios

- Un repositorio Git raíz en rama main; sin archivos en staging, commits ni remotos.
- Backend, frontend, SQL y Compose conservan sus rutas y configuración funcional.
- README anterior trasladado íntegramente a POSTGRES-ORIGINAL.md; ESTADO_PROYECTO.md trasladado íntegramente aquí. Son documentos históricos.
- README raíz nuevo, índice docs/README.md y guía docs/DATABASE.md.
- .gitignore raíz ampliado; backend/.gitignore permite explícitamente Maven Wrapper y HELP.md.
- .env.example ampliado con marcadores ficticios para JWT, bootstrap y seed. .env local se conserva intacto y queda excluido.

## Seguridad e inclusión

Revisados los candidatos de `git ls-files --others --exclude-standard` y `git add --dry-run .`, sin añadir archivos al índice. No se detectaron claves privadas, tokens o credenciales reales incrustadas entre los candidatos. Los SQL contienen esquema, roles iniciales y migración, sin cargas de producción detectadas. Las credenciales de pruebas son ficticias o efímeras. Esta revisión por patrones no sustituye la revisión del diff antes de publicar.

Se excluyen .env y sus variantes locales, credenciales JSON de nombre conocido, certificados y claves privadas, configuración local de IntelliJ/VS Code/agentes, target, node_modules, dist, .angular, cobertura, logs, temporales, respaldos y directorios locales de persistencia. No se excluyen código, manifiestos, lockfiles, SQL, migraciones, Wrapper, Compose, documentación ni .env.example. La plantilla JWT exige reemplazo antes del arranque.

No se encontraron repositorios Git anidados. Los enlaces de dependencias pnpm se conservan dentro del árbol generado excluido; no se reorganizan. Git se encontró en `%LOCALAPPDATA%/Programs/Git/cmd/git.exe`, fuera del PATH de esta sesión. Añadir esa carpeta al PATH o usar la ruta completa para los comandos del README.

## Integridad

- Compose: `docker compose config --quiet` correcto, sin iniciar servicios de desarrollo.
- Rutas Maven a ../database y montaje Compose a ./database/DB_judicial.sql conservados.
- Archivos JSON Angular y rutas de módulos conservados; build de producción correcto.
- Enlaces relativos nuevos comprobados. El documento PostgreSQL original conserva referencias históricas a la raíz y DB_PASSWORD; el README nuevo utiliza POSTGRES_PASSWORD.
- No se ejecutaron seeds ni migraciones contra bases existentes, ni se borraron volúmenes.

## Pendientes funcionales previos

El frontend es un prototipo con mocks; no se conectó a la API. Flyway está desactivado y las migraciones son manuales. No se modificaron reglas de negocio ni se instalaron dependencias.

## Resultados de pruebas (2026-10-30)

- Backend: `mvnw.cmd -o verify` compiló los recursos y completó 178 pruebas, sin fallos, errores ni omisiones. El empaquetado posterior falló por dependencias del plugin JAR ausentes en la caché offline; se intentó luego `mvnw.cmd -DskipTests package` con acceso a Maven Central.
- Frontend: build de producción correcto. Primera ejecución: 8/9 pruebas correctas, una excedió 5 segundos mientras se ejecutaba el backend. Repetición sin esa carga: 9/9 pruebas correctas, sin modificar tests ni ampliar límites.
- Compose: configuración válida.
- Git: 200 archivos candidatos antes del primer commit; índice vacío, sin remotos. Exclusiones verificadas con check-ignore; manifiestos, lockfile, Wrapper, SQL, Compose y plantilla de entorno disponibles para versionar.
- Empaquetado backend final: `mvnw.cmd -DskipTests package` terminó con BUILD SUCCESS tras descargar las dependencias necesarias desde Maven Central. JAR ejecutable generado en target (excluido de Git). Se observaron advertencias HTTP 401 al consultar metadatos de repositorios auxiliares de Flyway; no bloquearon la compilación.
