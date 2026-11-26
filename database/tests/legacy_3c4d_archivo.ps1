param([Parameter(Mandatory)][string]$Origen,[Parameter(Mandatory)][string]$Destino,[switch]$Restaurar)
$ErrorActionPreference='Stop'
$Destino=[IO.Path]::GetFullPath($Destino)
$Origen=[IO.Path]::GetFullPath($Origen)
$patronWal='^([A-F0-9]{24}(\.[A-F0-9]{8}\.backup)?|[A-F0-9]{8}\.history)$'
if ($Restaurar) {
    if ([IO.Path]::GetFileName($Origen) -cnotmatch $patronWal -or
        [IO.Path]::GetDirectoryName($Origen) -cnotmatch '\\backend\\target\\legacy3c4d-pg-[0-9a-f]{12}\\wal-(archivo|sin-cola)$' -or
        $Destino -cnotmatch '\\backend\\target\\legacy3c4d-pg-[0-9a-f]{12}\\pitr(-incompleto)?\\pg_wal\\RECOVERY(XLOG|HISTORY)$') { exit 2 }
    if (![IO.File]::Exists($Origen)) { exit 1 }
    [IO.File]::Copy($Origen,$Destino,$true)
    exit 0
}
$nombre=[IO.Path]::GetFileName($Destino)
$padre=[IO.Path]::GetDirectoryName($Destino)
if ($nombre -cnotmatch $patronWal -or
    $padre -cnotmatch '\\backend\\target\\legacy3c4d-pg-[0-9a-f]{12}\\wal-archivo$') { exit 2 }
function Abrir-Wal([string]$ruta) {
    [IO.File]::Open($ruta,[IO.FileMode]::Open,[IO.FileAccess]::Read,
        ([IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete))
}
if ([IO.File]::Exists($Destino)) {
    $lectura=Abrir-Wal $Origen
    try { $origenHash=(Get-FileHash -InputStream $lectura).Hash } finally { $lectura.Dispose() }
    if ($origenHash -cne (Get-FileHash -LiteralPath $Destino).Hash) { exit 3 }
    exit 0
}
$tmp="$Destino.$([guid]::NewGuid().ToString('N')).tmp"
try {
    $entrada=Abrir-Wal $Origen
    try {
        $salida=[IO.File]::Open($tmp,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::None)
        try { $entrada.CopyTo($salida); $salida.Flush($true) } finally { $salida.Dispose() }
    } finally { $entrada.Dispose() }
    [IO.File]::Move($tmp,$Destino)
} finally {
    if ([IO.File]::Exists($tmp)) { [IO.File]::Delete($tmp) }
}
