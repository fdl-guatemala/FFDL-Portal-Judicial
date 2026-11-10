#!/usr/bin/env bash
# Activación explícita local. Usa las variables de conexión ya configuradas en la terminal.
# No carga ni modifica .env; no ejecuta seeds ni migraciones.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
exec ./mvnw spring-boot:run \
  -Dspring-boot.run.profiles=dev \
  '-Dspring-boot.run.arguments=--server.address=127.0.0.1 --app.dev.permission-preview.enabled=true --app.dev.seed.enabled=false --app.security.bootstrap.enabled=false --spring.flyway.enabled=false --spring.sql.init.mode=never --spring.jpa.hibernate.ddl-auto=validate'
