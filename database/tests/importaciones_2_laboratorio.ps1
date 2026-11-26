# Laboratorio PostgreSQL 17 nativo. Preparar binarios portatiles bajo pgsql/.
param([Parameter(Mandatory)][string]$Directorio)
$ErrorActionPreference='Stop'
$raiz=(Resolve-Path -LiteralPath $Directorio).ProviderPath
$parent=(Resolve-Path -LiteralPath 'backend/target').ProviderPath
$nombre=Split-Path -Leaf $raiz
if ((Split-Path -Parent $raiz) -cne $parent -or $nombre -cnotmatch '^importaciones2-pg-[a-f0-9]{12}$' -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint) -or
    (Test-Path -LiteralPath (Join-Path $raiz 'cluster'))) { throw 'Ruta de laboratorio no autorizada' }
$bin=Join-Path $raiz 'pgsql/bin'
$clientes='C:/Program Files/PostgreSQL/18/bin'
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_nodos.ps1')))
function Pg4D([string]$exe,[string[]]$argumentos) {
    $dir=if ($exe -in 'psql','createdb','pg_dump','pg_isready') { $clientes } else { $bin }
    & (Join-Path $dir "$exe.exe") @argumentos
    if ($LASTEXITCODE -ne 0) { throw "$exe fallo: $LASTEXITCODE" }
}
$verificar=(Get-Command Verificar4D).ScriptBlock.ToString().Replace("(Join-Path " + '$bin' + " 'pg_isready.exe')",
    "(Join-Path " + '$clientes' + " 'pg_isready.exe')")
Set-Item Function:Verificar4D ([ScriptBlock]::Create($verificar))
if ((Pg4D postgres @('--version')) -notmatch 'PostgreSQL\) 17\.') { throw 'PostgreSQL 17 requerido' }
$claveAdmin=[guid]::NewGuid().ToString('N')
$variables='PGPASSWORD','PGOPTIONS','JAVA_HOME','FFDL_IMPORTACIONES2_JDBC','FFDL_IMPORTACIONES2_ROOT',
    'FFDL_IMPORTACIONES2_USER_PASSWORD','POSTGRES_PASSWORD'
$previas=@{}
foreach ($variable in $variables) { $previas[$variable]=[Environment]::GetEnvironmentVariable($variable) }
$Base='importaciones2_'+$nombre.Substring('importaciones2-pg-'.Length)
$origen=Nuevo-Nodo4D 'cluster'
$pass=Join-Path $raiz 'inicio.pass'
$correcto=$false
try {
    $env:PGOPTIONS=$null
    $env:PGPASSWORD=$claveAdmin
    $env:JAVA_HOME='C:/Program Files/Java/jdk-25.0.5.0.3'
    $env:POSTGRES_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:FFDL_IMPORTACIONES2_USER_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:FFDL_IMPORTACIONES2_ROOT=$raiz
    [IO.File]::WriteAllText($pass,$claveAdmin)
    Pg4D initdb @('-D',$origen.dir,'-U','legacy_fixture','--encoding=UTF8','--locale=C','--auth=scram-sha-256',"--pwfile=$pass") | Out-Null
    Remove-Item -LiteralPath $pass -Force
    Iniciar4D $origen 'postgres' | Out-Null
    Verificar4D $origen 'postgres'
    Pg4D createdb ((Conexion4D $origen 'legacy_fixture')+@($Base))
    Verificar4D $origen
    foreach ($sql in 'database/DB_judicial.sql','database/migrations/003_solicitudes_presentacion.sql',
            'database/migrations/008_marcas_historicas_nullable.sql') {
        Ejecutar-Script4D $origen (Resolve-Path -LiteralPath $sql).Path
    }
    $hashSource=Join-Path $raiz 'HashLab.java'
    @'
class HashLab {
  public static void main(String[] args) {
    System.out.println(org.springframework.security.crypto.bcrypt.BCrypt.hashpw(
      System.getenv("FFDL_IMPORTACIONES2_USER_PASSWORD"), org.springframework.security.crypto.bcrypt.BCrypt.gensalt()));
  }
}
'@ | Set-Content -LiteralPath $hashSource -Encoding ascii
    $crypto=Get-ChildItem "$env:USERPROFILE/.m2/repository/org/springframework/security/spring-security-crypto/7.1.2" -Filter 'spring-security-crypto-7.1.2.jar'
    $hash=& (Join-Path $env:JAVA_HOME 'bin/java.exe') -cp $crypto.FullName $hashSource
    if ($LASTEXITCODE -or $hash -notmatch '^\$2[aby]?\$') { throw 'Hash sintetico ausente' }
    Remove-Item -LiteralPath $hashSource -Force
    $seed=Join-Path $raiz 'seed.sql'
    @"
CREATE ROLE historical_auth LOGIN PASSWORD '$env:POSTGRES_PASSWORD'
NOSUPERUSER NOCREATEROLE NOCREATEDB NOREPLICATION NOBYPASSRLS;
INSERT INTO public.usuarios(nombre,correo,contrasena_hash,rol_id,activo)
SELECT 'Sintetico','sintetico@example.test','$hash',id,true FROM public.roles WHERE nombre='Admin';
GRANT SELECT ON public.usuarios,public.roles,public.sucursales TO historical_auth;
GRANT UPDATE(nombre) ON public.usuarios TO historical_auth;
"@ | Set-Content -LiteralPath $seed -Encoding ascii
    Ejecutar-Script4D $origen $seed
    Remove-Item -LiteralPath $seed -Force
    $antes=Volcado-Judicial4D $origen
    $env:FFDL_IMPORTACIONES2_JDBC="jdbc:postgresql://127.0.0.1:$($origen.puerto)/$Base"
    $m=Get-ChildItem "$env:USERPROFILE/.m2/wrapper/dists/apache-maven-3.10.0-bin" -Recurse -Filter mvn.cmd | Select-Object -First 1
    $proyecto=(New-Item -ItemType Directory -Path (Join-Path $raiz 'maven/backend') -Force).FullName
    Copy-Item -LiteralPath 'backend/pom.xml','backend/src' -Destination $proyecto -Recurse
    Copy-Item -LiteralPath 'database' -Destination (Split-Path -Parent $proyecto) -Recurse
    Push-Location -LiteralPath $proyecto
    try {
        & $m.FullName -o "-Dmaven.repo.local=$env:USERPROFILE/.m2/repository" '-Dtest=HistoricalPreviewPostgresTests' verify
        if ($LASTEXITCODE) { throw 'Fallo del ensayo HTTP aislado' }
    } finally { Pop-Location }
    if ((Volcado-Judicial4D $origen) -cne $antes) { throw 'El ensayo altero el volcado judicial' }
    'Los volcados de esquema, datos y secuencias judiciales coinciden.'
    $informe=(New-Item -ItemType Directory -Path (Join-Path $parent 'importaciones2-evidencia') -Force).FullName
    Copy-Item (Join-Path $proyecto 'target/surefire-reports/*HistoricalPreviewPostgresTests.txt') $informe -Force
    $correcto=$true
} finally {
    if (Test-Path -LiteralPath (Join-Path $origen.dir 'postmaster.pid')) { Detener4D $origen }
    if (Test-Path -LiteralPath $pass) { Remove-Item -LiteralPath $pass -Force }
    foreach ($variable in $variables) { [Environment]::SetEnvironmentVariable($variable,$previas[$variable]) }
    if ($correcto) {
        $revisado=(Resolve-Path -LiteralPath $raiz).ProviderPath
        if ($revisado -cne $raiz -or (Split-Path -Parent $revisado) -cne $parent -or
            (Test-Path -LiteralPath (Join-Path $origen.dir 'postmaster.pid'))) { throw 'Ruta no autorizada para limpieza' }
        [IO.Directory]::Delete(('\\?\' + $revisado),$true)
        'Laboratorio desechable retirado.'
    }
}
