param(
    [Parameter(Mandatory)][string]$Directorio,
    [Parameter(Mandatory)][string]$Base,
    [Parameter(Mandatory)][int]$PuertoOrigen
)
$ErrorActionPreference='Stop'
$raiz=(Resolve-Path -LiteralPath $Directorio).ProviderPath
if ((Split-Path -Parent $raiz) -cne (Resolve-Path 'backend/target').ProviderPath -or
    (Split-Path -Leaf $raiz) -cnotmatch '^legacy3c4d-pg-[a-f0-9]{12}$' -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint) -or
    $Base -cnotmatch '^legacy3c3a_[a-f0-9]{12}$' -or $PuertoOrigen -lt 1024 -or $PuertoOrigen -in @(5432,5433)) {
    throw 'El ensayo requiere destinos desechables 3C.4D'
}
$bin=Join-Path $raiz 'pgsql/bin'
$claveAdmin=$env:PGPASSWORD
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_nodos.ps1')))
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4b_registro.ps1')))
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4c_publicador.ps1')))
$primario=[pscustomobject]@{nombre='origen'; puerto=$PuertoOrigen; dir=(Join-Path $raiz 'cluster')}
$replica=Nuevo-Nodo4D 'replica'
$incompleto=Nuevo-Nodo4D 'pitr-incompleto'
$pitr=Nuevo-Nodo4D 'pitr'
if (@($primario.puerto,$replica.puerto,$incompleto.puerto,$pitr.puerto | Sort-Object -Unique).Count -ne 4) { throw 'Puertos repetidos' }
$archivo=(New-Item -ItemType Directory -Path (Join-Path $raiz 'wal-archivo')).FullName
$archivoSinCola=(New-Item -ItemType Directory -Path (Join-Path $raiz 'wal-sin-cola')).FullName
$registro=(New-Item -ItemType Directory -Path (Join-Path $raiz 'recibos')).FullName
$sellos=(New-Item -ItemType Directory -Path (Join-Path $raiz 'sellos')).FullName
$custodia=(New-Item -ItemType Directory -Path (Join-Path $raiz 'custodia')).FullName
$flujo=[guid]::NewGuid().ToString()
$macRecibo=Nueva-Clave4D
$macSello=Nueva-Clave4D
$claveRep=[guid]::NewGuid().ToString('N')
$clavePublicador=[guid]::NewGuid().ToString('N')
$claveEjecutor=$env:LEGACY_4A_EJECUTOR
$medidas=[ordered]@{}
$cohorte=@(20..23 | ForEach-Object {
    $id='00000000-0000-4000-b{0:D3}' -f $_
    [pscustomobject]@{prefijo=$id;lote="$id-000000000001";tramite="$id-000000000002";clave="$id-000000000003"}
})
$respaldo=Join-Path $raiz 'base-fisica'

function Configurar-Replica4D([bool]$conectada) {
    $conn=if ($conectada) { $connRep } else { '' }
    [IO.File]::WriteAllText((Join-Path $replica.dir 'postgresql.auto.conf'),"archive_mode = off`nprimary_conninfo = '$conn'`n")
}
function Esperar-Replica4D([string]$modo) {
    Esperar4D {
        (Consulta4D $primario "SELECT count(*) FROM pg_stat_replication WHERE application_name='legacy4d_replica' AND usename='legacy4d_rep' AND client_addr='127.0.0.1' AND state='streaming' AND sync_state='$modo' AND flush_lsn IS NOT NULL") -eq '1'
    } "Replica no alcanza $modo"
}
function Modo-Sincrono4D([bool]$habilitado) {
    $nombres=if ($habilitado) { 'FIRST 1 (legacy4d_replica)' } else { '' }
    Consulta4D $primario "ALTER SYSTEM SET synchronous_standby_names='$nombres'" | Out-Null
    Consulta4D $primario 'SELECT pg_reload_conf()' | Out-Null
    if ($habilitado) { Esperar-Replica4D 'sync' } else { Esperar-Replica4D 'async' }
}
function Estado-Lote4D($nodo,$item) {
    Consulta4D $nodo "SELECT (SELECT count(*) FROM public.legacy_lote WHERE id='$($item.lote)'),(SELECT count(*) FROM public.legacy_evidencia_disposicion WHERE clave_ejecucion='$($item.clave)'),(SELECT count(*) FROM legacy_4c.outbox WHERE clave_ejecucion='$($item.clave)')"
}
function Iniciar-Purga4D([string]$etapa,$item,[string]$modo='on') {
    $sql=Join-Path $raiz "cliente-$etapa.sql"
    $salida=Join-Path $raiz "cliente-$etapa.out"
    [IO.File]::WriteAllText($sql,"BEGIN;`nSET LOCAL synchronous_commit='$modo';`nSELECT legacy_4a.purgar_tramite('$($item.tramite)');`nSELECT 'PRECOMMIT='||pg_current_wal_insert_lsn();`n\timing on`nCOMMIT;`n\echo ACK_LAB`n")
    $previa=$env:PGPASSWORD
    try {
        $env:PGPASSWORD=$claveEjecutor
        $p=Start-Process -WindowStyle Hidden -PassThru -FilePath (Join-Path $bin 'psql.exe') -ArgumentList "-h 127.0.0.1 -p $($primario.puerto) -U legacy_4a_ejecutor -w -d $Base -XqAt -v ON_ERROR_STOP=1 -f `"$sql`"" -RedirectStandardOutput $salida -RedirectStandardError (Join-Path $raiz "cliente-$etapa.err")
        $null=$p.Handle
    } finally { $env:PGPASSWORD=$previa }
    return [pscustomobject]@{proceso=$p; salida=$salida}
}
function Aceptado4D($cliente) {
    return [bool](Select-String -LiteralPath $cliente.salida -Pattern '^ACK_LAB$' -ErrorAction SilentlyContinue)
}
function Esperar-Commit4D($cliente,[string]$etapa) {
    # psql emite ACK_LAB solo tras COMMIT y con ON_ERROR_STOP habilitado.
    if (!$cliente.proceso.WaitForExit(25000) -or !(Aceptado4D $cliente) -or
        ($null -ne $cliente.proceso.ExitCode -and $cliente.proceso.ExitCode -ne 0)) {
        throw "COMMIT sin acuse: $etapa"
    }
    $tiempo=Select-String -LiteralPath $cliente.salida -Pattern '(?i)(time|tiempo):\s*([\d.]+)\s*ms'
    if (!$tiempo) { throw 'psql no entrego medida de COMMIT' }
    $medidas[$etapa+'_commit_ms']=[double]::Parse($tiempo.Matches[0].Groups[2].Value,[Globalization.CultureInfo]::InvariantCulture)
}
function Esperar-SyncRep4D($cliente) {
    Esperar4D {
        (Consulta4D $primario "SELECT count(*) FROM pg_stat_activity WHERE usename='legacy_4a_ejecutor' AND wait_event='SyncRep'") -eq '1'
    } 'No se observo espera SyncRep'
    if (Aceptado4D $cliente) { throw 'Acuse prematuro durante SyncRep' }
}
function Activar-Marca4D {
    Consulta4D $primario 'UPDATE legacy_test.purga_entorno SET iniciado_en=pg_postmaster_start_time(),puerto=inet_server_port()' | Out-Null
}

try {
    Verificar4D $primario
    $judicial=Volcado-Judicial4D $primario
    $plantilla=Get-Content -Encoding UTF8 -Raw -LiteralPath 'database/tests/legacy_3c4a_respaldo.sql'
    foreach ($item in $cohorte) {
        $ruta=Join-Path $raiz "semilla-$($item.prefijo).sql"
        [IO.File]::WriteAllText($ruta,$plantilla.Replace('00000000-0000-4000-b000',$item.prefijo).Replace('LAB_RESTAURACION',"LAB_$($item.lote)"))
        Ejecutar-Script4D $primario $ruta
    }
    Ejecutar-Script4D $primario (Resolve-Path 'database/tests/legacy_3c4c_outbox.sql').Path @('-v',"password_publicador=$clavePublicador")
    Consulta4D $primario "CREATE ROLE legacy4d_rep LOGIN REPLICATION NOINHERIT PASSWORD '$claveRep'" | Out-Null
    $filePass=Join-Path $raiz 'replicacion.pass'
    [IO.File]::WriteAllText($filePass,"127.0.0.1:$($primario.puerto):replication:legacy4d_rep:$claveRep`n")
    $connRep="host=127.0.0.1 port=$($primario.puerto) user=legacy4d_rep application_name=legacy4d_replica passfile=$($filePass.Replace('\','/'))"
    $archivador=(Resolve-Path 'database/tests/legacy_3c4d_archivo.ps1').Path.Replace('\','/')
    $rutaArchive=$archivo.Replace('\','/')
    Detener4D $primario
    [IO.File]::WriteAllText((Join-Path $primario.dir 'postgresql.auto.conf'),@"
wal_level = replica
fsync = on
synchronous_commit = on
archive_mode = on
archive_command = 'powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "$archivador" "%p" "$rutaArchive/%f"'
wal_keep_size = '256MB'
"@)
    Iniciar4D $primario 'origen-wal' | Out-Null
    Verificar4D $primario
    Activar-Marca4D
    if ((Consulta4D $primario "SELECT rolreplication AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolbypassrls) AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=r.oid) FROM pg_roles r WHERE rolname='legacy4d_rep'") -ne 't') {
        throw 'Identidad de replicacion excesiva'
    }
    $replArg="host=127.0.0.1 port=$($primario.puerto) user=legacy4d_rep passfile=$($filePass.Replace('\','/'))"
    $previa=$env:PGPASSWORD
    try {
        $env:PGPASSWORD=$claveRep
        Pg4D pg_basebackup @('-d',$replArg,'-w','-D',$respaldo,'-X','stream','--checkpoint=fast')
    } finally { $env:PGPASSWORD=$previa }
    Pg4D pg_verifybackup @($respaldo)
    Consulta4D $primario 'SELECT pg_switch_wal()' | Out-Null
    Clonar4D $respaldo $replica
    [IO.File]::WriteAllText((Join-Path $replica.dir 'standby.signal'),'')
    Configurar-Replica4D $true
    Iniciar4D $replica 'replica-inicial' | Out-Null
    Verificar4D $replica
    Modo-Sincrono4D $true
    $efectiva=Consulta4D $primario "SELECT current_setting('wal_level'),current_setting('synchronous_standby_names'),current_setting('synchronous_commit'),current_setting('fsync'),current_setting('archive_mode')"
    if ($efectiva -ne 'replica|FIRST 1 (legacy4d_replica)|on|on|on' -or (Consulta4D $replica 'SELECT pg_is_in_recovery()') -ne 't') {
        throw 'Garantia de replicacion mal configurada'
    }
    "Configuracion efectiva: $efectiva"
    Consulta4D $primario "BEGIN; SELECT legacy_4a.purgar_tramite('$($cohorte[0].tramite)'); ROLLBACK;" 'legacy_4a_ejecutor' $claveEjecutor | Out-Null
    if ((Estado-Lote4D $primario $cohorte[0]) -ne '1|0|0') { throw 'Rollback de control no verificado' }

    # A: fsync remoto aun mientras el WAL no se aplica.
    Consulta4D $replica 'SELECT pg_wal_replay_pause()' | Out-Null
    Esperar4D { (Consulta4D $replica 'SELECT pg_get_wal_replay_pause_state()') -eq 'paused' } 'Pausa WAL no efectiva'
    $cA=Iniciar-Purga4D 'A-sinc' $cohorte[0]
    Esperar-Commit4D $cA 'sinc'
    $refA=(Select-String -LiteralPath $cA.salida -Pattern '^PRECOMMIT=([0-9A-F]+/[0-9A-F]+)$').Matches[0].Groups[1].Value
    if ((Consulta4D $primario "SELECT count(*) FROM pg_stat_replication WHERE sync_state='sync' AND flush_lsn >= '$refA'::pg_lsn AND replay_lsn < '$refA'::pg_lsn") -ne '1' -or
        (Estado-Lote4D $replica $cohorte[0]) -ne '1|0|0') { throw 'No se verifico flush durable distinto de replay' }
    $medidas.flush_replay_bytes=Consulta4D $primario 'SELECT pg_wal_lsn_diff(flush_lsn,replay_lsn) FROM pg_stat_replication WHERE sync_state=''sync'''
    $medidas.lsn_durable_sinc=Consulta4D $primario 'SELECT flush_lsn FROM pg_stat_replication WHERE sync_state=''sync'''
    Consulta4D $replica 'SELECT pg_wal_replay_resume()' | Out-Null
    Esperar4D { (Estado-Lote4D $replica $cohorte[0]) -eq '0|1|1' } 'A no se aplico'
    $eventos=@(Eventos-Outbox4C $bin $primario.puerto $Base $clavePublicador)
    Publicar-Evento4C $bin $primario.puerto $Base $clavePublicador $registro $flujo $macRecibo $eventos[0] | Out-Null

    # B: confirmar con la replica desconectada debe esperar su regreso.
    Detener4D $replica
    $cB=Iniciar-Purga4D 'B-espera' $cohorte[1]
    Esperar-SyncRep4D $cB
    Start-Sleep -Milliseconds 500
    if (Aceptado4D $cB) { throw 'Acuse prematuro sin replica' }
    Iniciar4D $replica 'replica-reconexion' | Out-Null
    Verificar4D $replica
    Esperar-Replica4D 'sync'
    Esperar-Commit4D $cB 'sinc_reconexion'
    Esperar4D { (Estado-Lote4D $replica $cohorte[1]) -eq '0|1|1' } 'B no se aplico'
    $eventoB=@(Eventos-Outbox4C $bin $primario.puerto $Base $clavePublicador | Where-Object clave_ejecucion -eq $cohorte[1].clave)[0]
    Publicar-Recibo4B $registro $flujo $macRecibo $eventoB | Out-Null
    $anclaParcial=Sellar-Registro4B $registro $flujo $macRecibo $sellos $macSello 1 @($cohorte[0].clave,$cohorte[1].clave)
    $escrituraInterrumpida=Join-Path $registro '.recibo-en-curso.tmp'

    # Reinicio de los dos nodos, conservando la regla sincrona.
    Detener4D $replica
    Detener4D $primario
    Iniciar4D $primario 'origen-reinicio' | Out-Null
    Verificar4D $primario
    Iniciar4D $replica 'replica-reinicio' | Out-Null
    Verificar4D $replica
    Esperar-Replica4D 'sync'
    Activar-Marca4D
    foreach ($item in $cohorte[0..1]) {
        Esperar4D { (Estado-Lote4D $replica $item) -eq '0|1|1' } 'Commit reconocido ausente tras reinicio'
    }

    # C: fase asincrona intencional y separada. Probar el secundario sin conexion.
    Modo-Sincrono4D $false
    Detener4D $replica
    $cC=Iniciar-Purga4D 'C-asincrona' $cohorte[2]
    Esperar-Commit4D $cC 'asincrona'
    [IO.File]::WriteAllText($escrituraInterrumpida,'ESCRITURA_PARCIAL_SINTETICA')
    if ((Leer-Registro4B $registro $flujo $macRecibo).Count -ne 2) { throw 'Una escritura parcial se conto como recibo' }
    Configurar-Replica4D $false
    Iniciar4D $replica 'replica-atrasada' | Out-Null
    Verificar4D $replica
    if ((Estado-Lote4D $primario $cohorte[2]) -ne '0|1|1' -or (Estado-Lote4D $replica $cohorte[2]) -ne '1|0|0') {
        throw 'No se reprodujo la confirmacion que falta en el secundario asincrono'
    }
    Detener4D $replica
    Configurar-Replica4D $true
    Iniciar4D $replica 'replica-reincorporada' | Out-Null
    Verificar4D $replica
    Esperar-Replica4D 'async'
    Esperar4D { (Estado-Lote4D $replica $cohorte[2]) -eq '0|1|1' } 'El secundario no recupero C'
    Modo-Sincrono4D $true

    # D: para interrumpir una confirmacion en espera de forma determinista,
    # esta transaccion usa remote_apply. La regla global sigue siendo on.
    Consulta4D $replica 'SELECT pg_wal_replay_pause()' | Out-Null
    Esperar4D { (Consulta4D $replica 'SELECT pg_get_wal_replay_pause_state()') -eq 'paused' } 'Pausa D no efectiva'
    $cD=Iniciar-Purga4D 'D-sin-respuesta' $cohorte[3] 'remote_apply'
    Esperar-SyncRep4D $cD
    $finD=Consulta4D $primario 'SELECT pg_current_wal_flush_lsn()'
    Esperar4D { (Consulta4D $primario "SELECT count(*) FROM pg_stat_replication WHERE sync_state='sync' AND flush_lsn >= '$finD'::pg_lsn") -eq '1' } 'D no alcanzo flush remoto'
    $medidas.lsn_durable_sin_respuesta=$finD
    Detener4D $replica
    Esperar-SyncRep4D $cD

    # Punto de restauracion despues del WAL de D, aun sin respuesta al cliente.
    $punto=Consulta4D $primario "SET synchronous_commit=local; SELECT pg_create_restore_point('legacy_4d_cobertura')"
    $segmento=Consulta4D $primario "SELECT pg_walfile_name('$punto'::pg_lsn)"
    if ($segmento -cnotmatch '^[0-9A-F]{24}$') { throw 'Segmento WAL invalido' }
    $medidas.archivo_preexistente=Test-Path -LiteralPath (Join-Path $archivo $segmento)
    $cronometro=[Diagnostics.Stopwatch]::StartNew()
    Consulta4D $primario 'SET synchronous_commit=local; SELECT pg_switch_wal()' | Out-Null
    Esperar4D { Test-Path -LiteralPath (Join-Path $archivo $segmento) -PathType Leaf } 'WAL de cobertura ausente' 45
    $medidas.archivado_tras_switch_ms=$cronometro.ElapsedMilliseconds
    $verificado=(Get-FileHash -LiteralPath (Join-Path $archivo $segmento)).Hash
    $walOrigen=[IO.File]::Open((Join-Path (Join-Path $primario.dir 'pg_wal') $segmento),
        [IO.FileMode]::Open,[IO.FileAccess]::Read,([IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete))
    try { $hashOrigen=(Get-FileHash -InputStream $walOrigen).Hash } finally { $walOrigen.Dispose() }
    if ($verificado -cne $hashOrigen) { throw 'WAL archivado difiere de origen' }
    $anclaWal=Join-Path $custodia 'wal-control.json'
    Nuevo-Objeto4B $anclaWal ([ordered]@{lsn=$punto;segmento=$segmento;sha256=$verificado} | ConvertTo-Json -Compress)
    $medidas.lsn_objetivo_pitr=$punto
    $medidas.timeline_origen=$segmento.Substring(0,8)
    if ((Volcado-Judicial4D $primario) -cne $judicial) { throw 'El origen cambio tablas o secuencias judiciales' }
    Detener4D $primario 'immediate'
    if (!$cD.proceso.WaitForExit(12000) -or $cD.proceso.ExitCode -eq 0 -or (Aceptado4D $cD)) {
        throw 'Se obtuvo respuesta exitosa para una confirmacion interrumpida'
    }
    
    # El nodo viejo queda detenido a partir de este punto.
    $cronometro.Restart()
    Configurar-Replica4D $false
    Iniciar4D $replica 'replica-antes-de-promover' | Out-Null
    Verificar4D $replica
    if (Identificado4D $primario) { throw 'Primario viejo aun accesible' }
    Pg4D pg_ctl @('-D',$replica.dir,'-w','promote')
    Esperar4D { (Consulta4D $replica 'SELECT pg_is_in_recovery()') -eq 'f' } 'Replica no promovida'
    $medidas.promocion_ms=$cronometro.ElapsedMilliseconds
    $medidas.timeline_promovida=(Consulta4D $replica 'SELECT pg_walfile_name(pg_current_wal_lsn())').Substring(0,8)
    if ($medidas.timeline_promovida -eq $medidas.timeline_origen -or (Estado-Lote4D $replica $cohorte[3]) -ne '0|1|1') {
        throw 'La promocion no recupero D o no bifurco timeline'
    }
    if ((Volcado-Judicial4D $replica) -cne $judicial) { throw 'Cambios judiciales en replica promovida' }
    Detener4D $replica

    # Se utiliza el arnes separado de PITR y conciliacion.
    . ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_recuperacion.ps1')))
} finally {
    foreach ($nodo in @($pitr,$incompleto,$replica,$primario)) { Detener4D $nodo }
    if ($filePass -and (Test-Path -LiteralPath $filePass)) { Remove-Item -LiteralPath $filePass -Force }
}
