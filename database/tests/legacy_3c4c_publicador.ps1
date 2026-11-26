# Publicador manual de laboratorio. Solo toca el acuse del outbox.
function Consultar-Outbox4C([string]$Binarios,[int]$Puerto,[string]$BaseLab,[string]$Secreto,[string]$Sql) {
    $previa=$env:PGPASSWORD
    try {
        $env:PGPASSWORD=$Secreto
        $salida=& (Join-Path $Binarios 'psql.exe') -h 127.0.0.1 -p $Puerto -U legacy_4c_publicador -w -d $BaseLab -XAt -v ON_ERROR_STOP=1 -c $Sql
        if ($LASTEXITCODE -ne 0) { throw 'OUTBOX_CONSULTA_FALLIDA' }
        return $salida
    } finally { $env:PGPASSWORD=$previa }
}
function Eventos-Outbox4C([string]$Binarios,[int]$Puerto,[string]$BaseLab,[string]$Secreto) {
    $consulta = 'SELECT row_to_json(o) FROM legacy_4c.outbox o ORDER BY lote_ref'
    foreach ($linea in @(Consultar-Outbox4C $Binarios $Puerto $BaseLab $Secreto $consulta)) {
        $linea | ConvertFrom-Json
    }
}

function Confirmar-Recibo4C([string]$Binarios,[int]$Puerto,[string]$BaseLab,[string]$Secreto,
        [string]$Ruta,[string]$Flujo,[string]$Clave,$Evento,[switch]$Conciliacion) {
    $normal = Datos-Recibo4B $Evento
    $enRegistro = @((Leer-Registro4B $Ruta $Flujo $Clave) | Where-Object {
        $_.recibo.clave_ejecucion -ceq $normal.clave_ejecucion })
    if ($enRegistro.Count -ne 1) { throw 'ACUSE_EXTERNO_NO_CONFIRMADO' }
    foreach ($campo in $normal.Keys) {
        if ($Conciliacion -and $campo -ceq 'confirmada_en') { continue }
        if ($normal[$campo] -cne $enRegistro[0].recibo[$campo]) { throw 'ACUSE_EXTERNO_NO_COINCIDE' }
    }
    [string]$reciboHash = $enRegistro[0].hash
    if ($reciboHash -cnotmatch '^[0-9a-f]{64}$') { throw 'ACUSE_EXTERNO_INVALIDO' }
    $eventoId = ([guid]::Parse($Evento.evento_id)).ToString()
    Consultar-Outbox4C $Binarios $Puerto $BaseLab $Secreto "UPDATE legacy_4c.outbox SET recibo_hash='$reciboHash' WHERE evento_id='$eventoId' AND recibo_hash IS NULL" | Out-Null
    $registrado = Consultar-Outbox4C $Binarios $Puerto $BaseLab $Secreto "SELECT recibo_hash FROM legacy_4c.outbox WHERE evento_id='$eventoId'"
    if ($registrado -cne $reciboHash) { throw 'ACUSE_LOCAL_NO_COINCIDE' }
    return $reciboHash
}

function Publicar-Evento4C([string]$Binarios,[int]$Puerto,[string]$BaseLab,[string]$Secreto,
        [string]$Ruta,[string]$Flujo,[string]$Clave,$Evento,[switch]$CorteAntesDelAcuse) {
    if ($Evento.tipo -cne 'DISPOSICION_CONFIRMADA' -or $Evento.version -ne 1) { throw 'EVENTO_TIPO_O_VERSION_INVALIDA' }
    $hash = Publicar-Recibo4B $Ruta $Flujo $Clave $Evento
    if ($CorteAntesDelAcuse) { throw 'OUTBOX_CORTE_ANTES_DEL_ACUSE_SIMULADO' }
    $confirmado = Confirmar-Recibo4C $Binarios $Puerto $BaseLab $Secreto $Ruta $Flujo $Clave $Evento
    if ($confirmado -cne $hash) { throw 'RECIBO_Y_ACUSE_DIFIEREN' }
    return $confirmado
}
