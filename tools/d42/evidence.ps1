param(
    [Parameter(Mandatory)][string]$Authority,
    [Parameter(Mandatory)][string]$DatabaseEvidence
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../../database/tests/legacy_3c4b_registro.ps1')
$anchor = [IO.File]::ReadAllText((Join-Path $Authority 'anchor.json')) | ConvertFrom-Json
if ($anchor.flujo -cne 'd42-synthetic' -or $env:D42_EXPECTED_CONTROL -cnotmatch '^[a-f0-9]{64}$' -or
    $anchor.referencia -cne $env:D42_EXPECTED_CONTROL) { throw 'CONTROL_VIGENTE_NO_ACREDITADO' }
$keys = @($env:D42_RECEIPT_KEY, $env:D42_CONTROL_KEY)
foreach ($key in $keys) {
    if ([Convert]::FromBase64String($key).Length -ne 32) { throw 'CLAVE_DE_AUTORIDAD_INVALIDA' }
}
if ($keys[0] -ceq $keys[1]) { throw 'CLAVES_DE_AUTORIDAD_NO_INDEPENDIENTES' }
$receipts = Verificar-Registro4B (Join-Path $Authority 'receipts') $anchor.flujo $keys[0] `
    (Join-Path $Authority 'controls') $keys[1] $anchor
$db = [IO.File]::ReadAllText($DatabaseEvidence) | ConvertFrom-Json
if ($db.h2b) { throw 'H2B_REQUIERE_CONCILIACION_Y_GENERACION_EXTERNA_AUTORIZADAS' }
$confirmed = @{}
foreach ($row in $db.receipts) {
    $data = Datos-Recibo4B $row
    $confirmed[$data.clave_ejecucion] = ($data | ConvertTo-Json -Compress)
}
foreach ($entry in $receipts) {
    $r = $entry.recibo
    if ($r.lote_ref -in $db.visible) { throw 'CONTENIDO_LEGACY_REINTRODUCIDO' }
    if ($confirmed[$r.clave_ejecucion] -cne ($r | ConvertTo-Json -Compress)) {
        throw 'EVIDENCIA_DE_PURGA_RESTAURADA_NO_COINCIDE'
    }
}
if ($confirmed.Count -ne $receipts.Count) { throw 'COBERTURA_DE_PURGAS_INSUFICIENTE' }
'COBERTURA_LEGACY_VERIFICADA'
