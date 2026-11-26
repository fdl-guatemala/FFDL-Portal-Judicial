param(
    [Parameter(Mandatory=$true)][string]$PreviousDirectory,
    [Parameter(Mandatory=$true)][string]$CurrentDirectory,
    [Parameter(Mandatory=$true)][string]$OutputCsv
)
$ErrorActionPreference='Stop'
if(Test-Path -LiteralPath $OutputCsv){throw 'La salida ya existe'}
$oldManifest=@(Import-Csv -LiteralPath (Join-Path $PreviousDirectory 'manifiesto.csv'))
$newManifest=@(Import-Csv -LiteralPath (Join-Path $CurrentDirectory 'manifiesto.csv'))
if($oldManifest.Count -ne 1 -or $newManifest.Count -ne 1 -or $oldManifest[0].snapshot -ne $newManifest[0].snapshot -or
    $oldManifest[0].mode -ne 'DRY_RUN' -or $newManifest[0].mode -ne 'DRY_RUN'){throw 'Planes no comparables'}
$old=@(Import-Csv -LiteralPath (Join-Path $PreviousDirectory 'previsualizacion.csv') | Where-Object kind -eq 'CASO')
$current=@(Import-Csv -LiteralPath (Join-Path $CurrentDirectory 'previsualizacion.csv'))
$financial=@(Import-Csv -LiteralPath (Join-Path $CurrentDirectory 'normalizacion-financiera.csv'))
$rows=@(foreach($case in @($current | Where-Object kind -eq 'CASO')) {
    $before=@($old | Where-Object source_id -eq $case.source_id)
    $mora=@($financial | Where-Object { $_.kind -eq 'MORA' -and $_.source_id -eq $case.source_id })
    $total=@($financial | Where-Object { $_.kind -eq 'TOTAL_DIAGNOSTIC' -and $_.source_id -eq $case.source_id })
    if($before.Count -ne 1 -or $mora.Count -ne 1 -or $total.Count -ne 1){throw 'Procedencia duplicada o ausente'}
    [pscustomobject]@{
        snapshot=$case.snapshot;sheet=$case.sheet;row=$case.row;source_id=$case.source_id
        previous_state=$before[0].state;current_state=$case.state
        precision_block_removed=($before[0].state -eq 'BLOCKED' -and $case.state -ne 'BLOCKED')
        mora_state=$mora[0].state;mora_difference=$mora[0].difference
        dependent_total_state=$total[0].state;dependent_total_visible_difference=$total[0].difference
        remaining_blocked_fields=@($current | Where-Object { $_.kind -eq 'FIELD' -and $_.source_id -eq $case.source_id -and $_.state -eq 'BLOCKED' }).Count
        remaining_causes=$case.cause;ready_to_import=($case.state -eq 'READY')
    }
})
if($rows.Count -ne 41 -or @($rows | Where-Object precision_block_removed -eq $true).Count -ne 28 -or
    @($rows | Where-Object current_state -eq 'BLOCKED').Count -ne 7 -or
    @($rows | Where-Object { $_.dependent_total_state -eq 'CHANGED_REVIEW' -and $_.current_state -eq 'REVIEW' }).Count -ne 4 -or
    @($rows | Where-Object ready_to_import -eq $true).Count -ne 0){throw 'Revisar resultado distinto al esperado del original'}
$rows | Export-Csv -LiteralPath $OutputCsv -NoTypeInformation -Encoding UTF8
Write-Output 'CASES=41; PRECISION_BLOCK_REMOVED=28; STILL_BLOCKED=7; TOTALS_MANUAL_REVIEW=4; READY=0'
