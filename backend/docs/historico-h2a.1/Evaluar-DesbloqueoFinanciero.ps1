param(
    [Parameter(Mandatory=$true)][string]$PreviewCsv,
    [Parameter(Mandatory=$true)][string]$DiagnosticCsv,
    [Parameter(Mandatory=$true)][string]$OutputCsv
)
$ErrorActionPreference='Stop'
$preview=@(Import-Csv -LiteralPath $PreviewCsv)
$diagnostic=@(Import-Csv -LiteralPath $DiagnosticCsv)
if($diagnostic.Count -ne 42 -or (Test-Path -LiteralPath $OutputCsv)){throw 'Entradas o salida incompatibles'}
$result=@(foreach($case in @($preview | Where-Object kind -eq 'CASO')) {
    $findings=@($diagnostic | Where-Object source_id -eq $case.source_id)
    if(@($findings | Where-Object snapshot -ne $case.snapshot).Count){throw 'Snapshot distinto'}
    $representation=@($findings | Where-Object classification -eq 'REPRESENTATION_COMPATIBLE').Count
    $significant=@($findings | Where-Object classification -eq 'SIGNIFICANT_DECIMAL_DIFFERENCE').Count
    $otherBlockers=@($preview | Where-Object {
        $_.kind -eq 'FIELD' -and $_.source_id -eq $case.source_id -and $_.state -eq 'BLOCKED' -and $_.cause -ne 'AMOUNT_INVALID_PRECISION_OR_RANGE'
    }).Count
    [pscustomobject]@{
        snapshot=$case.snapshot;sheet=$case.sheet;row=$case.row;source_id=$case.source_id
        representation_compatible_fields=$representation;significant_decimal_fields=$significant
        other_blocked_fields=$otherBlockers;current_state=$case.state
        # Escenarios no aprobados: solo se descuenta el bloqueo de precision, no las demas revisiones.
        state_if_representation_approved=$(if($case.state -eq 'BLOCKED' -and $otherBlockers -eq 0 -and $significant -eq 0){'REVIEW'}else{$case.state})
        state_if_all_precision_rules_approved=$(if($case.state -eq 'BLOCKED' -and $otherBlockers -eq 0 -and $findings.Count -gt 0){'REVIEW'}else{$case.state})
        import_ready='false';conversion_applied='false';scenario_approved='false'
    }
})
if($result.Count -ne 41 -or @($result | Where-Object current_state -eq 'BLOCKED').Count -ne 35 -or
    @($result | Where-Object { $_.current_state -eq 'BLOCKED' -and $_.state_if_representation_approved -ne 'BLOCKED' }).Count -ne 0 -or
    @($result | Where-Object { $_.current_state -eq 'BLOCKED' -and $_.state_if_all_precision_rules_approved -eq 'REVIEW' }).Count -ne 35){throw 'Resultado inesperado'}
$result | Export-Csv -LiteralPath $OutputCsv -NoTypeInformation -Encoding UTF8
Write-Output 'CASES=41; UNBLOCKED_BY_REPRESENTATION_ONLY=0; CONDITIONAL_PRECISION_BLOCKS_REMOVED=35; READY=0; CONVERSIONS_APPLIED=0'
