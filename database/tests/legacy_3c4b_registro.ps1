# Utilidades de laboratorio. Los miembros de recibos se normalizan en orden fijo.
function Huella-4B([string]$Texto) {
    $algoritmo = [Security.Cryptography.SHA256]::Create()
    try { ([BitConverter]::ToString($algoritmo.ComputeHash([Text.Encoding]::UTF8.GetBytes($Texto)))).Replace('-','').ToLowerInvariant() }
    finally { $algoritmo.Dispose() }
}

function Mac-4B([string]$Clave,[string]$Dominio,[string]$Texto) {
    $algoritmo = [Security.Cryptography.HMACSHA256]::new([Convert]::FromBase64String($Clave))
    try { ([BitConverter]::ToString($algoritmo.ComputeHash([Text.Encoding]::UTF8.GetBytes("$Dominio|$Texto")))).Replace('-','').ToLowerInvariant() }
    finally { $algoritmo.Dispose() }
}

function Nuevo-Objeto4B([string]$Ruta,[string]$Texto) {
    $temporal = "$Ruta.$([guid]::NewGuid().ToString('N')).tmp"
    try {
        $bytes = [Text.Encoding]::UTF8.GetBytes($Texto)
        $archivo = [IO.File]::Open($temporal,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::None)
        try { $archivo.Write($bytes,0,$bytes.Length); $archivo.Flush($true) } finally { $archivo.Dispose() }
        # Move sin sobrescritura. Un lector solo ve objetos completos.
        [IO.File]::Move($temporal,$Ruta)
    } finally {
        if ([IO.File]::Exists($temporal)) { [IO.File]::Delete($temporal) }
    }
}

function Datos-Recibo4B($Recibo) {
    $datos = [ordered]@{}
    foreach ($campo in 'lote_ref','disposicion_ref','clave_ejecucion') {
        $datos[$campo] = ([guid]::Parse($Recibo.$campo)).ToString()
    }
    $datos.confirmada_en = ([DateTimeOffset]::Parse($Recibo.confirmada_en,[Globalization.CultureInfo]::InvariantCulture)).
        ToUniversalTime().ToString('o',[Globalization.CultureInfo]::InvariantCulture)
    if ($Recibo.version_politica -cnotmatch '^[A-Z][A-Z0-9_]{0,39}$' -or $Recibo.resultado -cne 'CONFIRMADA') {
        throw 'RECIBO_INVALIDO'
    }
    $datos.version_politica = [string]$Recibo.version_politica
    $datos.resultado = [string]$Recibo.resultado
    foreach ($campo in 'lotes_eliminados','analisis_eliminados','operaciones_eliminadas','incidencias_eliminadas',
            'revisiones_eliminadas','eventos_preparacion_eliminados') {
        if ($null -eq $Recibo.$campo -or ([string]$Recibo.$campo) -notmatch '^\d+$') { throw 'CONTEO_INVALIDO' }
        $datos[$campo] = [long]$Recibo.$campo
    }
    if ($datos.lotes_eliminados -ne 1) { throw 'CONTEO_INVALIDO' }
    return $datos
}

function Leer-Registro4B([string]$Ruta,[string]$Flujo,[string]$ClaveRecibos) {
    if (!(Test-Path -LiteralPath $Ruta -PathType Container)) { throw 'REGISTRO_NO_DISPONIBLE' }
    $objetos = @(Get-ChildItem -LiteralPath $Ruta -File -Filter '*.rec' | Sort-Object Name)
    $recibos = [Collections.Generic.List[object]]::new()
    $unicos = @{}
    $disposiciones = @{}
    $lotes = @{}
    $anterior = '0' * 64
    foreach ($objeto in $objetos) {
        $numero = $recibos.Count + 1
        if ($objeto.Name -cne ('{0:D8}.rec' -f $numero)) { throw 'SECUENCIA_INCOMPLETA' }
        $sobre = [IO.File]::ReadAllText($objeto.FullName) | ConvertFrom-Json
        if ((Huella-4B $sobre.cuerpo) -cne $sobre.hash -or
            (Mac-4B $ClaveRecibos 'recibo-v1' $sobre.cuerpo) -cne $sobre.mac) { throw 'RECIBO_NO_AUTENTICO' }
        $cuerpo = $sobre.cuerpo | ConvertFrom-Json
        if ($cuerpo.flujo -cne $Flujo -or $cuerpo.numero -ne $numero -or $cuerpo.anterior -cne $anterior) {
            throw 'CADENA_INCONSISTENTE'
        }
        $normal = Datos-Recibo4B $cuerpo.recibo
        $canonico = [ordered]@{ flujo=$Flujo; numero=$numero; anterior=$anterior; recibo=$normal } | ConvertTo-Json -Compress -Depth 5
        if ($canonico -cne $sobre.cuerpo) { throw 'RECIBO_NO_CANONICO' }
        if ($unicos.ContainsKey($normal.clave_ejecucion) -or $disposiciones.ContainsKey($normal.disposicion_ref) -or
            $lotes.ContainsKey($normal.lote_ref)) { throw 'RECIBO_DUPLICADO' }
        $unicos[$normal.clave_ejecucion]=$true
        $disposiciones[$normal.disposicion_ref]=$true
        $lotes[$normal.lote_ref]=$true
        $recibos.Add([pscustomobject]@{ recibo=$normal; hash=$sobre.hash })
        $anterior = $sobre.hash
    }
    return ,($recibos.ToArray())
}

function Publicar-Recibo4B([string]$Ruta,[string]$Flujo,[string]$ClaveRecibos,$Recibo) {
    if (!(Test-Path -LiteralPath $Ruta -PathType Container)) { throw 'REGISTRO_NO_DISPONIBLE' }
    $bloqueo = $null
    $fin = [DateTime]::UtcNow.AddSeconds(10)
    do {
        try { $bloqueo = [IO.File]::Open((Join-Path $Ruta '.publicador'),[IO.FileMode]::OpenOrCreate,[IO.FileAccess]::ReadWrite,[IO.FileShare]::None) }
        catch [IO.IOException] { Start-Sleep -Milliseconds 40 }
    } until ($bloqueo -or [DateTime]::UtcNow -ge $fin)
    if (!$bloqueo) { throw 'PUBLICADOR_OCUPADO' }
    try {
        $normal = Datos-Recibo4B $Recibo
        $entradas = Leer-Registro4B $Ruta $Flujo $ClaveRecibos
        foreach ($previa in $entradas) {
            if ($previa.recibo.clave_ejecucion -ceq $normal.clave_ejecucion) {
                if (($previa.recibo | ConvertTo-Json -Compress) -cne ($normal | ConvertTo-Json -Compress)) {
                    throw 'REINTENTO_CONFLICTIVO'
                }
                return $previa.hash
            }
            if ($previa.recibo.disposicion_ref -ceq $normal.disposicion_ref -or $previa.recibo.lote_ref -ceq $normal.lote_ref) {
                throw 'RECIBO_DUPLICADO'
            }
        }
        $numero = $entradas.Count + 1
        $anterior = if ($entradas.Count) { $entradas[-1].hash } else { '0' * 64 }
        $cuerpo = [ordered]@{ flujo=$Flujo; numero=$numero; anterior=$anterior; recibo=$normal } | ConvertTo-Json -Compress -Depth 5
        $hash = Huella-4B $cuerpo
        $sobre = [ordered]@{ cuerpo=$cuerpo; hash=$hash; mac=(Mac-4B $ClaveRecibos 'recibo-v1' $cuerpo) } | ConvertTo-Json -Compress
        Nuevo-Objeto4B (Join-Path $Ruta ('{0:D8}.rec' -f $numero)) $sobre
        return $hash
    } finally { $bloqueo.Dispose() }
}

function Sellar-Registro4B([string]$Ruta,[string]$Flujo,[string]$ClaveRecibos,[string]$RutaControles,
        [string]$ClaveControl,[int]$Generacion,[string[]]$Confirmadas) {
    $entradas = Leer-Registro4B $Ruta $Flujo $ClaveRecibos
    $publicadas = @($entradas | ForEach-Object { $_.recibo.clave_ejecucion } | Sort-Object)
    $esperadas = @($Confirmadas | Sort-Object -Unique)
    if (!$entradas.Count -or $Confirmadas.Count -ne $esperadas.Count -or
        ($publicadas -join '|') -cne ($esperadas -join '|')) { throw 'PUBLICACIONES_PENDIENTES' }
    $cuerpo = [ordered]@{ flujo=$Flujo; generacion=$Generacion; cantidad=$entradas.Count
        ultimo=$entradas[-1].hash; cobertura=(Huella-4B ($esperadas -join '|')) } | ConvertTo-Json -Compress
    $sobre = [ordered]@{ cuerpo=$cuerpo; mac=(Mac-4B $ClaveControl 'control-v1' $cuerpo) } | ConvertTo-Json -Compress
    Nuevo-Objeto4B (Join-Path $RutaControles ('{0:D8}.chk' -f $Generacion)) $sobre
    # El operador de recuperacion conserva esta referencia fuera del registro y de PostgreSQL.
    return [pscustomobject]@{ generacion=$Generacion; referencia=(Huella-4B $sobre) }
}

function Verificar-Registro4B([string]$Ruta,[string]$Flujo,[string]$ClaveRecibos,[string]$RutaControles,
        [string]$ClaveControl,$ControlEsperado) {
    if ($null -eq $ControlEsperado -or $ControlEsperado.generacion -lt 1) { throw 'CONTROL_ESPERADO_AUSENTE' }
    $archivoControl = Join-Path $RutaControles ('{0:D8}.chk' -f $ControlEsperado.generacion)
    if (!(Test-Path -LiteralPath $archivoControl -PathType Leaf)) { throw 'CONTROL_NO_DISPONIBLE' }
    $texto = [IO.File]::ReadAllText($archivoControl)
    $sobre = $texto | ConvertFrom-Json
    if ((Mac-4B $ClaveControl 'control-v1' $sobre.cuerpo) -cne $sobre.mac -or
        (Huella-4B $texto) -cne $ControlEsperado.referencia) { throw 'CONTROL_NO_AUTENTICO' }
    $control = $sobre.cuerpo | ConvertFrom-Json
    if ($control.generacion -ne $ControlEsperado.generacion -or $control.flujo -cne $Flujo) { throw 'CONTROL_NO_COINCIDE' }
    $entradas = Leer-Registro4B $Ruta $Flujo $ClaveRecibos
    $claves = @($entradas | ForEach-Object { $_.recibo.clave_ejecucion } | Sort-Object)
    if ($entradas.Count -ne $control.cantidad -or $entradas.Count -eq 0 -or
        $entradas[-1].hash -cne $control.ultimo -or (Huella-4B ($claves -join '|')) -cne $control.cobertura) {
        throw 'COBERTURA_INCOMPLETA'
    }
    return ,$entradas
}
