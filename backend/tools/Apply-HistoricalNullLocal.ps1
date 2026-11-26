param([Parameter(Mandatory=$true)][string]$BackupDirectory,[switch]$Apply)
$ErrorActionPreference='Stop'
if(-not $Apply){throw 'Aplicacion manual: requiere -Apply y autorizacion expresa para PostgreSQL local'}
$backend=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$repo=[IO.Path]::GetFullPath((Join-Path $backend '..'))
$privateDir=(Resolve-Path -LiteralPath $BackupDirectory).Path
if($privateDir.StartsWith($repo+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){throw 'Respaldo debe estar fuera del repositorio'}
$backup=Join-Path $privateDir 'webjudicial-before-h2a9.dump'
$manifest=Join-Path $privateDir 'table-fingerprints-validated.json'
$receipt=Join-Path $privateDir 'h2a9-application-receipt.json'
if(-not (Test-Path -LiteralPath $backup) -or -not (Test-Path -LiteralPath $manifest) -or (Test-Path -LiteralPath $receipt)){throw 'Respaldo/evidencia inexistente o aplicacion ya registrada'}
$report=Join-Path $backend 'target/surefire-reports/TEST-com.ffdl.webjudicial.concurrencia.MarcasHistoricasMigrationTests.xml'
[xml]$tests=Get-Content -LiteralPath $report -Raw
if($tests.testsuite.tests -ne '2' -or $tests.testsuite.failures -ne '0' -or $tests.testsuite.errors -ne '0' -or $tests.testsuite.skipped -ne '0'){throw 'Restauracion y migracion aisladas no aprobadas'}
$migration=Join-Path $repo 'database/migrations/008_marcas_historicas_nullable.sql'
$tested=Join-Path $backend 'target/test-classes/test-db/migrations/008_marcas_historicas_nullable.sql'
if((Get-FileHash -LiteralPath $migration).Hash -ne (Get-FileHash -LiteralPath $tested).Hash){throw 'SQL distinto al probado'}
$inspection=docker inspect webjudicial-dev-db-1
if($LASTEXITCODE -ne 0){throw 'No se encuentra el contenedor existente'}
$container=($inspection | ConvertFrom-Json)[0]
$ports=$container.NetworkSettings.Ports.'5432/tcp'
if($container.Config.Labels.'com.docker.compose.project' -ne 'webjudicial-dev' -or $container.Config.Image -ne 'postgres:17-alpine' -or $container.State.Health.Status -ne 'healthy' -or @($ports).Count -ne 1 -or $ports[0].HostIp -ne '127.0.0.1' -or $ports[0].HostPort -ne '5433'){throw 'Destino local autorizado no verificado'}
$expected=Get-Content -LiteralPath $manifest -Raw | ConvertFrom-Json
$parts=foreach($table in $expected){if($table.tablename -cnotmatch '^[a-z_]+$'){throw 'Tabla inesperada'}; $name=$table.tablename; "SELECT '$name' AS tablename,count(*) AS rows,md5(coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]')) AS digest FROM public.$name t"}
$fingerprintQuery='BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY; SELECT jsonb_agg(to_jsonb(x) ORDER BY tablename)::text FROM ('+($parts -join ' UNION ALL ')+') x; COMMIT;'
function Read-Fingerprints {
    $lines=docker exec webjudicial-dev-db-1 psql -X -t -A -U webjudicial -d webjudicial -v ON_ERROR_STOP=1 -c $fingerprintQuery
    if($LASTEXITCODE -ne 0){throw 'No se pudo verificar base local'}
    $json=@($lines | Where-Object {$_.StartsWith('[')})
    if($json.Count -ne 1){throw 'Huella incompleta'}
    return ($json[0] | ConvertFrom-Json)
}
function Assert-Unchanged($actual){
    if(($actual | ConvertTo-Json -Depth 10 -Compress) -cne ($expected | ConvertTo-Json -Depth 10 -Compress)){throw 'Datos difieren del respaldo validado; detener sin compensar'}
}
Assert-Unchanged (Read-Fingerprints)
$schema=docker exec webjudicial-dev-db-1 psql -X -t -A -U webjudicial -d webjudicial -v ON_ERROR_STOP=1 -c "BEGIN READ ONLY; SELECT current_database()||'|'||current_user; SELECT column_name||'|'||is_nullable||'|'||coalesce(column_default,'NONE') FROM information_schema.columns WHERE table_schema='public' AND table_name='casos' AND column_name IN ('cancelado','transaccion','estado_id') ORDER BY column_name; COMMIT;"
if($LASTEXITCODE -ne 0 -or $schema -notcontains 'webjudicial|webjudicial' -or $schema -notcontains 'cancelado|NO|false' -or $schema -notcontains 'transaccion|NO|false' -or $schema -notcontains 'estado_id|YES|NONE'){throw 'Estado previo de esquema inesperado; no aplicar'}
$sql=Get-Content -LiteralPath $migration -Raw
docker exec webjudicial-dev-db-1 psql -X -U webjudicial -d webjudicial -v ON_ERROR_STOP=1 -c $sql
if($LASTEXITCODE -ne 0){throw 'Migracion fallida; revisar transaccion, no continuar'}
Assert-Unchanged (Read-Fingerprints)
$record=[ordered]@{appliedAtUtc=[DateTime]::UtcNow.ToString('o');database='webjudicial';endpoint='127.0.0.1:5433';containerId=$container.Id;migration='008_marcas_historicas_nullable.sql';migrationSha256=(Get-FileHash -LiteralPath $migration).Hash;backupSha256=(Get-FileHash -LiteralPath $backup).Hash;restoredTables=@($expected).Count;dataUnchanged=$true}
$bytes=[Text.UTF8Encoding]::new($false).GetBytes(($record | ConvertTo-Json))
$stream=[IO.File]::Open($receipt,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::None)
try{$stream.Write($bytes,0,$bytes.Length)}finally{$stream.Dispose()}
Write-Output 'H2A9_LOCAL_SCHEMA_APPLIED=true;DATA_UNCHANGED=true'
