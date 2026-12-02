# D4.2 — Respaldo y restauración sintéticos

El procedimiento usa un proyecto Docker nuevo por instancia, con PostgreSQL 17,
Spring Boot, una red interna, puertos sin publicar y un directorio de documentos
propio. Usa la configuración de `tools/d42` y una cuenta PostgreSQL sintética. La
base fuente carga el esquema existente y el fixture en un volumen vacío. El
destino de recuperación empieza vacío y recibe exclusivamente el volcado.

## Ensayo reproducible

Se requiere Docker Compose, Node.js 22 y PowerShell. En Windows se usa
`powershell.exe`. En Linux el procedimiento utiliza `pwsh` y requiere verificar
el acceso efectivo de la app al bind de documentos. El ensayo se ejecuta desde
la raíz del repositorio con un directorio privado vacío, fuera de Git, en un
disco local con espacio para archivos temporales y conjuntos cifrados.

```powershell
$d42 = Join-Path ([IO.Path]::GetTempPath()) ('webjudicial-d42-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $d42 | Out-Null
node tools/d42/test-lab.mjs $d42
```

El ensayo genera claves efímeras en memoria y prepara su propia autoridad
sintética. Reporta tiempos en milisegundos y conserva los proyectos, los
conjuntos cifrados y los destinos en cuarentena para inspección. El proceso de
prueba debe terminar con código cero. Los artefactos de esta ejecución son
desechables y las claves efímeras dejan de estar disponibles al finalizar.

## Operación manual para una práctica controlada

Con un directorio de trabajo privado y vacío creado como en el ejemplo anterior:

```powershell
$source42 = Join-Path $d42 'origen'
$sets42 = Join-Path $d42 'conjuntos'
node tools/d42/backup.mjs init $source42
$env:D42_KEY = node -p "require('node:crypto').randomBytes(32).toString('base64')"
node tools/d42/backup.mjs backup $source42 $sets42
```

Para restaurar, usar el mismo secreto `D42_KEY` que se usó para capturar el
conjunto. Proporcionar `D42_RECEIPT_KEY` y `D42_CONTROL_KEY` en el entorno
privado del operador, y `D42_EXPECTED_CONTROL` con el SHA-256 vigente obtenido
del custodio independiente. Cada clave es de 32 bytes en Base64. Las claves de
la autoridad son distintas y su directorio contiene `receipts/`, `controls/` y
`anchor.json` según el formato del verificador Legacy 3C.4B. El control vigente
se acredita fuera del conjunto recuperado. El ensayo de arriba construye su
propia autoridad con `fixture-authority.ps1` y datos de prueba.

```powershell
$set42 = Join-Path $sets42 '<ID devuelto por backup>'
$restore42 = Join-Path $d42 'restaurado'
node tools/d42/backup.mjs restore $set42 $restore42 '<directorio de autoridad>'
```

## Consistencia y fallo

- La captura verifica el origen, registra un estado de recuperación, detiene la
  app con cierre ordenado y toma bloqueos SQL `SHARE` en las tablas públicas
  durante la copia y el volcado. El laboratorio usa solo los escritores de la
  instancia y el escritor concurrente del ensayo. En el host, el directorio es
  exclusivo del laboratorio durante la captura.
- Cada conjunto identifica el corte UTC, PostgreSQL, conteos por tabla y rutas,
  tamaños y SHA-256 por artefacto. Las referencias faltantes, rutas inválidas,
  duplicadas y tamaños incorrectos abortan la captura. Los archivos sin fila
  quedan identificados como huérfanos. Una modificación previa del mismo tamaño
  exige una huella anterior confiable para poder detectarse.
- Se comprueba que los archivos fuente conserven sus huellas al cerrar la ventana.
  La app se vuelve a iniciar y se espera su estado `healthy` antes de cifrar y
  publicar. Ante un fallo ordinario, el bloque de recuperación aplica la misma
  reanudación. Si se mata el proceso o cae el daemon, restablecer Docker y usar
  el registro de captura para reanudar el origen con este comando:

  ```powershell
  node tools/d42/backup.mjs resume $source42
  ```

- AES-256-GCM autentica cada objeto con nonce aleatorio y vincula su contenido
  al ID del conjunto y a su ruta lógica. Todo se verifica antes de publicar el
  directorio con el ID definitivo. La restauración autentica manifiesto y
  artefactos antes de crear el destino. Los datos temporales en claro quedan en
  el directorio privado durante el proceso. En Windows su confidencialidad
  depende de las ACL del host.
- Spring Boot solo arranca en el destino tras verificar datos y evidencia
  externa. La restauración que antecede a una purga confirmada queda en
  cuarentena. Para recuperarla, seleccionar un conjunto posterior que pase el
  control vigente. El procedimiento reutiliza la verificación de cadena y
  cobertura de 3C.4B. Si detecta esquemas H2B, exige el procedimiento existente
  de conciliación de recibos, pendientes y generación externa antes de admitir
  el destino. La rama sintética de D4.2 cubre el bloqueo, y la acreditación H2B
  queda fuera de este ensayo.

La ventana medida incluye la detención y el regreso a `healthy`. El tiempo total
de captura también incluye cifrado y verificación. El tiempo de recuperación
incluye el destino aislado, la conciliación y el arranque de la app. Las cifras
del fixture sirven para reproducir el flujo. El dimensionamiento de Ubuntu,
custodia institucional, almacenamiento externo, retención y programación
requieren decisiones separadas.

En el ensayo de Docker Desktop con 28 tablas y un documento, el respaldo duró
32,1–33,8 s y la restauración 46,3–51,4 s. El caso de recuperación con ambos
servicios detenidos volvió a `healthy` en 35,7 s. El conjunto anterior a la purga
quedó en cuarentena y se recuperó correctamente el conjunto posterior.

[Guía de base de datos](DATABASE.md) ·
[Automatización de laboratorio D4.3](d43-automatizacion-respaldos.md) ·
[Recuperación y continuidad H2B](importaciones-6c-autorizacion-operativa.md#restauración-generación-y-revalidación) ·
[Cierre H2B](importaciones-h2b-cierre.md)
