param(
    [Parameter(Mandatory=$true)][string]$ExcelPath,
    [Parameter(Mandatory=$true)][string]$BaselineDirectory,
    [Parameter(Mandatory=$true)][string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
# Analisis offline de la evidencia H2A: no ejecuta importadores ni se conecta a una base.
$manifest = @(Import-Csv -LiteralPath (Join-Path $BaselineDirectory 'manifiesto.csv'))
if ($manifest.Count -ne 1 -or $manifest[0].mode -ne 'DRY_RUN') { throw 'Manifiesto incompatible' }
$beforeHash = (Get-FileHash -LiteralPath $ExcelPath -Algorithm SHA256).Hash.ToLowerInvariant()
if ($beforeHash -ne $manifest[0].snapshot) { throw 'El original no corresponde al snapshot H2A' }
$baselinePath = Join-Path $BaselineDirectory 'previsualizacion.csv'
$baselineHash = (Get-FileHash -LiteralPath $baselinePath -Algorithm SHA256).Hash.ToLowerInvariant()
$rows = @(Import-Csv -LiteralPath $baselinePath)
if (@($rows | Where-Object { $_.snapshot -ne $beforeHash -or $_.batch_id -ne $manifest[0].batch_id }).Count) {
    throw 'Evidencia de lotes diferentes'
}
$cases = @($rows | Where-Object kind -eq 'CASO')
$fields = @($rows | Where-Object kind -eq 'FIELD')
$dates = @($fields | Where-Object target -eq 'casos.fecha_traslado_juridico')
if ($cases.Count -ne 41 -or $dates.Count -ne 41 -or @($cases.source_id | Select-Object -Unique).Count -ne 41) {
    throw 'La evidencia no corresponde a la conciliacion original esperada'
}
$result = @(foreach ($case in $cases) {
    $date = @($dates | Where-Object source_id -eq $case.source_id)
    if ($date.Count -ne 1) { throw 'Fecha de origen ambigua en el reporte' }
    $missing = $date[0].state -eq 'REVIEW' -and $date[0].cause -eq 'REQUIRED_VALUE_MISSING'
    $otherFields = @($fields | Where-Object { $_.source_id -eq $case.source_id -and $_.target -ne 'casos.fecha_traslado_juridico' })
    # REQUIRED_VALUE_MISSING es una causa compartida: no retirarla si faltan otros campos.
    $remaining = @($case.cause -split '\|' | Where-Object {
        -not ($missing -and $_ -eq 'REQUIRED_VALUE_MISSING' -and
            @($otherFields | Where-Object cause -eq 'REQUIRED_VALUE_MISSING').Count -eq 0)
    })
    [pscustomobject]@{
        snapshot = $beforeHash
        sheet = $case.sheet
        row = $case.row
        source_id = $case.source_id
        date_state_before = $date[0].state
        date_state_proposed = $(if ($missing) { 'ABSENT_NULL_ALLOWED' } else { $date[0].state })
        valid_date_digest = $date[0].value_digest
        state_before = $case.state
        # La ausencia era REVIEW, nunca BLOCKED. Todas estas filas tienen otras causas.
        state_proposed = $(if ($missing -and $case.state -eq 'REVIEW' -and $remaining.Count -eq 0) { 'READY' } else { $case.state })
        remaining_causes = ($remaining -join '|')
        other_blocked_fields = @($otherFields | Where-Object state -eq 'BLOCKED').Count
        other_review_fields = @($otherFields | Where-Object state -eq 'REVIEW').Count
    }
})
$affected = @($result | Where-Object date_state_proposed -eq 'ABSENT_NULL_ALLOWED')
$summary = [ordered]@{
    scenario = 'H2A.1_REQUIREMENTS_ONLY_NOT_APPLIED'
    mode = 'DRY_RUN'
    snapshot = $beforeHash
    baseline_csv_sha256 = $baselineHash
    cases = $result.Count
    valid_dates_preserved = @($dates | Where-Object state -eq 'VALID').Count
    missing_dates_allowed = $affected.Count
    affected_still_blocked = @($affected | Where-Object state_proposed -eq 'BLOCKED').Count
    affected_still_review = @($affected | Where-Object state_proposed -eq 'REVIEW').Count
    blocked_before = @($result | Where-Object state_before -eq 'BLOCKED').Count
    blocked_proposed = @($result | Where-Object state_proposed -eq 'BLOCKED').Count
    review_before = @($result | Where-Object state_before -eq 'REVIEW').Count
    review_proposed = @($result | Where-Object state_proposed -eq 'REVIEW').Count
    newly_ready = @($result | Where-Object { $_.state_proposed -eq 'READY' -and $_.state_before -ne 'READY' }).Count
    database_writes = 0
    original_unchanged = ((Get-FileHash -LiteralPath $ExcelPath -Algorithm SHA256).Hash.ToLowerInvariant() -eq $beforeHash)
}
# Comprobaciones de consistencia de este escenario; no son pruebas del backend modificado.
if ($summary.valid_dates_preserved -ne 8 -or $summary.missing_dates_allowed -ne 33 -or
    $summary.affected_still_blocked -ne 30 -or $summary.affected_still_review -ne 3 -or
    $summary.blocked_proposed -ne 35 -or $summary.review_proposed -ne 6 -or
    $summary.newly_ready -ne 0 -or -not $summary.original_unchanged) { throw 'Resultado inesperado: revisar evidencia' }
if ($summary.baseline_csv_sha256 -ne (Get-FileHash -LiteralPath $baselinePath -Algorithm SHA256).Hash.ToLowerInvariant()) {
    throw 'La evidencia cambio durante la simulacion'
}
if (Test-Path -LiteralPath $OutputDirectory) { throw 'Utilice una carpeta nueva de salida' }
New-Item -ItemType Directory -Path $OutputDirectory | Out-Null
$result | Export-Csv -LiteralPath (Join-Path $OutputDirectory 'conciliacion-fecha-opcional.csv') -NoTypeInformation -Encoding UTF8
$summary | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $OutputDirectory 'resumen.json') -Encoding UTF8
$summary | ConvertTo-Json
