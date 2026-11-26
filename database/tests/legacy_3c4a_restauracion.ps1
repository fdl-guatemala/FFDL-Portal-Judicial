param(
    [Parameter(Mandatory)][string]$Directorio,
    [Parameter(Mandatory)][string]$Base,
    [Parameter(Mandatory)][int]$PuertoOrigen
)
$ErrorActionPreference = 'Stop'
$raiz = (Resolve-Path -LiteralPath $Directorio).ProviderPath
$target = (Resolve-Path -LiteralPath 'backend/target').ProviderPath
if ((Split-Path -Parent $raiz) -cne $target -or (Split-Path -Leaf $raiz) -notmatch '^legacy3c4a-pg-[a-f0-9]{12}$' -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint) -or
    $Base -notmatch '^legacy3c3a_[a-f0-9]{12}$' -or $PuertoOrigen -lt 1024 -or $PuertoOrigen -in @(5432,5433)) {
    throw 'Destino de restauracion de laboratorio no autorizado'
}
$clusterOrigen = Join-Path $raiz 'cluster'
$rec = Join-Path $raiz 'restaurado'
$bin = Join-Path $raiz 'pgsql/bin'
$backup = Join-Path $raiz 'restauracion.dump'
$roles = Join-Path $raiz 'restauracion-roles.sql'
$registro = Join-Path $raiz 'registro-externo.json'
$pwfile = Join-Path $raiz 'restaurado-pass'
$pidfile = Join-Path $rec 'postmaster.pid'
$secretOrig = $env:PGPASSWORD
$secretAdmin = [guid]::NewGuid().ToString('N')
$secretInvoc = [guid]::NewGuid().ToString('N')
$lote = '00000000-0000-4000-b000-000000000001'
$tramite = '00000000-0000-4000-b000-000000000002'
$clave = '00000000-0000-4000-b000-000000000003'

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
        '--exclude-schema=legacy_4a','--exclude-table=public.legacy_*')) |
        Where-Object { $_ -notmatch '^\\(un)?restrict\b' -and $_ -notmatch '^\s*$' }) -join "`n"
}
function ContenidoVisible([int]$puerto,[string]$usuario) {
    QueryLab $puerto $usuario $Base "SELECT EXISTS (SELECT 1 FROM public.legacy_lote WHERE id='$lote') OR EXISTS (SELECT 1 FROM public.legacy_analisis WHERE lote_id='$lote') OR EXISTS (SELECT 1 FROM public.legacy_evento WHERE lote_id='$lote')"
}
function ProcesoIdentificado([int]$puerto) {
    if (!(Test-Path -LiteralPath $pidfile)) { return $false }
    $meta = Get-Content -LiteralPath $pidfile
    return ($meta.Count -ge 4 -and $meta[1].Replace('/','\') -eq $rec -and $meta[3] -eq "$puerto" -and
        (netstat -ano -p TCP | Select-String ("127\.0\.0\.1:" + $puerto + '\s+\S+\s+LISTENING\s+' + $meta[0] + '\s*$')))
}
try {
    VerificarInstancia $PuertoOrigen 'legacy_fixture' $Base $clusterOrigen
    $antesOrigen = Judicial $PuertoOrigen 'legacy_fixture'
    PgLab psql ((ConnLab $PuertoOrigen 'legacy_fixture')+@('-d',$Base,'-X','-q','-v','ON_ERROR_STOP=1',
         '-f',(Resolve-Path -LiteralPath 'database/tests/legacy_3c4a_respaldo.sql').Path))
    PgLab pg_dump ((ConnLab $PuertoOrigen 'legacy_fixture')+@('-Fc','-d',$Base,'-f',$backup))
    PgLab pg_dumpall ((ConnLab $PuertoOrigen 'legacy_fixture')+@('--roles-only','--no-role-passwords','-f',$roles))
    $env:PGPASSWORD = $env:LEGACY_4A_EJECUTOR
    if ((QueryLab $PuertoOrigen 'legacy_4a_ejecutor' $Base "SELECT legacy_4a.purgar_tramite('$tramite')") -ne $clave) {
        throw 'Purga fuente no confirmada'
    }
    $env:PGPASSWORD = $secretOrig
    $recibo = QueryLab $PuertoOrigen 'legacy_fixture' $Base "SELECT row_to_json(e) FROM public.legacy_evidencia_disposicion e WHERE clave_ejecucion='$clave'"
    if (!$recibo -or (ContenidoVisible $PuertoOrigen 'legacy_fixture') -ne 'f' -or (Judicial $PuertoOrigen 'legacy_fixture') -cne $antesOrigen) {
        throw 'La fuente no se encuentra conciliada'
    }
    [IO.File]::WriteAllText($registro, $recibo)
    $digest = (Get-FileHash -LiteralPath $registro -Algorithm SHA256).Hash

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
    if ((ContenidoVisible $puerto 'legacy_rec_fixture') -ne 't') { throw 'El respaldo no reintrodujo el lote de prueba' }
    $antesRec = Judicial $puerto 'legacy_rec_fixture'

    function AutorizarConciliacion([string]$archivo) {
        if (!(Test-Path -LiteralPath $archivo) -or (Get-FileHash -LiteralPath $archivo -Algorithm SHA256).Hash -ne $digest) {
            return $false
        }
        $registroExterno = Get-Content -LiteralPath $archivo -Raw | ConvertFrom-Json
        return ($registroExterno.lote_ref -ceq $lote -and $registroExterno.disposicion_ref -ceq $tramite -and
            $registroExterno.clave_ejecucion -ceq $clave -and $registroExterno.resultado -ceq 'CONFIRMADA')
    }

    $incompleto = Join-Path $raiz 'registro-incompleto.json'
    [IO.File]::WriteAllText($incompleto, '{}')
    if ((AutorizarConciliacion (Join-Path $raiz 'registro-ausente.json')) -or (AutorizarConciliacion $incompleto) -or
        (ContenidoVisible $puerto 'legacy_rec_fixture') -ne 't') { throw 'Fallo del bloqueo de reapertura' }
    if (!(AutorizarConciliacion $registro)) { throw 'Registro externo de prueba incompleto' }

    $env:PGPASSWORD = $secretInvoc
    if ((QueryLab $puerto 'legacy_4a_ejecutor' $Base "SELECT legacy_4a.purgar_tramite('$tramite')") -ne $clave) {
        throw 'Conciliacion no confirmada'
    }
    $env:PGPASSWORD = $secretAdmin
    $original = $recibo | ConvertFrom-Json
    $restaurado = QueryLab $puerto 'legacy_rec_fixture' $Base "SELECT row_to_json(e) FROM public.legacy_evidencia_disposicion e WHERE clave_ejecucion='$clave'" | ConvertFrom-Json
    foreach ($campo in $original.PSObject.Properties.Name) {
        if ($campo -ne 'confirmada_en' -and $original.$campo -cne $restaurado.$campo) {
            throw 'La evidencia reconciliada difiere en sus referencias o conteos'
        }
    }
    if ((ContenidoVisible $puerto 'legacy_rec_fixture') -ne 'f' -or (Judicial $puerto 'legacy_rec_fixture') -cne $antesRec -or
        !(AutorizarConciliacion $registro)) { throw 'Reapertura bloqueada por verificacion incompleta' }
    'Restauracion: lote reaparecido y conciliado; reapertura bloqueada con registros ausentes o incompletos.'
    'Evidencia original externa conservada, contenido ausente y volcado judicial restaurado identico.'
} finally {
    $env:PGPASSWORD = $secretOrig
    if (Test-Path -LiteralPath $pwfile) { Remove-Item -LiteralPath $pwfile -Force }
    if (Test-Path -LiteralPath $pidfile) {
        if (!(ProcesoIdentificado $puerto)) { throw 'Identidad del cluster restaurado no verificada para detenerlo' }
        PgLab pg_ctl @('-D',$rec,'-m','fast','-w','stop')
    }
    if (Test-Path -LiteralPath $pidfile) { throw 'El cluster restaurado sigue activo' }
}
