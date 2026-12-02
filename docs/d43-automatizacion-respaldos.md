# D4.3 — Automatización de respaldos

D4.3 ejecuta `tools/d42/backup.mjs` y conserva su formato de conjunto y sus
controles de restauración. El origen sigue restringido a una instancia
sintética D4.2. Las unidades y los horarios se preparan para Ubuntu. La
instalación manual que se describe aquí deja los temporizadores desactivados.

## Preparación e instalación

1. Preparar un laboratorio D4.2 en Docker local. En Ubuntu se requieren Node.js
   22 o posterior en `/usr/bin/node`, Docker Compose, `flock` y systemd. Instalar
   el repositorio de laboratorio en `/opt/webjudicial` y revisar las rutas de las
   unidades si se elige otra ubicación. La cuenta `webjudicial-backup` requiere
   acceso al daemon Docker del laboratorio y escritura en las rutas indicadas.
   Evaluar ese permiso como acceso privilegiado al host.
2. Crear directorios privados, distintos y fuera del repositorio para el origen,
   los conjuntos y el estado. Preparar el destino externo por separado. Copiar
   `tools/d43/d43.env.example` a `/etc/webjudicial/d43.env` y completar el espacio
   mínimo, edad máxima, horarios, rutas y límites de tiempo. El umbral de
   almacenamiento es una comprobación previa en cada filesystem local. Debe
   incluir temporales de D4.2 y el conjunto cifrado. La verificación de espacio
   no lo reserva frente a otros procesos.
3. Aprovisionar el archivo raíz `/etc/webjudicial/d43-credentials/d42-key` con
   modo `0600` y una clave Base64 de 32 bytes. `LoadCredential` la entrega a la
   unidad de captura. El monitor opera sin la clave. Para ejecutar manualmente
   fuera de systemd, `D43_KEY_FILE` apunta a un archivo privado equivalente.
   Las claves para verificar purgas y continuidad se gestionan desde su
   autoridad externa de acuerdo con D4.2. No forman parte de esta unidad.
4. Generar los dos archivos `.timer` en un directorio vacío con
   `D43_BACKUP_CALENDAR` y `D43_CHECK_CALENDAR` exportadas. El generador valida ambas
   expresiones con `systemd-analyze calendar`. Copiar las unidades `.service`
   de `tools/d43/systemd/` y los temporizadores generados al directorio de unidades
   del sistema durante una instalación aprobada. Ejecutar primero
   `systemd-analyze verify`. Mantener ambos temporizadores desactivados hasta
   contar con la autorización y las ventanas aprobadas.

```sh
node tools/d43/render-timers.mjs "$directorio_temporal"
systemd-analyze verify tools/d43/systemd/*.service "$directorio_temporal"/*.timer
```

systemd interpreta `OnCalendar` en el archivo de la unidad, de modo que editar
las variables implica regenerar los temporizadores. La plantilla usa
`Persistent=false` para evitar capturas fuera de la ventana tras reiniciar
el host. `TimeoutStartSec=45min` y `TimeoutStopSec=5min` son límites técnicos de
laboratorio. Ajustarlos mediante un drop-in si cambian los presupuestos
de captura, transferencia, recuperación y gracia. La suma debe caber en el
límite exterior.

## Operación y recepción externa

Con las variables cargadas desde configuración de confianza, usar el mismo
origen, destino y estado para todas las operaciones:

```sh
sh tools/d43/run.sh backup
sh tools/d43/run.sh check
sh tools/d43/run.sh retry ID_DEL_CONJUNTO
sh tools/d43/run.sh recover
```

- `backup`, `retry` y `recover` comparten un `flock` no bloqueante en el origen.
  Una ejecución concurrente retorna 75 y el servicio systemd lo registra como
  diferido. Usar `run.sh` para que también queden serializadas las operaciones
  manuales. `check` lee un estado publicado de forma atómica y puede alertar
  mientras otra ejecución está ocupada.
- El destino de referencia es un filesystem montado con semántica de renombre
  atómico y relectura coherente. Admite cualquier proveedor que cumpla ese
  contrato. Un operador crea `.webjudicial-d43-destination` **en el destino ya
  montado** con el valor de `D43_EXTERNAL_ID`. La ruta sin montar queda sin
  marcador. Comprobar identidad, capacidad, permisos y timeouts del montaje
  con el proveedor elegido. Un montaje bloqueado en el kernel puede retrasar
  la terminación incluso si vence el límite del proceso.
- La entrega usa solo objetos `.gcm`. Compara la huella de cada objeto contra
  el inventario local registrado al capturar y relee el contenido externo.
  El receptor publica `<ID>/receipt.json` y `<ID>/<ID>/` juntos. Un fallo
  externo deja la copia local registrada para `retry`. Un envío interrumpido
  puede dejar un directorio `.partial-*` que queda fuera de los conjuntos
  publicados. Los reintentos verifican un recibo existente y nunca sustituyen
  sus objetos. Los conjuntos y los restos requieren revisión del operador.
- El monitor compara el inicio de captura del último conjunto acreditado con
  `D43_MAX_AGE_SECONDS`. Una transferencia tardía de una copia antigua conserva
  su antigüedad. El estado describe la última recepción verificada. Volver a
  leer una copia o ensayar su restauración permite detectar deterioros
  posteriores. Los fallos y la antigüedad se emiten como JSON a stderr
  y quedan en el journal con systemd. `D43_ALERT_HOOK` puede apuntar a un
  ejecutable local que recibe una línea JSON con un plazo acotado. La plantilla
  carece de destinatarios.

## Recuperación

Si vence el plazo de captura o se interrumpe el proceso, la automatización
espera la salida de D4.2 y usa su registro persistente para reanudar el origen.
La unidad tiene una segunda comprobación en `ExecStopPost`. Si Docker sigue
inaccesible, restablecerlo y ejecutar `recover`. Si aparece
`CAPTURA_SIN_REGISTRO_REQUIERE_REVISION`, comprobar identidad de la instancia,
estado de la app y procesos activos antes de intervenir en su directorio
`.captura`. Los artefactos temporales pueden requerir revisión tras una parada
forzada. Consultar el journal y los registros de captura para identificar un
conjunto que alcanzó el repositorio local pero quedó sin registro de entrega.

Para restaurar, usar el directorio interno `<destino>/<ID>/<ID>`, la clave de
captura y la autoridad vigente:

```sh
node tools/d42/backup.mjs restore "$D43_EXTERNAL_ROOT/$id/$id" "$destino_aislado" "$autoridad"
```

Los requisitos de evidencia Legacy y continuidad H2B siguen en el procedimiento
D4.2. La automatización de captura nunca inicia una restauración. Custodia,
retención, destino institucional, contacto de alertas y medición en el servidor
objetivo requieren decisiones antes de cualquier uso operativo.

## Ensayo sintético

`node tools/d43/test-lab.mjs <directorio-privado-vacío>` crea una instancia D4.2
propia y ensaya capacidad, entrega, reintento, alertas, timeout, interrupción y
restauración externa. El directorio conserva la clave sintética de prueba y
los artefactos para inspección. `sh tools/d43/test-systemd.sh` comprueba las unidades,
horarios, exclusión y alerta local en un contenedor Ubuntu con
`systemd-analyze`, Node.js y `flock`. Montar únicamente `tools/` en
`/opt/webjudicial/tools` y ejecutar el contenedor sin red.

[Respaldo y recuperación D4.2](d42-respaldo-laboratorio.md)
