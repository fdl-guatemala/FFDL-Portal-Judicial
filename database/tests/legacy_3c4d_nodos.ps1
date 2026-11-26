# Controles compartidos para procesos desechables. Usar con el contexto del arnes 3C.4D.
function Pg4D([string]$exe,[string[]]$argumentos) {
    & (Join-Path $bin "$exe.exe") @argumentos
    if ($LASTEXITCODE -ne 0) { throw "$exe fallo: $LASTEXITCODE" }
}
function Nuevo-Nodo4D([string]$nombre) {
    $listener=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
    $listener.Start()
    try { $puerto=$listener.LocalEndpoint.Port } finally { $listener.Stop() }
    if ($puerto -lt 1024 -or $puerto -in @(5432,5433)) { throw 'Puerto fuera del laboratorio' }
    return [pscustomobject]@{nombre=$nombre; puerto=$puerto; dir=(Join-Path $raiz $nombre)}
}
function Conexion4D($nodo,[string]$usuario) { @('-h','127.0.0.1','-p',"$($nodo.puerto)",'-U',$usuario,'-w') }
function Consulta4D($nodo,[string]$sql,[string]$usuario='legacy_fixture',[string]$secreto=$claveAdmin,[string]$db=$Base) {
    $previa=$env:PGPASSWORD
    try {
        $env:PGPASSWORD=$secreto
        Pg4D psql ((Conexion4D $nodo $usuario)+@('-d',$db,'-XqAt','-v','ON_ERROR_STOP=1','-c',$sql))
    } finally { $env:PGPASSWORD=$previa }
}
function Identificado4D($nodo) {
    $archivo=Join-Path $nodo.dir 'postmaster.pid'
    if (!(Test-Path -LiteralPath $archivo)) { return $false }
    $meta=Get-Content -LiteralPath $archivo
    if ($meta.Count -lt 4) { return $false }
    $proceso=Get-Process -Id ([int]$meta[0]) -ErrorAction SilentlyContinue
    return ($meta[1].Replace('/','\') -ceq $nodo.dir -and $meta[3] -eq "$($nodo.puerto)" -and
        $proceso -and $proceso.Path -ieq (Join-Path $bin 'postgres.exe') -and
        (netstat -ano -p TCP | Select-String ("127\.0\.0\.1:" + $nodo.puerto + '\s+\S+\s+LISTENING\s+' + $meta[0] + '\s*$')))
}
function Esperar4D([scriptblock]$condicion,[string]$mensaje,[int]$segundos=22) {
    $limite=[DateTime]::UtcNow.AddSeconds($segundos)
    do {
        if (& $condicion) { return }
        Start-Sleep -Milliseconds 175
    } while ([DateTime]::UtcNow -lt $limite)
    throw $mensaje
}
function Iniciar4D($nodo,[string]$etapa) {
    if ((Split-Path -Parent $nodo.dir) -cne $raiz -or (Test-Path -LiteralPath (Join-Path $nodo.dir 'postmaster.pid'))) {
        throw 'Inicio sobre nodo no autorizado'
    }
    $log=Join-Path $raiz "$etapa.log"
    $previa=$env:PGPASSWORD
    try {
        # El receptor WAL usa su passfile, sin una credencial heredada del arnés.
        $env:PGPASSWORD=$null
        Start-Process -WindowStyle Hidden -PassThru -FilePath (Join-Path $bin 'pg_ctl.exe') -ArgumentList ("-D `"$($nodo.dir)`" -l `"$log`" -o `"-h 127.0.0.1 -p $($nodo.puerto)`" -w start") -RedirectStandardOutput (Join-Path $raiz "$etapa.out") -RedirectStandardError (Join-Path $raiz "$etapa.err")
    } finally { $env:PGPASSWORD=$previa }
}
function Verificar4D($nodo,[string]$db=$Base) {
    Esperar4D {
        if (!(Identificado4D $nodo)) { return $false }
        & (Join-Path $bin 'pg_isready.exe') -q -h 127.0.0.1 -p $nodo.puerto -d $db -U legacy_fixture
        return ($LASTEXITCODE -eq 0)
    } "Nodo sin identidad verificada: $($nodo.nombre)"
    $estado=Consulta4D $nodo "SELECT current_database(),current_setting('server_version'),inet_server_port(),current_setting('data_directory'),session_user" 'legacy_fixture' $claveAdmin $db
    if ($estado -notlike "$db|17.*|$($nodo.puerto)|*|legacy_fixture" -or
        !$estado.Replace('/','\').EndsWith("|$($nodo.dir)|legacy_fixture")) { throw 'Conexion fuera del laboratorio' }
    "Verificado $($nodo.nombre): $estado"
}
function Detener4D($nodo,[string]$modo='fast') {
    $archivo=Join-Path $nodo.dir 'postmaster.pid'
    if (!(Test-Path -LiteralPath $archivo)) { return }
    if (!(Identificado4D $nodo)) { throw "Proceso no verificado al detener $($nodo.nombre)" }
    Pg4D pg_ctl @('-D',$nodo.dir,'-m',$modo,'-w','stop')
    if (Test-Path -LiteralPath $archivo) { throw 'Nodo aun activo' }
}
function Clonar4D([string]$respaldo,$destino) {
    if ((Split-Path -Parent $respaldo) -cne $raiz -or (Split-Path -Parent $destino.dir) -cne $raiz -or
        (Test-Path -LiteralPath $destino.dir) -or !(Test-Path -LiteralPath (Join-Path $respaldo 'backup_manifest'))) {
        throw 'Clon no autorizado'
    }
    Copy-Item -LiteralPath $respaldo -Destination $destino.dir -Recurse
}
function Ejecutar-Script4D($nodo,[string]$ruta,[string[]]$otros=@()) {
    $previa=$env:PGPASSWORD
    try {
        $env:PGPASSWORD=$claveAdmin
        Pg4D psql ((Conexion4D $nodo 'legacy_fixture')+@('-d',$Base,'-Xq','-v','ON_ERROR_STOP=1','-f',$ruta)+$otros)
    } finally { $env:PGPASSWORD=$previa }
}
function Volcado-Judicial4D($nodo) {
    $previa=$env:PGPASSWORD
    try {
        $env:PGPASSWORD=$claveAdmin
        (Pg4D pg_dump ((Conexion4D $nodo 'legacy_fixture')+@('-d',$Base,'--exclude-schema=legacy_test',
            '--exclude-schema=legacy_4a','--exclude-schema=legacy_4c','--exclude-table=public.legacy_*')) |
            Where-Object { $_ -notmatch '^\\(un)?restrict\b' -and $_ -notmatch '^\s*$' }) -join "`n"
    } finally { $env:PGPASSWORD=$previa }
}
function Nueva-Clave4D {
    $bytes=New-Object byte[] 32
    $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes); [Convert]::ToBase64String($bytes) } finally { $rng.Dispose() }
}
