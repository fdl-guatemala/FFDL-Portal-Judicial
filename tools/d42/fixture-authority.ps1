param(
    [Parameter(Mandatory)][string]$Authority,
    [Parameter(Mandatory)][string]$Receipts,
    [Parameter(Mandatory)][int]$Generation
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../../database/tests/legacy_3c4b_registro.ps1')
$receiptDir = Join-Path $Authority 'receipts'
$controls = Join-Path $Authority 'controls'
[IO.Directory]::CreateDirectory($receiptDir) | Out-Null
[IO.Directory]::CreateDirectory($controls) | Out-Null
$rows = ConvertFrom-Json -InputObject ([IO.File]::ReadAllText($Receipts))
foreach ($row in @($rows)) {
    if ($row.ejecutor_tecnico -cne 'd42_fixture') { throw 'SOLO_RECIBOS_SINTETICOS' }
    Publicar-Recibo4B $receiptDir 'd42-synthetic' $env:D42_RECEIPT_KEY $row | Out-Null
}
$ids = @($rows | ForEach-Object { $_.clave_ejecucion })
$anchor = Sellar-Registro4B $receiptDir 'd42-synthetic' $env:D42_RECEIPT_KEY $controls $env:D42_CONTROL_KEY $Generation $ids
$record = [ordered]@{ flujo='d42-synthetic'; generacion=$anchor.generacion; referencia=$anchor.referencia }
[IO.File]::WriteAllText((Join-Path $Authority 'anchor.json'), ($record | ConvertTo-Json -Compress))
$anchor.referencia
