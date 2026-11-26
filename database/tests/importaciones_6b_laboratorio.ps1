# Run from the repository root. Requires a local postgres:17-alpine image.
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Text.UTF8Encoding]::new($false)
$origen = 'importaciones6b'
$restaurada = 'importaciones6b_restore'
$etiqueta = [guid]::NewGuid().ToString('N')
$nombre = "importaciones6b-$etiqueta"
$generacion = Join-Path ([IO.Path]::GetTempPath()) "$nombre.generation"
$dockerPath = (Get-Command docker.exe).Source
$contenedor = $null
$trabajo = $null

function Docker {
    & $dockerPath @args
    if ($LASTEXITCODE -ne 0) { throw "Docker devolvio $LASTEXITCODE" }
}

function Sql([string]$base, [string]$texto, [string]$rol = 'postgres') {
    $texto | & $dockerPath exec -i -u postgres $contenedor psql -h /var/run/postgresql -U $rol -d $base -XAtq -v ON_ERROR_STOP=1
    if ($LASTEXITCODE -ne 0) { throw "Prueba SQL fallida en $base" }
}

function Ejecutar-Archivo([string]$archivo) {
    Sql $origen (Get-Content -Raw -Encoding utf8 -LiteralPath $archivo)
}

function Volcado-Judicial([string]$base) {
    (Docker exec -u postgres $contenedor pg_dump -h /var/run/postgresql --schema=public $base |
        Where-Object { $_ -cnotmatch '^\\(un)?restrict ' }) -join "`n"
}

function Evidencia([string]$base) {
    Sql $base 'TABLE i6b.evidencia_estado;' 'i6b_lector'
}

function Aplicable([string]$versionEsperada, [string]$evidenciaEsperada, [string]$actual) {
    if (-not (Test-Path -LiteralPath $generacion -PathType Leaf)) { return $false }
    $externa = [IO.File]::ReadAllText($generacion)
    return $externa -cmatch '^[a-f0-9]{32}$' -and $externa -ceq $versionEsperada -and
        $actual -cmatch '^\d+\|[a-f0-9]{64}\|[a-f0-9]{64}$' -and $actual -ceq $evidenciaEsperada
}

function Iniciar-Transaccion([string]$rol, [string]$sentencia, [string]$modo) {
    $sql = @"
BEGIN;
SET LOCAL transaction_timeout='9s';
$sentencia
SELECT pg_sleep(5);
COMMIT;
"@
    $script:trabajo = Start-Job -ArgumentList $dockerPath,$contenedor,$origen,$rol,$sql -ScriptBlock {
        param($dockerBin,$id,$base,$cuenta,$consulta)
        $consulta | & $dockerBin exec -i -u postgres $id psql -h /var/run/postgresql -U $cuenta -d $base -XAtq -v ON_ERROR_STOP=1
        if ($LASTEXITCODE -ne 0) { throw "La transaccion concurrente devolvio $LASTEXITCODE" }
    }
    for ($intento = 0; $intento -lt 60; $intento++) {
        $enEspera = Sql $origen "SELECT EXISTS (SELECT 1 FROM pg_locks l JOIN pg_stat_activity a USING(pid)
            WHERE l.relation='i6b.estados'::regclass AND l.mode='$modo' AND l.granted
              AND a.usename='$rol' AND a.wait_event='PgSleep');"
        if ($enEspera -ceq 't') { return }
        if ($trabajo.State -in 'Completed','Failed','Stopped') { break }
        Start-Sleep -Milliseconds 100
    }
    throw "La sesion $rol no adquirio el bloqueo esperado"
}

function Finalizar-Transaccion {
    if (-not (Wait-Job $trabajo -Timeout 12)) { throw 'La transaccion concurrente no termino' }
    Receive-Job $trabajo | Out-Null
    if ($trabajo.State -ne 'Completed') { throw 'La transaccion concurrente fallo' }
    Remove-Job $trabajo
    $script:trabajo = $null
}

try {
    $clave = [guid]::NewGuid().ToString('N')
    $contenedor = Docker run -d --rm --pull never --network none --name $nombre --label "ffdl.importaciones6b=$etiqueta" `
        --tmpfs /var/lib/postgresql/data:rw --tmpfs /tmp:rw --env "POSTGRES_PASSWORD=$clave" --env "POSTGRES_DB=$origen" `
        --env 'POSTGRES_INITDB_ARGS=--auth-local=trust --auth-host=scram-sha-256' postgres:17-alpine -c listen_addresses=
    if ($contenedor -cnotmatch '^[a-f0-9]{64}$') { throw 'Identificador inesperado' }
    $listo = $false
    for ($intento = 0; $intento -lt 80; $intento++) {
        if ((Docker exec -u postgres $contenedor cat /proc/1/comm) -ceq 'postgres') {
            & $dockerPath exec -u postgres $contenedor pg_isready -q -h /var/run/postgresql -d $origen
            if ($LASTEXITCODE -eq 0) { $listo = $true; break }
        }
        Start-Sleep -Milliseconds 250
    }
    if (-not $listo) { throw 'PostgreSQL aislado no inicio' }
    $identidad = Docker inspect --format '{{.HostConfig.NetworkMode}}|{{len .HostConfig.PortBindings}}|{{json .Config.Labels}}' $contenedor
    $red,$puertos,$labels = $identidad -split '\|',3
    if ($red -cne 'none' -or $puertos -cne '0' -or ($labels | ConvertFrom-Json).'ffdl.importaciones6b' -cne $etiqueta) {
        throw 'Aislamiento del contenedor incorrecto'
    }
    $destino = Sql $origen "SELECT current_database(), current_setting('server_version'), current_setting('data_directory'),
        inet_server_addr() IS NULL, current_setting('listen_addresses') = '';"
    if ($destino -cnotmatch '^importaciones6b\|17\.[^|]+\|/var/lib/postgresql/data\|t\|t$') { throw 'Destino de prueba incorrecto' }
    "Destino verificado $destino"

    Ejecutar-Archivo 'database/DB_judicial.sql'
    Sql $origen @'
INSERT INTO public.sucursales(codigo,nombre) VALUES ('SYN','Sucursal sintetica');
INSERT INTO public.usuarios(nombre,correo,contrasena_hash,rol_id)
SELECT 'Usuario sintetico','laboratorio@example.test','placeholder',id FROM public.roles WHERE nombre='Admin';
INSERT INTO public.casos(sucursal_id,correlativo) SELECT id,1 FROM public.sucursales WHERE codigo='SYN';
INSERT INTO public.demandados(caso_id,nombre) SELECT id,'Demandado sintetico' FROM public.casos;
INSERT INTO public.actuaciones(caso_id,fecha,descripcion,usuario_id)
SELECT c.id,DATE '2020-01-01','Actuacion sintetica',u.id FROM public.casos c CROSS JOIN public.usuarios u;
'@
    $lineaBase = Volcado-Judicial $origen
    if ($lineaBase -notmatch 'setval' -or $lineaBase -notmatch 'COPY public.casos') { throw 'Linea judicial incompleta' }
    Ejecutar-Archivo 'database/tests/importaciones_6b_prototipo.sql'
    $version = [guid]::NewGuid().ToString('N')
    [IO.File]::WriteAllText($generacion, $version)
    $inicial = Evidencia $origen
    if (-not (Aplicable $version $inicial $inicial) -or $inicial -cnotmatch '^1\|') { throw 'Evidencia inicial incorrecta' }
    Docker exec -u postgres $contenedor pg_dump -h /var/run/postgresql -Fc -f /tmp/i6b.dump $origen
    Ejecutar-Archivo 'database/tests/importaciones_6b_casos.sql'
    $posterior = Evidencia $origen
    if (($inicial -split '\|',2)[1] -cne ($posterior -split '\|',2)[1] -or (Aplicable $version $inicial $posterior)) {
        throw 'Una revision obsoleta supero la revalidacion'
    }
    'Confirmados cambios, reversiones, recreacion identica, rollback, COPY, TRUNCATE y privilegios.'

    Iniciar-Transaccion 'i6b_lector' "SELECT i6b.bloquear('estados');" 'ShareLock'
    Sql $origen @'
SET lock_timeout='250ms';
DO $$ BEGIN
    BEGIN
        UPDATE i6b.estados SET es_final = true WHERE id = 1;
        RAISE EXCEPTION 'El escritor no espero al lector';
    EXCEPTION WHEN lock_not_available THEN NULL; END;
END $$;
'@ 'i6b_escritor'
    Finalizar-Transaccion
    if ((Evidencia $origen) -cne $posterior) { throw 'El escritor cambio evidencia sin adquirir el bloqueo' }

    Iniciar-Transaccion 'i6b_escritor' 'UPDATE i6b.estados SET es_final = true WHERE id = 1;' 'RowExclusiveLock'
    Sql $origen @'
DO $$ BEGIN
    BEGIN
        PERFORM i6b.bloquear('estados');
        RAISE EXCEPTION 'La revalidacion no espero al escritor';
    EXCEPTION WHEN lock_not_available THEN NULL; END;
END $$;
'@ 'i6b_lector'
    Finalizar-Transaccion
    if ((Evidencia $origen) -cnotmatch '^9\|') { throw 'No se observo la confirmacion del escritor' }
    'Bloqueo concurrente en ambos sentidos verificado con lock_timeout de 250 ms.'

    Iniciar-Transaccion 'i6b_escritor' "UPDATE i6b.estados SET nombre='Edicion concurrente' WHERE id=1;" 'RowExclusiveLock'
    Sql $origen @'
BEGIN;
SET LOCAL lock_timeout='6500ms';
SET LOCAL transaction_timeout='8s';
INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (12,'Alta concurrente');
COMMIT;
'@ 'i6b_escritor'
    Finalizar-Transaccion
    if ((Evidencia $origen) -cnotmatch '^11\|') { throw 'Dos escrituras confirmadas perdieron un incremento' }
    'Dos escritores concurrentes confirmaron dos incrementos sin perdida.'

    [IO.File]::WriteAllText($generacion, 'suspendida')
    if (Aplicable $version $inicial $inicial) { throw 'La suspension no bloqueo la consulta' }
    Docker exec -u postgres $contenedor createdb -h /var/run/postgresql $restaurada
    if ((Sql $restaurada 'SELECT current_database(), inet_server_addr() IS NULL;') -cne "$restaurada|t") { throw 'Destino de restauracion incorrecto' }
    Docker exec -u postgres $contenedor pg_restore -h /var/run/postgresql --exit-on-error -d $restaurada /tmp/i6b.dump
    $reconstruida = Evidencia $restaurada
    if ($reconstruida -cne $inicial) { throw 'No se reprodujo la colision del respaldo' }
    if (Aplicable $version $inicial $reconstruida) { throw 'La restauracion suspendida acepto evidencia' }
    $nueva = [guid]::NewGuid().ToString('N')
    [IO.File]::WriteAllText($generacion, $nueva)
    if ((Aplicable $version $inicial $reconstruida) -or -not (Aplicable $nueva $reconstruida $reconstruida)) {
        throw 'El cambio de generacion externa no invalido exactamente la evidencia previa'
    }
    Remove-Item -LiteralPath $generacion
    if (Aplicable $nueva $reconstruida $reconstruida) { throw 'Fallo abierto al perder la generacion' }
    'Restauracion confirmada. La generacion externa bloqueo la evidencia anterior y su ausencia cerro la validacion.'
    if ((Volcado-Judicial $origen) -cne $lineaBase -or (Volcado-Judicial $restaurada) -cne $lineaBase) {
        throw 'Diferencia judicial de esquema, datos o secuencias'
    }
    'Esquema, datos y secuencias judiciales coinciden en origen y respaldo restaurado.'
} finally {
    try {
        if ($contenedor -cmatch '^[a-f0-9]{64}$') {
            $propio = Docker ps -q --no-trunc --filter "id=$contenedor" --filter "name=^/$nombre$" --filter "label=ffdl.importaciones6b=$etiqueta"
            if ($propio -ceq $contenedor) { Docker stop -t 5 $contenedor | Out-Null }
            if (Docker ps -aq --filter "id=$contenedor") { throw 'Contenedor de laboratorio aun presente' }
            'Contenedor 6B retirado.'
        }
    } finally {
        if ($trabajo) { Remove-Job $trabajo -Force }
        if (Test-Path -LiteralPath $generacion -PathType Leaf) { Remove-Item -LiteralPath $generacion }
    }
}
