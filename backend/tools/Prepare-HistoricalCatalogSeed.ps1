[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Workbook,
    [Parameter(Mandatory)][string]$OutputDirectory
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$source = (Resolve-Path -LiteralPath $Workbook).Path
$sha = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant()
if ($sha -ne '58fb28cf8f3cd2078ebe65aeedbbe925677f00bcbddaa516f7c3d2a09c71c47d') {
    throw 'El libro no coincide con la evidencia certificada de H2A.10.'
}
if (Test-Path -LiteralPath $OutputDirectory) { throw 'El directorio de salida debe ser nuevo.' }

$h2a = Join-Path $PSScriptRoot '../docs/historico-h2a.10/resultado-final'
$h2b = Join-Path $PSScriptRoot '../../docs/importaciones-h2b-dry-run'
$proposals = @(Import-Csv -Encoding UTF8 (Join-Path $h2a 'decisiones-catalogos.csv'))
$positions = @(Import-Csv -Encoding UTF8 (Join-Path $h2a 'catalogos-procedencia-h2a8.csv'))
$pairs = @(Import-Csv -Encoding UTF8 (Join-Path $h2a 'revision-diez-pares.csv'))
$proposalByRef = @{}
foreach ($proposal in $proposals) { $proposalByRef.Add($proposal.proposal_ref, $proposal) }

function Read-ExcelPart($book, [string]$name) {
    $entry = $book.GetEntry($name)
    if ($null -eq $entry) { throw "Falta la parte $name del libro." }
    $stream = [IO.StreamReader]::new($entry.Open())
    try { return [xml]$stream.ReadToEnd() } finally { $stream.Dispose() }
}

function Get-CatalogKey([string]$literal) {
    return ($literal.Normalize([Text.NormalizationForm]::FormD).ToLowerInvariant() -creplace '[^a-z0-9]', '')
}

$decoder = [Text.UTF8Encoding]::new($false, $true)
$hasher = [Security.Cryptography.SHA256]::Create()
$zip = [IO.Compression.ZipFile]::OpenRead($source)
$cells = [Collections.Generic.List[object]]::new()
try {
    $workbookXml = Read-ExcelPart $zip 'xl/workbook.xml'
    $relationships = Read-ExcelPart $zip 'xl/_rels/workbook.xml.rels'
    $sheet = $workbookXml.SelectSingleNode('//*[local-name()="sheet"]')
    $relationshipId = $sheet.GetAttribute('id', 'http://schemas.openxmlformats.org/officeDocument/2006/relationships')
    $target = $relationships.SelectSingleNode("//*[local-name()='Relationship' and @Id='$relationshipId']").Target
    $sheetPath = if ($target.StartsWith('/')) { $target.TrimStart('/') } else { "xl/$target" }
    $sheetXml = Read-ExcelPart $zip $sheetPath
    $stringsXml = Read-ExcelPart $zip 'xl/sharedStrings.xml'
    $strings = $stringsXml.SelectNodes('//*[local-name()="si"]')

    foreach ($position in $positions) {
        $proposal = $proposalByRef[$position.proposal_ref]
        if ($position.sheet -ne '1' -or $null -eq $proposal -or $position.catalog -ne $proposal.catalog -or
            $position.cell -notmatch '^[DEGI][0-9]+$') { throw 'Referencia de origen inconsistente.' }
        $cell = $sheetXml.SelectSingleNode("//*[local-name()='c' and @r='$($position.cell)']")
        if ($null -eq $cell) { throw "Falta la celda $($position.cell)." }
        $formula = $cell.SelectSingleNode('*[local-name()="f"]')
        if ($null -ne $formula) {
            $type = 'FORMULA'
            $literal = $formula.InnerText
            $logical = $literal
            $key = ''
        } else {
            if ($cell.GetAttribute('t') -ne 's') { throw "Tipo de celda inesperado en $($position.cell)." }
            $type = 'STRING'
            $index = [int]$cell.SelectSingleNode('*[local-name()="v"]').InnerText
            $literal = ($strings[$index].SelectNodes('.//*[local-name()="t"]') |
                ForEach-Object { $_.InnerText }) -join ''
            $logical = $literal.Trim()
            $key = Get-CatalogKey $literal
            if (!$key) { throw "Literal sin clave de cotejo en $($position.cell)." }
        }
        $hashInput = @($sha, $position.catalog, $logical) -join [char]0
        $recorded = [BitConverter]::ToString($hasher.ComputeHash($decoder.GetBytes($hashInput))).Replace('-', '').ToLowerInvariant()
        if ($recorded -ne $position.original_digest) { throw "La celda $($position.cell) difiere del inventario H2A.10." }
        $group = if ($position.proposal_ref -in 'PROPOSAL-042','PROPOSAL-043') { 'PROPOSAL-043' } else { $position.proposal_ref }
        $cells.Add([pscustomobject]@{
            archivo = $sha; propuesta = $position.proposal_ref; catalogo = $position.catalog
            hoja = 1; fila = [int]$position.row; celda = $position.cell; tipo_fuente = $type
            literal_utf8_base64 = [Convert]::ToBase64String($decoder.GetBytes($literal))
            clave = $key; grupo = $group; literal = $literal
        })
    }
} finally {
    $hasher.Dispose()
    $zip.Dispose()
}
if ($cells.Count -ne 164 -or @($cells.celda | Sort-Object -Unique).Count -ne 164) {
    throw 'El libro debe aportar 164 celdas distintas de catálogo.'
}
if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant() -ne $sha) { throw 'El libro cambió durante la lectura.' }

$variantsByRef = @{}
foreach ($pair in $pairs) {
    $variantsByRef[$pair.left_proposal] = $pair.right_proposal
    $variantsByRef[$pair.right_proposal] = $pair.left_proposal
}
$catalogue = foreach ($group in ($cells | Group-Object grupo)) {
    $members = @($group.Group)
    $refs = @($members.propuesta | Sort-Object -Unique)
    $representative = $members | Where-Object { $_.propuesta -eq $group.Name } | Select-Object -First 1
    $status = 'CANDIDATO_POR_APROBAR'
    $reason = 'Confirmar identidad y ausencia de equivalente vigente.'
    $name = ''
    if ($representative.tipo_fuente -eq 'FORMULA') {
        $status = 'REVISION_HUMANA'
        $reason = 'Resolver la referencia en la ficha primaria; la fórmula no es una denominación.'
    } else {
        $name = ($representative.literal.Trim() -replace '\s+', ' ').Normalize([Text.NormalizationForm]::FormC)
        if ($refs.Count -gt 1) {
            if ($representative.catalogo -ne 'tipos_juicio' -or
                @($members.clave | Sort-Object -Unique).Count -ne 1 -or
                @($members.literal | ForEach-Object { $_.Trim().ToLowerInvariant() } | Sort-Object -Unique).Count -ne 1) {
                throw 'Variantes no acreditadas como una misma denominación.'
            }
            $reason = 'Tipo de juicio con las mismas palabras y distinto uso de mayúsculas. Aprobar ambos orígenes.'
        } elseif ($variantsByRef.ContainsKey($group.Name)) {
            $status = 'REVISION_HUMANA'
            $reason = "Cotejar identidad con $($variantsByRef[$group.Name]); la clave textual es evidencia de comparación."
        }
    }
    [pscustomobject]@{
        grupo_propuesto = $group.Name; catalogo = $representative.catalogo; referencias = ($refs -join '|')
        nombre_propuesto = $name; clave_normalizada = $representative.clave
        expedientes = @($members.fila | Sort-Object -Unique).Count
        estado = $status; motivo = $reason; confirmado = 'false'
    }
}
$validated = @(Import-Csv -Encoding UTF8 (Join-Path $h2a 'matriz-expedientes.csv') |
    Where-Object { $_.source -eq 'VALIDATED' } | ForEach-Object { $_.row })
$first = @(Import-Csv -Encoding UTF8 (Join-Path $h2b 'expedientes.csv') |
    Where-Object { $_.fila -in $validated -and $_.integrantes_reconocidos -eq '1' -and !$_.bloqueos_fuente } |
    ForEach-Object { [int]$_.fila } | Sort-Object)
$priorityCells = @($cells | Where-Object { $_.fila -in $first })
if ($first.Count -ne 23 -or $priorityCells.Count -ne 92) { throw 'El primer conjunto ya no coincide con el cierre funcional.' }
$priorityGroups = @($priorityCells.grupo | Sort-Object -Unique)
$priorityReview = @($catalogue | Where-Object {
    $_.grupo_propuesto -in $priorityGroups -and $_.estado -eq 'REVISION_HUMANA'
})

$output = New-Item -ItemType Directory -Path $OutputDirectory
$cellColumns = 'archivo','propuesta','catalogo','hoja','fila','celda','tipo_fuente','literal_utf8_base64'
$cells | Sort-Object fila,celda | Select-Object -Property $cellColumns |
    Export-Csv -LiteralPath (Join-Path $output 'celdas-catalogo.csv') -NoTypeInformation -Encoding UTF8
$catalogue | Sort-Object @{Expression='expedientes';Descending=$true},grupo_propuesto |
    Export-Csv -LiteralPath (Join-Path $output 'catalogo-propuesto.csv') -NoTypeInformation -Encoding UTF8
$priorityCells | Sort-Object fila,celda | Select-Object fila,celda,catalogo,propuesta,grupo |
    Export-Csv -LiteralPath (Join-Path $output 'primeros-23.csv') -NoTypeInformation -Encoding UTF8
Set-Content -LiteralPath (Join-Path $output 'altas-aprobadas.csv') -Encoding ASCII 'propuesta,celda,nombre_aprobado,evidencia'
Copy-Item -LiteralPath (Join-Path $PSScriptRoot '../../database/proposals/018_catalogos_excel_abogado.sql') -Destination $output
$summary = @(
    "Libro SHA-256: $sha",
    '164 celdas acreditadas por ubicación y huella. Los originales se conservan en Base64 UTF-8.',
    "Grupos propuestos: $(@($catalogue).Count). Confirmados para alta: 0.",
    "Grupos con revisión de identidad o fórmula: $(@($catalogue | Where-Object estado -eq 'REVISION_HUMANA').Count).",
    "Primeros 23: $($first -join ', ').",
    "Referencias de catálogo para los primeros 23: $(@($priorityCells.propuesta | Sort-Object -Unique).Count). Grupos propuestos: $($priorityGroups.Count), $($priorityReview.Count) con revisión de identidad.",
    'Pendientes: decisiones por referencia y celda, cotejo de catálogo vigente, sucursal, correlativos, duplicados, origen y grupo cuando corresponda.',
    'Las actuaciones sin autoría acreditada permanecen pendientes. El estado histórico ausente se conserva NULL.',
    'Las decisiones autorizadas se anotan en altas-aprobadas.csv. El SQL devuelve los IDs reales y las celdas tras confirmar.',
    'La salida es evidencia para registrar y aprobar correspondencias por los controles existentes de H2B. Las fórmulas y coincidencias ambiguas siguen en revisión.',
    'Cuando dos identidades distintas comparten clave de cotejo, H2B no obtiene un candidato único. Conservar esa correspondencia pendiente.',
    'No se ejecutó el SQL. H2B continúa desactivado.'
)
Set-Content -LiteralPath (Join-Path $output 'resumen.txt') -Encoding UTF8 $summary
$summary
