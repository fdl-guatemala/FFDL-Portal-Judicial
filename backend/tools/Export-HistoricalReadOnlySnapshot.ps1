param([Parameter(Mandatory=$true)][string]$Destination)
$ErrorActionPreference='Stop'
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$target=[IO.Path]::GetFullPath($Destination)
if($target.StartsWith($repo+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){throw 'La instantanea privada debe quedar fuera del repositorio'}
if([IO.Path]::GetFileName($target) -notmatch '^postgres-readonly[\w-]*\.json$'){throw 'Nombre de instantanea inesperado'}
$parent=Get-Item -LiteralPath ([IO.Path]::GetDirectoryName($target))
for($dir=$parent;$null -ne $dir;$dir=$dir.Parent){if($dir.Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'No se exporta a traves de enlaces de directorio'}}
$inspection=& docker inspect webjudicial-dev-db-1
if($LASTEXITCODE -ne 0){throw 'Contenedor existente no disponible; no se crea ni reemplaza'}
$container=($inspection | ConvertFrom-Json)[0]
if($container.Config.Labels.'com.docker.compose.project' -ne 'webjudicial-dev' -or $container.Config.Image -ne 'postgres:17-alpine'){throw 'Identidad del entorno no verificada'}
$bindings=$container.NetworkSettings.Ports.'5432/tcp'
if(@($bindings).Count -ne 1 -or $bindings[0].HostIp -ne '127.0.0.1' -or $bindings[0].HostPort -ne '5433'){throw 'El puerto no corresponde al PostgreSQL local autorizado'}
if($container.State.Status -ne 'running' -or $container.State.Health.Status -ne 'healthy'){throw 'PostgreSQL no esta saludable; no se altera el contenedor'}
$query=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'historico-h2a7-snapshot-readonly.sql') -Raw
$lines=& docker exec webjudicial-dev-db-1 psql -X -t -A -U webjudicial -d webjudicial -v ON_ERROR_STOP=1 -c $query
if($LASTEXITCODE -ne 0){throw 'Fallo la consulta READ ONLY'}
$json=@($lines | Where-Object { $_.StartsWith('{') })
if($json.Count -ne 1){throw 'Respuesta de instantanea inesperada'}
$data=$json[0] | ConvertFrom-Json
if($data.database -ne 'webjudicial' -or $data.readOnly -ne 'on' -or $data.endpoint -ne '127.0.0.1:5433'){throw 'No se confirmo el destino READ ONLY'}
$bytes=[Text.UTF8Encoding]::new($false).GetBytes($json[0])
$stream=[IO.File]::Open($target,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::None)
try{$stream.Write($bytes,0,$bytes.Length)}finally{$stream.Dispose()}
Write-Output 'CURRENT_READ_ONLY_SNAPSHOT_EXPORTED=true'
Write-Output ('DATABASE='+$data.database+';SERVER='+$data.serverVersion+';READ_ONLY='+$data.readOnly)
Write-Output ('CONTAINER_ID='+$container.Id)
