# D6.1 — Preparación del despliegue en Ubuntu

El procedimiento usa las capas `compose.yaml`, `compose.prod.yaml` y
`compose.ubuntu.yaml`. Las dos primeras mantienen el entorno probado en D5.
La tercera consume imágenes aprobadas por digest y usa TLS institucional.
**Producción sigue en NO-GO** hasta cerrar los bloqueos al final de esta guía.

## Requisitos y entradas aprobadas

| Área | Requisito |
| --- | --- |
| Host | Ubuntu Server LTS soportado por Docker, arquitectura compatible con las imágenes, hora sincronizada, almacenamiento persistente y acceso administrativo de recuperación. Dimensionar CPU, RAM, disco e IOPS con base en el volumen esperado, crecimiento, archivos temporales y pruebas. |
| Docker | Docker Engine, CLI y plugin Compose v2.24.4 o posterior para las capas `!reset` y `!override`. Buildx se necesita en el entorno de construcción. El preflight usa Bash, Python 3 y OpenSSL. Instalar desde el repositorio oficial tras aprobar versiones. Reservar acceso al daemon a operadores autorizados. |
| Artefactos | Revisión o paquete aprobado con los archivos Compose y SQL originales. Identificar los digests de PostgreSQL 17, Spring Boot y Caddy con Angular, la arquitectura y el registro autorizado. Conservar también la entrega anterior y su inventario. |
| Red | Nombre de proyecto Compose estable, FQDN, dirección IPv4 privada presente en el host, interfaces, CIDR de LAN y VPN, DNS accesible desde ambas redes y ruta administrativa de recuperación. |
| Custodia | Archivo de entorno protegido, origen autorizado de la base, cuenta Admin custodiada, directorio de documentos, cadena TLS y política aprobada para copia externa, llaves y recuperación. |

El servidor de ejecución consume las imágenes. Java 25, Node, pnpm y las
dependencias de construcción pertenecen al entorno de construcción o al
laboratorio de pruebas. La publicación de los artefactos es una operación
posterior autorizada. [Instalación de Docker en Ubuntu](https://docs.docker.com/engine/install/ubuntu/) ·
[Reglas de combinación de Compose](https://docs.docker.com/reference/compose-file/merge/)

En una instalación aprobada, confirmar versiones para el Ubuntu y la
arquitectura elegidos. Tras configurar el repositorio APT oficial, instalar
`docker-ce`, `docker-ce-cli`, `containerd.io`, `docker-buildx-plugin` y
`docker-compose-plugin` en las versiones aprobadas. Usar las versiones
institucionales existentes si el servidor ya tiene Docker administrado.
Verificar el cliente y el daemon con `docker version`, el plugin con
`docker compose version` y el destino del contexto con `docker context inspect`.

## Preparación de la entrega y comprobaciones previas

1. Construir `app` y `caddy` con los Dockerfiles actuales en un entorno
   aislado. Repetir D5 con la revisión y los binarios que se van a aprobar.
   Registrar por cada imagen la referencia completa `registro/repositorio@sha256:…`,
   la plataforma y el resultado de la verificación. El Caddyfile de esta
   revisión debe quedar dentro de la imagen aprobada de Caddy.
2. Conservar las referencias en un archivo de imágenes por entrega, con las
   tres variables de la plantilla. Mantener el archivo de sitio y secretos
   fuera del checkout y de las entregas, con permisos `0600` o acceso
   equivalente del custodio. Confirmar que `POSTGRES_DB` y `POSTGRES_USER`
   identifican la base aprobada. Restringir las copias del archivo y la salida
   de Compose. El daemon permite inspeccionar las variables de los contenedores.
3. Precrear `DOCUMENTOS_HOST_PATH` en un filesystem persistente. Autorizar
   lectura, escritura y recorrido al UID efectivo 10001 del contenedor,
   considerando remapeo de IDs, grupo y ACL. Verificar también los permisos
   de archivos nuevos y del lector de respaldo. Mantener el directorio
   fuera de la raíz estática de Caddy. Registrar el volumen `postgres_data`
   (`/var/lib/postgresql/data`) y los volúmenes `caddy_data` (`/data`) y
   `caddy_config` (`/config`) del proyecto, incluyendo sus nombres efectivos.
   Una actualización debe reutilizar esos montajes.
4. Confirmar acceso al registro, capacidad disponible, hora del host, estado
   del daemon y que se trata del contexto Docker local aprobado. Para una base
   existente, registrar el origen de los datos, compatibilidad de esquema,
   montajes y cuenta Admin con verificaciones de solo lectura. El rol que la
   imagen oficial crea mediante `POSTGRES_USER` en un volumen vacío es el
   superusuario inicial. El Compose actual usa esas mismas variables para la
   aplicación. DBA y Seguridad deben aprobar una configuración con privilegios
   adecuados antes de usar datos reales.

Desde Bash, cargar las rutas aprobadas en variables de la sesión. `SITE_ENV`
apunta a la copia privada de [la plantilla](../.env.production.example).
`IMAGE_ENV` contiene únicamente los tres digests de la entrega.

```bash
set -euo pipefail
set +x
: "${PROJECT:?Nombre de proyecto aprobado}"
: "${RELEASE_DIR:?Directorio aprobado de la entrega}"
: "${SITE_ENV:?Archivo privado de sitio}"
: "${IMAGE_ENV:?Archivo de referencias por digest}"

dc() {
  env -u POSTGRES_DB -u POSTGRES_USER -u POSTGRES_PASSWORD \
      -u SERVER_HOST -u SERVER_BIND_IP -u DOCUMENTOS_HOST_PATH \
      -u SERVER_TLS_HOST_DIR -u POSTGRES_IMAGE -u APP_IMAGE -u CADDY_IMAGE \
    docker compose -p "$PROJECT" --env-file "$SITE_ENV" --env-file "$IMAGE_ENV" \
      -f "$RELEASE_DIR/compose.yaml" -f "$RELEASE_DIR/compose.prod.yaml" \
      -f "$RELEASE_DIR/compose.ubuntu.yaml" "$@"
}

docker compose version
docker context show
dc config --quiet
resolved_images=$(dc config --images)
mapfile -t image_refs <<< "$resolved_images"
[[ ${#image_refs[@]} -eq 3 ]]
for image_ref in "${image_refs[@]}"; do
  [[ $image_ref =~ @sha256:[0-9a-f]{64}$ ]]
done
dc config --images
```

Comparar esa salida con el inventario autorizado. En una actualización,
cotejar primero los nombres, montajes e IDs mediante `dc ps` y formatos
filtrados de `docker inspect`. Después, `dc pull db app caddy` obtiene las
imágenes aprobadas. Conservar las anteriores para la reversión.

## DNS, TLS y firewall

- **DNS.** Crear el registro A privado para `SERVER_HOST` hacia
  `SERVER_BIND_IP`. Resolverlo desde la LAN y una sesión VPN de prueba.
  Confirmar la ruta desde ambos orígenes y las direcciones fuente efectivas
  tras cualquier NAT. La capa preparada usa un único bind IPv4 privado.
  Cualquier necesidad de IPv6 o direcciones adicionales requiere revisión.
- **TLS.** Preparar un directorio dedicado, fuera de Git, para
  `SERVER_TLS_HOST_DIR`. Guardar `fullchain.pem` con el certificado del FQDN y
  sus intermedios, `privkey.pem` con la clave correspondiente y `trust.pem`
  con los anclajes aprobados para la sonda. Restringir la clave al custodio y
  a la identidad efectiva de Caddy, y montar el directorio en solo lectura.
  La sonda usa el bundle configurado y un directorio alternativo de CA vacío.
  Verificar SAN, vigencia, coincidencia de clave pública y cadena. Acreditar
  que los clientes LAN/VPN confían en la CA. Acordar la renovación, el
  margen de alerta y, si cambia la CA, el período de confianza solapada.
  [Certificados PEM en Caddy](https://caddyserver.com/docs/caddyfile/directives/tls)
- **Firewall.** Aplicar antes de abrir la ventana la política aprobada para
  443 desde los CIDR e interfaces internos y de VPN. Si se autoriza la
  redirección HTTP, aplicar el mismo alcance a 80. La capa publica ambos
  puertos en la IP elegida. Dejar 5432, 8080 y la API de administración de
  Caddy fuera de publicación. Probar un origen no autorizado y conservar
  acceso administrativo de recuperación. Las publicaciones Docker pueden
  adelantarse a las reglas de UFW. Si el daemon usa iptables, revisar
  `DOCKER-USER` y la coincidencia del destino original tras DNAT. Si usa otro
  backend, revisar su recorrido efectivo con Redes. La regla final y su
  persistencia quedan pendientes de la topología. [Forwarding y firewall de Docker](https://docs.docker.com/engine/network/packet-filtering-firewalls/) ·
  [Docker con iptables](https://docs.docker.com/engine/network/firewall-iptables/)

Después de descargar la imagen aprobada, validar Caddy sin publicar puertos
ni montar volúmenes del proyecto. `FQDN_APROBADO` y `TLS_HOST_DIR` deben
coincidir con los valores del archivo de sitio.

```bash
: "${FQDN_APROBADO:?FQDN aprobado}"
: "${TLS_HOST_DIR:?Ruta absoluta de certificados}"
caddy_ref=$(dc config --format json | python3 -c 'import json, sys; print(json.load(sys.stdin)["services"]["caddy"]["image"])')
docker run --rm --pull never --network none --tmpfs /data --tmpfs /config \
  --env "SERVER_HOST=$FQDN_APROBADO" \
  --env 'SERVER_TLS=/run/webjudicial/tls/fullchain.pem /run/webjudicial/tls/privkey.pem' \
  --mount "type=bind,source=$TLS_HOST_DIR,target=/run/webjudicial/tls,readonly" \
  --entrypoint caddy "$caddy_ref" validate --adapter caddyfile --config /etc/caddy/Caddyfile
```

Para renovar, validar primero la nueva cadena y preservar la anterior
vigente. Publicar el juego de archivos aprobado en el directorio montado.
Validar dentro del contenedor y ejecutar `caddy reload --force --adapter caddyfile
--config /etc/caddy/Caddyfile` mediante `dc exec -T caddy`. Confirmar desde
LAN y VPN el certificado servido y que la sonda sigue `healthy`.
[Validación y recarga de Caddy](https://caddyserver.com/docs/command-line)

## Aprovisionamiento y primer arranque

Tras acreditar el destino y obtener autorización para la ventana, arrancar
solo PostgreSQL. Usar las mismas variables y el mismo proyecto para cada
comando. La capa Ubuntu hereda la inicialización SQL y Flyway desactivados.

```bash
dc up -d --no-build --pull never --wait --wait-timeout 180 db
pg() {
  dc exec -T db sh -ec 'exec psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
}
pg <<'SQL'
SELECT current_database() AS base, current_setting('server_version') AS version;
SELECT count(*) AS objetos_fuera_del_catalogo
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname <> 'information_schema' AND n.nspname !~ '^pg_';
SQL
```

Para un volumen **nuevo y una base vacía acreditada**, el DBA puede cargar
los archivos versionados una vez, en ese orden y con autorización explícita.
Detenerse ante cualquier discrepancia. Para una base existente, seguir
el procedimiento de compatibilidad y migraciones de la [guía de base de datos](DATABASE.md).

```bash
pg < "$RELEASE_DIR/database/schema.sql"
pg < "$RELEASE_DIR/database/data.sql"
```

Comprobar la cuenta Admin existente antes de habilitar el acceso. Con una
instalación nueva y autorización expresa, el primer Admin puede crearse con
`AdminBootstrap`. La unidad normal contiene `BOOTSTRAP_ADMIN_ENABLED=false`.
El procedimiento siguiente crea un contenedor de una sola vez con la app y
Caddy normales detenidos, sin publicar puertos. Confirmar primero que el rol
`Admin` existe y que corresponde crear la cuenta. Si ya se dispone de un
Admin activo, usar la cuenta custodiada.

```bash
IFS= read -r -p 'Nombre del Admin aprobado: ' BOOTSTRAP_ADMIN_NOMBRE
IFS= read -r -p 'Correo del Admin aprobado: ' BOOTSTRAP_ADMIN_CORREO
IFS= read -r -s -p 'Contraseña inicial del custodio: ' BOOTSTRAP_ADMIN_PASSWORD
printf '\n'
export BOOTSTRAP_ADMIN_NOMBRE BOOTSTRAP_ADMIN_CORREO BOOTSTRAP_ADMIN_PASSWORD
if bootstrap_id=$(dc run --detach --rm --no-deps --pull never \
  -e BOOTSTRAP_ADMIN_ENABLED=true -e BOOTSTRAP_ADMIN_NOMBRE \
  -e BOOTSTRAP_ADMIN_CORREO -e BOOTSTRAP_ADMIN_PASSWORD app); then
  unset BOOTSTRAP_ADMIN_NOMBRE BOOTSTRAP_ADMIN_CORREO BOOTSTRAP_ADMIN_PASSWORD
else
  unset BOOTSTRAP_ADMIN_NOMBRE BOOTSTRAP_ADMIN_CORREO BOOTSTRAP_ADMIN_PASSWORD
  exit 1
fi
```

Esperar el resultado y comprobar mediante una consulta de solo lectura
que la cuenta aprobada tiene rol Admin, está activa y usa BCrypt. Inspeccionar
solo el ID y las etiquetas del contenedor. Confirmar que pertenece a
`"$PROJECT"`, servicio `app`, de tipo one-off, y ejecutar
`docker stop "$bootstrap_id"`. Si la creación falla, detener solo ese
contenedor si sigue activo y revisar con el custodio. El bootstrap conserva
una cuenta existente válida y rechaza un correo existente incompatible.

Cuando base, administrador, certificados y red estén acreditados:

```bash
dc up -d --no-build --pull never --wait --wait-timeout 180 db app caddy
dc ps db app caddy
```

## Checklist posterior al arranque o actualización

- [ ] Tres servicios `healthy`, mismos montajes planificados y digests
  aprobados. Solo Caddy publica puertos en la IP confirmada. PostgreSQL y
  Caddy permanecen en sus redes separadas.
- [ ] Desde LAN y VPN, resolver el FQDN, validar cadena/SAN sin `-k`, cargar
  Angular y un bundle y recargar `/casos`. Si se aprobó HTTP, comprobar 308.
  Desde un origen excluido, confirmar que el firewall deniega el acceso.
- [ ] `GET /api/auth/csrf` devuelve 204 y cookie segura. `GET /api/auth/me`
  sin sesión devuelve 401. Login sin token devuelve 403.
- [ ] Login de Admin bajo custodia y validaciones autorizadas de lectura,
  aislamiento por sucursal y acceso a documentos. Ejecutar altas, pruebas de
  concurrencia, reinicios y exportaciones sintéticas exclusivamente en el
  proyecto aislado de [D5](d5-validacion-despliegue.md).
- [ ] Auditoría, salud, logs rotados, espacio, expiración TLS, y evidencia de
  que Legacy, H2B, bootstrap, semilla, Flyway e inicialización de Spring
  permanecen desactivados.

Desde cada cliente de prueba autorizado, usar el anclaje público aprobado
y el DNS efectivo del cliente. Estas solicitudes prescinden de credenciales.

```bash
: "${FQDN_APROBADO:?FQDN aprobado}"
: "${CA_CLIENTE:?Ruta local al anclaje aprobado}"
getent ahostsv4 "$FQDN_APROBADO"
origin="https://$FQDN_APROBADO"
status_https() {
  curl --silent --show-error --max-time 10 --cacert "$CA_CLIENTE" \
    --output /dev/null --write-out '%{http_code}' "$@"
}
[[ $(status_https "$origin/") == 200 ]]
[[ $(status_https "$origin/casos") == 200 ]]
[[ $(status_https "$origin/api/auth/csrf") == 204 ]]
[[ $(status_https "$origin/api/auth/me") == 401 ]]
[[ $(status_https --json '{}' "$origin/api/auth/login") == 403 ]]
```

## Actualización y reversión

1. Validar la entrega candidata en aislamiento. Confirmar la compatibilidad
   de persistencia con la entrega anterior y preparar un respaldo coherente
   de base y documentos con restauración verificada. D4.2 y D4.3 sirven como
   patrón de consistencia, cifrado y recepción. Sus herramientas siguen
   limitadas a instancias sintéticas. La acreditación del origen y la
   restauración operativa son requisitos previos al cambio.
2. Registrar el Compose, digests, proyecto, volúmenes, directorio de documentos
   y evidencia de recuperación. Dentro de la ventana, cambiar
   `RELEASE_DIR` e `IMAGE_ENV` a la entrega aprobada y conservar `PROJECT`,
   `SITE_ENV` y los montajes. En un cambio de aplicación, mantener el digest
   de PostgreSQL. Acreditar que `db` está `healthy`. Detener Caddy según la
   ventana aprobada y actualizar en este orden:

   ```bash
   dc stop caddy
   dc up -d --no-deps --no-build --pull never --wait --wait-timeout 180 app
   dc up -d --no-deps --no-build --pull never --wait --wait-timeout 180 caddy
   ```

   Repetir el checklist. Un cambio de PostgreSQL requiere su plan DBA.
3. Si falla la comprobación, suspender acceso deteniendo solo Caddy del
   proyecto. Confirmar que la versión anterior puede leer los datos
   actuales. Si es compatible, seleccionar su `RELEASE_DIR` e `IMAGE_ENV`,
   validar configuración y recrear solo app y Caddy en el orden anterior.
   Mantener el digest de PostgreSQL, la configuración de sitio, certificados
   vigentes y montajes. Revalidar acceso y datos. En un primer arranque sin
   entrega anterior aprobada, mantener el acceso suspendido y conservar
   los datos para investigación.
4. Si cambiaron esquema, formato o datos de forma incompatible, detener la
   reapertura. Restaurar bajo autorización la base y documentos del mismo
   conjunto en un destino nuevo y aislado. Conciliar lo escrito desde el
   corte y la evidencia externa de purgas Legacy y generación H2B antes de
   decidir una conmutación. Conservar el destino original, sin sobrescribir
   sus datos ni borrar volúmenes.

[Respaldo y cuarentena D4.2](d42-respaldo-laboratorio.md) ·
[Automatización y custodia D4.3](d43-automatizacion-respaldos.md)

## Repetición de rendimiento en Ubuntu

Usar un Ubuntu de laboratorio con capacidad comparable al servidor objetivo,
Docker local, JDK 25 y Testcontainers efímeros. Registrar CPU/RAM asignados a
Docker, disco, kernel, versiones, revisión, digest PostgreSQL 17, hora y
concurrencia. Ejecutar la referencia y el candidato en ese mismo entorno con
el mismo fixture, heap y precalentamiento. Repetir al menos tres corridas,
alternando referencia y candidato y sin otras cargas relevantes. Conservar
tiempos, filas, celdas, bytes XLSX, heap, consultas y errores. Comparar por
modalidad y acordar criterios con Operaciones antes de aprobar.

```bash
cd backend
sh ./mvnw -B -Dtest=ExportacionConsolidadaPostgresTests \
  -Dreportes.r53.perf=true -DargLine=-Xmx2304m verify
sh ./mvnw -B -Dtest=MedicionAt6PostgresTests -Dat6.medicion=true verify
```

Usar los detalles de [medición R5.3](../backend/PRUEBAS.md#medición-de-exportaciones-de-r53)
y [D5](d5-validacion-despliegue.md). Completar con latencia HTTPS de rutas
paginadas y una descarga XLSX sobre Caddy en un proyecto sintético. El heap
de 2.304 MiB es un parámetro de comparación de la prueba, independiente de
la capacidad definitiva del servidor.

## Bloqueos para producción

- **Redes y PKI:** Ubuntu y arquitectura aprobados, DNS/FQDN, bind, CIDR, rutas
  LAN/VPN, política de firewall e identidad TLS, custodia y renovación.
- **DBA y Seguridad:** origen y esquema certificados, privilegios efectivos de
  PostgreSQL, cuenta Admin y custodia de secretos acreditados.
- **Operaciones:** digests reproducibles, permisos y capacidad verificados,
  ensayo D5 en Ubuntu y revisión del rendimiento de reportes.
- **Continuidad:** origen operativo de respaldos acreditado, restauración aislada
  aprobada, custodia, retención, destino externo, recuperación y alertas
  definidos. Mantener los temporizadores D4.3 apagados.
