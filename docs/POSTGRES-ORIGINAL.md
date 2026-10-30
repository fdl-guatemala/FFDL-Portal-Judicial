# PostgreSQL para webJudicial (desarrollo local)

Para crear usuarios y expedientes ficticios con el perfil `dev`, consulta
[Seed de desarrollo](backend/DEV-SEED.md).

Esta configuración levanta **solo PostgreSQL** en Docker. Spring Boot sigue ejecutándose en IntelliJ.

Incluye el esquema definitivo recibido (`database/DB_judicial.sql`), con 13 tablas, claves foráneas, índices y roles iniciales. El archivo se ejecuta automáticamente **solo al crear una base nueva con el volumen vacío**.

## 1. Instalar y comprobar Docker

En Windows instala Docker Desktop y abre la aplicación. En la terminal del proyecto ejecuta:

```powershell
docker compose version
```

## 2. Preparar las variables

Desde esta carpeta (`webjudicial-docker`):

```powershell
Copy-Item .env.example .env
```

Edita `.env` y cambia `POSTGRES_PASSWORD` por una contraseña fuerte. **Nunca subas `.env` a Git.**

## 3. Levantar PostgreSQL

```powershell
docker compose up -d
docker compose ps
```

En Docker Desktop verás el proyecto `webjudicial-dev` y el servicio `db`. En un primer inicio, PostgreSQL crea la base de datos y ejecuta `database/DB_judicial.sql` automáticamente.

La conexión desde IntelliJ/pgAdmin es:

| Dato | Valor |
| --- | --- |
| Host | `localhost` |
| Puerto | `5433` (o el de `.env`) |
| Base de datos | `webjudicial` |
| Usuario | `webjudicial` |
| Contraseña | La definida en `.env` |

Si el puerto 5433 está ocupado, cambia `POSTGRES_PORT` en `.env` y adapta la URL JDBC.

## 4. Comprobar las tablas

Tras iniciar **una base nueva**, verifica que están creadas:

```powershell
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\dt"'
```

Si ya habías iniciado el contenedor con una versión anterior de este paquete, el volumen puede existir **sin tablas**. En ese caso, confirma primero que la base está vacía; luego importa el esquema manualmente:

```powershell
docker compose cp database/DB_judicial.sql db:/tmp/DB_judicial.sql
docker compose exec db sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /tmp/DB_judicial.sql'
```

**No ejecutes este archivo si las tablas ya existen.** No borres el volumen para corregirlo si contiene información que deseas conservar: prepara una migración SQL adecuada. Los scripts automáticos de inicialización de la imagen oficial solo se ejecutan con el directorio de datos vacío.

## 5. Apuntar Spring Boot a Docker

En `backend/src/main/resources/application.properties`, mientras el backend se ejecute en tu computadora:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5433/webjudicial
spring.datasource.username=webjudicial
spring.datasource.password=${DB_PASSWORD}
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false
```

Configura `DB_PASSWORD` en las variables de entorno de IntelliJ con **la misma contraseña de `POSTGRES_PASSWORD`** del `.env` de Docker. Si cambias el puerto, modifica la URL.

Cuando el backend también esté en Docker, en lugar de `localhost` deberá usar el nombre de servicio `db` y el puerto interno 5432.

## 6. Comandos útiles

```powershell
docker compose ps
docker compose logs -f db
docker compose stop
docker compose start
docker compose down
```

`docker compose down` elimina los contenedores y la red, **pero conserva** el volumen `postgres_data`. **No uses `docker compose down -v`** salvo que quieras borrar todos los datos del volumen de este proyecto.

## Notas

- Esta configuración es para **desarrollo local**, no para producción en Internet.
- El puerto se publica solo en `127.0.0.1`, para no exponer PostgreSQL a la red.
- Los datos se guardan en el volumen administrado por Docker, no en el repositorio.
- Si la base anterior contiene información que necesitas, haz una copia de seguridad y planifica la migración antes de cambiar Spring Boot a la nueva conexión.
- Para futuras modificaciones de tablas, usa migraciones versionadas (por ejemplo, Flyway), en lugar de recrear la base.
