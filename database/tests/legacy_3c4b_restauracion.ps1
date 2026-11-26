param(
    [Parameter(Mandatory)][string]$Directorio,
    [Parameter(Mandatory)][string]$Base,
    [Parameter(Mandatory)][int]$PuertoOrigen,
    [switch]$EnsayoOutbox
)
$ErrorActionPreference = 'Stop'
$raiz = (Resolve-Path -LiteralPath $Directorio).ProviderPath
$target = (Resolve-Path -LiteralPath 'backend/target').ProviderPath
$serie = if ($EnsayoOutbox) { '3c4c' } else { '3c4b' }
if ((Split-Path -Parent $raiz) -cne $target -or (Split-Path -Leaf $raiz) -notmatch "^legacy$serie-pg-[a-f0-9]{12}$" -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint) -or
    $Base -notmatch '^legacy3c3a_[a-f0-9]{12}$' -or $PuertoOrigen -lt 1024 -or $PuertoOrigen -in @(5432,5433)) {
    throw 'Destino de restauracion de laboratorio no autorizado'
}
$clusterOrigen = Join-Path $raiz 'cluster'
$rec = Join-Path $raiz 'restaurado'
$bin = Join-Path $raiz 'pgsql/bin'
$backup = Join-Path $raiz 'restauracion.dump'
$roles = Join-Path $raiz 'restauracion-roles.sql'
$registro = (New-Item -ItemType Directory (Join-Path $raiz 'recibos-externos')).FullName
$controles = (New-Item -ItemType Directory (Join-Path $raiz 'controles-externos')).FullName
$custodia = (New-Item -ItemType Directory (Join-Path $raiz 'custodia-laboratorio')).FullName
$pwfile = Join-Path $raiz 'restaurado-pass'
$pidfile = Join-Path $rec 'postmaster.pid'
$secretOrig = $env:PGPASSWORD
$secretAdmin = [guid]::NewGuid().ToString('N')
$secretInvoc = [guid]::NewGuid().ToString('N')
$cohorte = @(10..12 | ForEach-Object {
    $prefijo = '00000000-0000-4000-b{0:D3}' -f $_
    [pscustomobject]@{ prefijo=$prefijo; lote="$prefijo-000000000001"; tramite="$prefijo-000000000002"; clave="$prefijo-000000000003" }
})
$rutaModulo = (Resolve-Path -LiteralPath 'database/tests/legacy_3c4b_registro.ps1').Path
. ([ScriptBlock]::Create([IO.File]::ReadAllText($rutaModulo)))
function Nueva-Clave4B {
    $bytes = New-Object byte[] 32
    $aleatorio = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $aleatorio.GetBytes($bytes); [Convert]::ToBase64String($bytes) }
    finally { $aleatorio.Dispose() }
}
$claveRecibos = Nueva-Clave4B
$claveControl = Nueva-Clave4B
$flujo = [guid]::NewGuid().ToString()
$observaciones = [pscustomobject]@{ fallos=0 }
$restauracionesBloqueadas = 0
$retrasoMaxSegundos = 0
function Debe-Fallar([scriptblock]$accion,[string]$codigo) {
    try { & $accion | Out-Null } catch {
        if ($_.Exception.Message -ceq $codigo) { return }
        throw
    }
    throw "Se permitio una accion que debio devolver $codigo"
}

function PgLab([string]$exe, [string[]]$argPg) {
    & (Join-Path $bin "$exe.exe") @argPg
    if ($LASTEXITCODE -ne 0) { throw "$exe fallo en el laboratorio de restauracion" }
}
function ConnLab([int]$puerto,[string]$usuario) { @('-h','127.0.0.1','-p',"$puerto",'-U',$usuario,'-w') }
function QueryLab([int]$puerto,[string]$usuario,[string]$db,[string]$query) {
    PgLab psql ((ConnLab $puerto $usuario)+@('-d',$db,'-XAt','-v','ON_ERROR_STOP=1','-c',$query))
}
function VerificarInstancia([int]$puerto,[string]$usuario,[string]$db,[string]$data) {
    $identidad = QueryLab $puerto $usuario $db "SELECT current_database(),current_setting('server_version'),inet_server_port(),current_setting('data_directory')"
    if ($identidad -notlike "$db|17.*|$puerto|*" -or !$identidad.Replace('/','\').EndsWith("|$data")) {
        throw 'Version, puerto o directorio de la instancia no coincide'
    }
    "Instancia verificada: $identidad"
}
function Judicial([int]$puerto,[string]$usuario) {
    (PgLab pg_dump ((ConnLab $puerto $usuario)+@('-d',$Base,'--exclude-schema=legacy_test',
        '--exclude-schema=legacy_4a','--exclude-schema=legacy_4c','--exclude-table=public.legacy_*')) |
        Where-Object { $_ -notmatch '^\\(un)?restrict\b' -and $_ -notmatch '^\s*$' }) -join "`n"
}
function ContenidoVisible([int]$puerto,[string]$usuario,[string]$lote) {
    QueryLab $puerto $usuario $Base "SELECT EXISTS (SELECT 1 FROM public.legacy_lote WHERE id='$lote') OR EXISTS (SELECT 1 FROM public.legacy_analisis WHERE lote_id='$lote') OR EXISTS (SELECT 1 FROM public.legacy_evento WHERE lote_id='$lote')"
}
function ProcesoIdentificado([int]$puerto) {
    if (!(Test-Path -LiteralPath $pidfile)) { return $false }
    $meta = Get-Content -LiteralPath $pidfile
    return ($meta.Count -ge 4 -and $meta[1].Replace('/','\') -eq $rec -and $meta[3] -eq "$puerto" -and
        (netstat -ano -p TCP | Select-String ("127\.0\.0\.1:" + $puerto + '\s+\S+\s+LISTENING\s+' + $meta[0] + '\s*$')))
}
function OrigenIdentificado {
    $rutaPid = Join-Path $clusterOrigen 'postmaster.pid'
    if (!(Test-Path -LiteralPath $rutaPid)) { return $false }
    $meta = Get-Content -LiteralPath $rutaPid
    return ($meta.Count -ge 4 -and $meta[1].Replace('/','\') -ceq $clusterOrigen -and $meta[3] -eq "$PuertoOrigen" -and
        (netstat -ano -p TCP | Select-String ("127\.0\.0\.1:" + $PuertoOrigen + '\s+\S+\s+LISTENING\s+' + $meta[0] + '\s*$')))
}
function Detener-Origen {
    if (!(OrigenIdentificado)) { throw 'No se identifico el proceso de origen para simular su perdida' }
    PgLab pg_ctl @('-D',$clusterOrigen,'-m','fast','-w','stop')
    if (Test-Path -LiteralPath (Join-Path $clusterOrigen 'postmaster.pid')) { throw 'La fuente sigue activa' }
}
try {
    VerificarInstancia $PuertoOrigen 'legacy_fixture' $Base $clusterOrigen
    $antesOrigen = Judicial $PuertoOrigen 'legacy_fixture'
    $plantilla = Get-Content -Encoding UTF8 -LiteralPath 'database/tests/legacy_3c4a_respaldo.sql' -Raw
    foreach ($item in $cohorte) {
        $sqlSemilla = Join-Path $raiz "semilla-$($item.lote).sql"
        [IO.File]::WriteAllText($sqlSemilla,$plantilla.Replace('00000000-0000-4000-b000',$item.prefijo).
            Replace('LAB_RESTAURACION',"LAB_$($item.lote)"))
        PgLab psql ((ConnLab $PuertoOrigen 'legacy_fixture')+@('-d',$Base,'-X','-q','-v','ON_ERROR_STOP=1','-f',$sqlSemilla))
    }

    $secretoPublicador = [guid]::NewGuid().ToString('N')
    if ($EnsayoOutbox) {
        PgLab psql ((ConnLab $PuertoOrigen 'legacy_fixture')+@('-d',$Base,'-X','-q','-v','ON_ERROR_STOP=1',
            '-v',"password_publicador=$secretoPublicador",
            '-f',(Resolve-Path -LiteralPath 'database/tests/legacy_3c4c_outbox.sql').Path))
    } else {
        QueryLab $PuertoOrigen 'legacy_fixture' $Base "CREATE ROLE legacy_4b_publicador LOGIN NOINHERIT PASSWORD '$secretoPublicador'; GRANT SELECT (lote_ref,disposicion_ref,clave_ejecucion,confirmada_en,version_politica,resultado,lotes_eliminados,analisis_eliminados,operaciones_eliminadas,incidencias_eliminadas,revisiones_eliminadas,eventos_preparacion_eliminados) ON public.legacy_evidencia_disposicion TO legacy_4b_publicador" | Out-Null
    }
    PgLab pg_dump ((ConnLab $PuertoOrigen 'legacy_fixture')+@('-Fc','-d',$Base,'-f',$backup))
    PgLab pg_dumpall ((ConnLab $PuertoOrigen 'legacy_fixture')+@('--roles-only','--no-role-passwords','-f',$roles))

    $env:PGPASSWORD = $env:LEGACY_4A_EJECUTOR
    # El invocador PostgreSQL carece de capacidad de escritura en archivos del servidor.
    $destinoIndebido = (Join-Path $registro 'escritura-indebida').Replace('\','/')
    $probarArchivo = "DO `$lab`$ BEGIN COPY (SELECT 1) TO '$destinoIndebido'; RAISE EXCEPTION 'ESCRITURA_INDEBIDA'; EXCEPTION WHEN insufficient_privilege THEN NULL; END `$lab`$;"
    QueryLab $PuertoOrigen 'legacy_4a_ejecutor' $Base $probarArchivo | Out-Null
    if (Test-Path -LiteralPath $destinoIndebido) { throw 'El ejecutor pudo escribir en el registro externo' }

    function Purgar-Fuente($item) {
        $env:PGPASSWORD = $env:LEGACY_4A_EJECUTOR
        if ((QueryLab $PuertoOrigen 'legacy_4a_ejecutor' $Base "SELECT legacy_4a.purgar_tramite('$($item.tramite)')") -ne $item.clave) {
            throw 'PURGA_FUENTE_NO_CONFIRMADA'
        }
    }

    function Recibos-Fuente {
        $env:PGPASSWORD = $secretoPublicador
        $ids = ($cohorte | ForEach-Object { "'$($_.lote)'" }) -join ','
        $consulta = @"
SELECT row_to_json(e) FROM
 (SELECT lote_ref, disposicion_ref, clave_ejecucion, confirmada_en, version_politica, resultado,
         lotes_eliminados, analisis_eliminados, operaciones_eliminadas, incidencias_eliminadas,
         revisiones_eliminadas, eventos_preparacion_eliminados
  FROM public.legacy_evidencia_disposicion WHERE lote_ref IN ($ids) ORDER BY lote_ref) e
"@
        foreach ($linea in @(QueryLab $PuertoOrigen 'legacy_4b_publicador' $Base $consulta)) {
            $linea | ConvertFrom-Json
        }
    }
    if ($EnsayoOutbox) {
        . ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4c_escenarios.ps1')))
    } else {
    Purgar-Fuente $cohorte[0]
    $confirmadas = @(Recibos-Fuente)
    if ($confirmadas.Count -ne 1) { throw 'No se recupero la purga confirmada desde PostgreSQL' }
    Debe-Fallar { Publicar-Recibo4B (Join-Path $raiz 'almacen-ausente') $flujo $claveRecibos $confirmadas[0] } 'REGISTRO_NO_DISPONIBLE'
    $pendientes = $confirmadas.Count - (Leer-Registro4B $registro $flujo $claveRecibos).Count
    if ($pendientes -ne 1) { throw 'No se detecto la publicacion pendiente' }
    Debe-Fallar { Sellar-Registro4B $registro $flujo $claveRecibos $controles $claveControl 1 @($confirmadas[0].clave_ejecucion) } 'PUBLICACIONES_PENDIENTES'
    Debe-Fallar {
        Publicar-Recibo4B $registro $flujo $claveRecibos $confirmadas[0] | Out-Null
        throw 'RESPUESTA_EXTERNA_PERDIDA_SIMULADA'
    } 'RESPUESTA_EXTERNA_PERDIDA_SIMULADA'
    $previo = (Leer-Registro4B $registro $flujo $claveRecibos)[0].hash
    if ((Publicar-Recibo4B $registro $flujo $claveRecibos $confirmadas[0]) -cne $previo) {
        throw 'El reintento cambio el recibo confirmado'
    }
    $controlAnterior = Sellar-Registro4B $registro $flujo $claveRecibos $controles $claveControl 1 @($confirmadas[0].clave_ejecucion)

    Purgar-Fuente $cohorte[1]
    Purgar-Fuente $cohorte[2]
    $confirmadas = @(Recibos-Fuente)
    if ($confirmadas.Count -ne $cohorte.Count) { throw 'No coincide el conjunto confirmado para el ensayo' }
    $jobs = @()
    try {
        foreach ($i in 1..2) {
            $jobs += Start-Job -ScriptBlock {
                param($modulo,$ruta,$idFlujo,$secreto,$reciboJson)
                $ErrorActionPreference='Stop'
                . ([ScriptBlock]::Create([IO.File]::ReadAllText($modulo)))
                Publicar-Recibo4B $ruta $idFlujo $secreto ($reciboJson | ConvertFrom-Json)
            } -ArgumentList $rutaModulo,$registro,$flujo,$claveRecibos,($confirmadas[1] | ConvertTo-Json -Compress)
        }
        $jobs | Wait-Job -Timeout 25 | Out-Null
        if (@($jobs | Where-Object State -ne 'Completed').Count) { throw 'Fallo de publicacion concurrente' }
        $confirmaciones = @($jobs | Receive-Job)
        if ($confirmaciones.Count -ne 2 -or $confirmaciones[0] -cne $confirmaciones[1] -or
            (Leer-Registro4B $registro $flujo $claveRecibos).Count -ne 2) { throw 'Publicacion concurrente duplicada' }
    } finally {
        $jobs | Remove-Job -Force
    }
    Publicar-Recibo4B $registro $flujo $claveRecibos $confirmadas[2] | Out-Null
    $controlFinal = Sellar-Registro4B $registro $flujo $claveRecibos $controles $claveControl 2 @($confirmadas.clave_ejecucion)
    $anclaRuta = Join-Path $custodia 'ultimo-control.json'
    Nuevo-Objeto4B $anclaRuta ($controlFinal | ConvertTo-Json -Compress)
    $ancla = Get-Content -LiteralPath $anclaRuta -Raw | ConvertFrom-Json
    $legitimos = Verificar-Registro4B $registro $flujo $claveRecibos $controles $claveControl $ancla
    }

    function Verificar-FallosRegistro {
    $baseRecibos = @(Get-ChildItem -LiteralPath $registro -File -Filter '*.rec' | Sort-Object Name |
        ForEach-Object { [IO.File]::ReadAllText($_.FullName) })
    function Variante([string]$nombre,[object[]]$sobres) {
        $ruta = (New-Item -ItemType Directory (Join-Path $raiz $nombre)).FullName
        for ($i=0; $i -lt $sobres.Count; $i++) {
            if ($null -ne $sobres[$i]) { Nuevo-Objeto4B (Join-Path $ruta ('{0:D8}.rec' -f ($i+1))) $sobres[$i] }
        }
        return $ruta
    }
    function Probar-Bloqueo([string]$ruta,[string]$rutaControl,[string]$secreto,$referencia,[string]$codigo) {
        Debe-Fallar { Verificar-Registro4B $ruta $flujo $claveRecibos $rutaControl $secreto $referencia } $codigo
        $observaciones.fallos++
    }
    $intermedio = Variante 'manipulacion-intermedio' @($baseRecibos[0],$null,$baseRecibos[2])
    Probar-Bloqueo $intermedio $controles $claveControl $ancla 'SECUENCIA_INCOMPLETA'
    $final = Variante 'manipulacion-truncado' @($baseRecibos[0],$baseRecibos[1])
    Probar-Bloqueo $final $controles $claveControl $ancla 'COBERTURA_INCOMPLETA'
    $reordenado = Variante 'manipulacion-orden' @($baseRecibos[1],$baseRecibos[0],$baseRecibos[2])
    Probar-Bloqueo $reordenado $controles $claveControl $ancla 'CADENA_INCONSISTENTE'
    $alterado = $baseRecibos[1] | ConvertFrom-Json
    $alterado.cuerpo = $alterado.cuerpo.Replace('RETENCION_90D_V1','RETENCION_LAB_V2')
    $alterado.hash = Huella-4B $alterado.cuerpo
    $alteracion = Variante 'manipulacion-contenido' @($baseRecibos[0],($alterado | ConvertTo-Json -Compress),$baseRecibos[2])
    Probar-Bloqueo $alteracion $controles $claveControl $ancla 'RECIBO_NO_AUTENTICO'
    $duplicadoCuerpo = [ordered]@{ flujo=$flujo; numero=3; anterior=$legitimos[1].hash; recibo=$legitimos[0].recibo } | ConvertTo-Json -Compress -Depth 5
    $duplicadoSobre = [ordered]@{ cuerpo=$duplicadoCuerpo; hash=(Huella-4B $duplicadoCuerpo)
        mac=(Mac-4B $claveRecibos 'recibo-v1' $duplicadoCuerpo) } | ConvertTo-Json -Compress
    $duplicado = Variante 'manipulacion-duplicado' @($baseRecibos[0],$baseRecibos[1],$duplicadoSobre)
    Probar-Bloqueo $duplicado $controles $claveControl $ancla 'RECIBO_DUPLICADO'
    $otroControl = Variante 'control-distinto' @()
    Nuevo-Objeto4B (Join-Path $otroControl '00000002.chk') ([IO.File]::ReadAllText((Join-Path $controles '00000001.chk')))
    Probar-Bloqueo $registro $otroControl $claveControl $ancla 'CONTROL_NO_AUTENTICO'
    Probar-Bloqueo $registro $controles (Nueva-Clave4B) $ancla 'CONTROL_NO_AUTENTICO'
    Debe-Fallar { Verificar-Registro4B $registro $flujo (Nueva-Clave4B) $controles $claveControl $ancla } 'RECIBO_NO_AUTENTICO'
    $observaciones.fallos++
    Probar-Bloqueo (Join-Path $raiz 'registro-ausente') $controles $claveControl $ancla 'REGISTRO_NO_DISPONIBLE'
    Probar-Bloqueo $registro (Variante 'control-ausente' @()) $claveControl $ancla 'CONTROL_NO_DISPONIBLE'
    Probar-Bloqueo $registro $controles $claveControl $null 'CONTROL_ESPERADO_AUSENTE'
    try {
        Nuevo-Objeto4B (Join-Path $registro '00000001.rec') 'sobrescritura'
        throw 'SOBRESCRITURA_ACEPTADA'
    } catch [IO.IOException] { }
    if ([IO.File]::ReadAllText((Join-Path $registro '00000001.rec')) -cne $baseRecibos[0]) { throw 'Recibo historico alterado' }
    return $intermedio
    }
    if (!$EnsayoOutbox) { $intermedio = Verificar-FallosRegistro }
    $env:PGPASSWORD = $secretOrig
    foreach ($item in $cohorte) {
        if ((ContenidoVisible $PuertoOrigen 'legacy_fixture' $item.lote) -ne 'f') { throw 'Contenido presente en fuente' }
    }
    if ((Judicial $PuertoOrigen 'legacy_fixture') -cne $antesOrigen) { throw 'Cambios judiciales en la fuente' }
    # Simula la pérdida de disponibilidad de la fuente antes de levantar el destino.
    Detener-Origen

    $env:PGPASSWORD = $secretAdmin
    [IO.File]::WriteAllText($pwfile, $secretAdmin)
    PgLab initdb @('-D',$rec,'-U','legacy_rec_fixture','--encoding=UTF8','--locale=C','--auth=scram-sha-256',"--pwfile=$pwfile") | Out-Null
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
    $listener.Start()
    try { $puerto = $listener.LocalEndpoint.Port } finally { $listener.Stop() }
    if ($puerto -lt 1024 -or $puerto -in @(5432,5433,$PuertoOrigen)) { throw 'Puerto de recuperacion invalido' }
    $log = Join-Path $raiz 'restaurado.log'
    $starter = Start-Process -WindowStyle Hidden -PassThru -FilePath (Join-Path $bin 'pg_ctl.exe') -ArgumentList "-D `"$rec`" -l `"$log`" -o `"-h 127.0.0.1 -p $puerto`" -w start" -RedirectStandardOutput (Join-Path $raiz 'rec-start.out') -RedirectStandardError (Join-Path $raiz 'rec-start.err')
    $listo = $false
    for ($i=0; $i -lt 60; $i++) {
        if (ProcesoIdentificado $puerto) {
            & (Join-Path $bin 'pg_isready.exe') -q -h 127.0.0.1 -p $puerto -d postgres
            if ($LASTEXITCODE -eq 0) { $listo = $true; break }
        }
        $starter.Refresh()
        if ($starter.HasExited -and $starter.ExitCode -ne 0) { break }
        Start-Sleep -Milliseconds 250
    }
    if (!$listo) { throw 'No se verifico el proceso recuperado' }
    VerificarInstancia $puerto 'legacy_rec_fixture' 'postgres' $rec
    $connRec = ConnLab $puerto 'legacy_rec_fixture'
    PgLab psql ($connRec+@('-d','postgres','-X','-q','-v','ON_ERROR_STOP=1','-f',$roles))
    PgLab createdb ($connRec+@($Base))
    VerificarInstancia $puerto 'legacy_rec_fixture' $Base $rec
    PgLab pg_restore ($connRec+@('-d',$Base,'--exit-on-error','--single-transaction',$backup))
    QueryLab $puerto 'legacy_rec_fixture' $Base "ALTER ROLE legacy_4a_ejecutor PASSWORD '$secretInvoc'" | Out-Null
    QueryLab $puerto 'legacy_rec_fixture' $Base "UPDATE legacy_test.purga_entorno SET iniciado_en=pg_postmaster_start_time(),puerto=inet_server_port()" | Out-Null

    $antesRec = Judicial $puerto 'legacy_rec_fixture'
    foreach ($item in $cohorte) {
        if ((ContenidoVisible $puerto 'legacy_rec_fixture' $item.lote) -ne 't') { throw 'El respaldo no reintrodujo los tres lotes' }
    }
    if ($EnsayoOutbox) {
        . ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4c_recuperacion.ps1')))
        $intermedio = Verificar-FallosRegistro
    }
    foreach ($recibo in $confirmadas) {
        $retraso = ([DateTimeOffset]::UtcNow - [DateTimeOffset]::Parse($recibo.confirmada_en)).TotalSeconds
        $retrasoMaxSegundos = [Math]::Max($retrasoMaxSegundos,$retraso)
    }
    function Conciliar([string]$ruta,[int]$interrumpirDespues) {
        $recibos = Verificar-Registro4B $ruta $flujo $claveRecibos $controles $claveControl $ancla
        if ($EnsayoOutbox) { Exigir-Cobertura4C $recibos }
        $env:PGPASSWORD = $secretAdmin
        # Comprobar todo el alcance antes de realizar la primera eliminación.
        foreach ($entrada in $recibos) {
            $r = $entrada.recibo
            $encontrada = QueryLab $puerto 'legacy_rec_fixture' $Base "SELECT count(*) FROM public.legacy_disposicion WHERE id='$($r.disposicion_ref)' AND lote_ref='$($r.lote_ref)' AND clave_ejecucion='$($r.clave_ejecucion)'"
            if ($encontrada -ne '1') { throw 'TRAMITE_RESTAURADO_NO_COINCIDE' }
        }
        $env:PGPASSWORD = $secretInvoc
        $procesadas = 0
        foreach ($entrada in $recibos) {
            $r = $entrada.recibo
            if ((QueryLab $puerto 'legacy_4a_ejecutor' $Base "SELECT legacy_4a.purgar_tramite('$($r.disposicion_ref)')") -ne $r.clave_ejecucion) {
                throw 'CONCILIACION_NO_CONFIRMADA'
            }
            $procesadas++
            if ($interrumpirDespues -eq $procesadas) { throw 'CONCILIACION_INTERRUMPIDA_SIMULADA' }
        }
        $env:PGPASSWORD = $secretAdmin
        foreach ($entrada in $recibos) {
            $r = $entrada.recibo
            if ((ContenidoVisible $puerto 'legacy_rec_fixture' $r.lote_ref) -ne 'f') { throw 'CONTENIDO_REAPARECIDO' }
            $columnas = @('lotes_eliminados','analisis_eliminados','operaciones_eliminadas','incidencias_eliminadas',
                'revisiones_eliminadas','eventos_preparacion_eliminados')
            $seleccion = $columnas -join ','
            $enBase = QueryLab $puerto 'legacy_rec_fixture' $Base "SELECT $seleccion FROM public.legacy_evidencia_disposicion WHERE clave_ejecucion='$($r.clave_ejecucion)' AND lote_ref='$($r.lote_ref)' AND disposicion_ref='$($r.disposicion_ref)' AND resultado='CONFIRMADA' AND version_politica='$($r.version_politica)'"
            $esperado = ($columnas | ForEach-Object { $r[$_] }) -join '|'
            if ($enBase -cne $esperado) { throw 'EVIDENCIA_RESTAURADA_NO_COINCIDE' }
        }
        Verificar-Registro4B $ruta $flujo $claveRecibos $controles $claveControl $ancla | Out-Null
        if ($EnsayoOutbox) { Confirmar-Restaurados4C }
        if ((Judicial $puerto 'legacy_rec_fixture') -cne $antesRec) { throw 'Cambios judiciales en la restauracion' }
        return $procesadas
    }

    Debe-Fallar { Conciliar $intermedio 0 } 'SECUENCIA_INCOMPLETA'
    $restauracionesBloqueadas++
    foreach ($item in $cohorte) {
        if ((ContenidoVisible $puerto 'legacy_rec_fixture' $item.lote) -ne 't') { throw 'Se actuo con cobertura incompleta' }
    }
    Debe-Fallar { Conciliar $registro 1 } 'CONCILIACION_INTERRUMPIDA_SIMULADA'
    $restauracionesBloqueadas++
    $env:PGPASSWORD = $secretAdmin
    if ((ContenidoVisible $puerto 'legacy_rec_fixture' $legitimos[0].recibo.lote_ref) -ne 'f' -or
        (ContenidoVisible $puerto 'legacy_rec_fixture' $legitimos[1].recibo.lote_ref) -ne 't') {
        throw 'La interrupcion no dejo la conciliacion parcial esperada'
    }
    if ((Conciliar $registro 0) -ne 3 -or (Conciliar $registro 0) -ne 3) {
        throw 'La conciliacion repetida no fue idempotente'
    }
    $finales = Verificar-Registro4B $registro $flujo $claveRecibos $controles $claveControl $ancla
    if ($finales.Count -ne 3 -or $finales[-1].hash -cne $legitimos[-1].hash) { throw 'Recibos externos alterados al conciliar' }
    if ($EnsayoOutbox) {
        [ordered]@{ rollbacks_atomicos=$diagnostico4C.rollbacks
            pendientes_sin_recibo=$diagnostico4C.pendientesSinRecibo; pendientes_con_recibo=$diagnostico4C.pendientesConRecibo
            bloqueos_por_cobertura_o_disponibilidad=$diagnostico4C.bloqueoSinOrigen
            recibos_con_acuse_coincidente=$confirmadas.Count; eventos_conciliados=$finales.Count } | ConvertTo-Json -Compress
    }
    [ordered]@{ confirmadas_postgresql=$confirmadas.Count; pendientes_detectadas=$pendientes; pendientes_finales=0
        recibos_externos=$finales.Count; ultimo_control=$ancla.generacion; retraso_observado_segundos=[Math]::Ceiling($retrasoMaxSegundos)
        fallos_integridad_o_disponibilidad=$observaciones.fallos; restauraciones_bloqueadas=$restauracionesBloqueadas
        conciliaciones_completadas=1; reintentos_conciliacion=1 } | ConvertTo-Json -Compress
    'Restauracion multiple verificada sin la fuente; conciliacion interrumpida, reanudada y repetida sin duplicados.'
    'Volcados judiciales de origen y restauracion conservados.'
} finally {
    $env:PGPASSWORD = $secretOrig
    if (Test-Path -LiteralPath $pwfile) { Remove-Item -LiteralPath $pwfile -Force }
    if (Test-Path -LiteralPath $pidfile) {
        if (!(ProcesoIdentificado $puerto)) { throw 'Identidad del cluster restaurado no verificada para detenerlo' }
        PgLab pg_ctl @('-D',$rec,'-m','fast','-w','stop')
    }
    if (Test-Path -LiteralPath $pidfile) { throw 'El cluster restaurado sigue activo' }
}
