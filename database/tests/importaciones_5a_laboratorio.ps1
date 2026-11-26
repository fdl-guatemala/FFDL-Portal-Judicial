# Run from the repository root with Java 25 and PostgreSQL 17 portable binaries.
param(
    [Parameter(Mandatory)][string]$Directorio,
    [Parameter(Mandatory)][string]$BinClientes
)
$ErrorActionPreference='Stop'
$raiz=(Resolve-Path -LiteralPath $Directorio).ProviderPath
$parent=(Resolve-Path -LiteralPath 'backend/target').ProviderPath
$nombre=Split-Path -Leaf $raiz
if ((Split-Path -Parent $raiz) -cne $parent -or $nombre -cnotmatch '^importaciones5a-pg-[a-f0-9]{12}$' -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint) -or
    (Test-Path -LiteralPath (Join-Path $raiz 'cluster'))) { throw 'Directorio desechable requerido' }
$bin=(Resolve-Path -LiteralPath (Join-Path $raiz 'pgsql/bin')).ProviderPath
$clientes=(Resolve-Path -LiteralPath $BinClientes).ProviderPath
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_nodos.ps1')))
function Pg4D([string]$exe,[string[]]$argumentos) {
    $dir=if ($exe -in 'psql','createdb','pg_dump','pg_isready') { $clientes } else { $bin }
    & (Join-Path $dir "$exe.exe") @argumentos
    if ($LASTEXITCODE -ne 0) { throw "$exe fallo: $LASTEXITCODE" }
}
$verificar=(Get-Command Verificar4D).ScriptBlock.ToString().Replace("(Join-Path " + '$bin' + " 'pg_isready.exe')",
    "(Join-Path " + '$clientes' + " 'pg_isready.exe')")
Set-Item Function:Verificar4D ([ScriptBlock]::Create($verificar))
if ((Pg4D postgres @('--version')) -notmatch 'PostgreSQL\) 17\.') { throw 'Se requiere PostgreSQL 17' }
$claveAdmin=[guid]::NewGuid().ToString('N')
$claveLectura=[guid]::NewGuid().ToString('N')
$Base='importaciones5a_'+$nombre.Substring('importaciones5a-pg-'.Length)
$nodo=Nuevo-Nodo4D 'cluster'
$pass=Join-Path $raiz 'inicio.pass'
$seed=Join-Path $raiz 'catalogos-lab.sql'
if ((Test-Path -LiteralPath $pass) -or (Test-Path -LiteralPath $seed)) { throw 'Archivos temporales ya existen' }
$variables='PGPASSWORD','PGOPTIONS','PGHOSTADDR','PGSERVICE','PGSERVICEFILE','FFDL_IMPORTACIONES5A_JDBC','FFDL_IMPORTACIONES5A_ROOT',
    'FFDL_IMPORTACIONES5A_OWNER_PASSWORD','FFDL_IMPORTACIONES5A_READER_PASSWORD'
$previas=@{}
foreach ($variable in $variables) { $previas[$variable]=[Environment]::GetEnvironmentVariable($variable) }
try {
    $env:PGOPTIONS=$null
    $env:PGHOSTADDR=$null
    $env:PGSERVICE=$null
    $env:PGSERVICEFILE=$null
    $env:PGPASSWORD=$claveAdmin
    [IO.File]::WriteAllText($pass,$claveAdmin)
    Pg4D initdb @('-D',$nodo.dir,'-U','legacy_fixture','--encoding=UTF8','--locale=C','--auth=scram-sha-256',"--pwfile=$pass") | Out-Null
    Remove-Item -LiteralPath $pass -Force
    Iniciar4D $nodo 'postgres' | Out-Null
    Verificar4D $nodo 'postgres'
    Pg4D createdb ((Conexion4D $nodo 'legacy_fixture')+@($Base))
    Verificar4D $nodo
    Ejecutar-Script4D $nodo (Resolve-Path -LiteralPath 'database/DB_judicial.sql').ProviderPath
    @"
CREATE TABLE public.juzgados(id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,nombre varchar(150) NOT NULL UNIQUE);
CREATE ROLE historical_reader LOGIN PASSWORD '$claveLectura' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
GRANT SELECT ON public.juzgados,public.oficiales,public.tipos_juicio,public.tipos_garantia,public.estados TO historical_reader;
INSERT INTO public.juzgados(nombre) VALUES ('Juzgado Alfa');
INSERT INTO public.oficiales(nombre) VALUES ('Oficial Alfa');
INSERT INTO public.tipos_juicio(nombre) VALUES ('Juicio Alfa');
INSERT INTO public.tipos_garantia(nombre) VALUES ('Garantia Alfa');
INSERT INTO public.estados(id,nombre,es_final) OVERRIDING SYSTEM VALUE VALUES (9001,'Estado Alfa',false);
"@ | Set-Content -LiteralPath $seed -Encoding ascii
    Ejecutar-Script4D $nodo $seed
    Remove-Item -LiteralPath $seed -Force
    $antes=Volcado-Judicial4D $nodo
    $env:FFDL_IMPORTACIONES5A_JDBC="jdbc:postgresql://127.0.0.1:$($nodo.puerto)/$Base"
    $env:FFDL_IMPORTACIONES5A_ROOT=$raiz
    $env:FFDL_IMPORTACIONES5A_OWNER_PASSWORD=$claveAdmin
    $env:FFDL_IMPORTACIONES5A_READER_PASSWORD=$claveLectura
    Push-Location -LiteralPath 'backend'
    try {
        & .\mvnw.cmd -o '-Dtest=HistoricalPreviewCatalogPostgresTests' verify
        if ($LASTEXITCODE) { throw 'Fallo la prueba de PostgreSQL' }
    } finally { Pop-Location }
    if ((Volcado-Judicial4D $nodo) -cne $antes) { throw 'El volcado cambio respecto de la linea base' }
    'Esquema, datos y secuencias coinciden tras el ensayo de lectura y la restauracion de la fixture.'
} finally {
    try {
        if (Test-Path -LiteralPath (Join-Path $nodo.dir 'postmaster.pid')) { Detener4D $nodo }
        foreach ($archivo in $pass,$seed) {
            if (Test-Path -LiteralPath $archivo) { Remove-Item -LiteralPath $archivo -Force }
        }
    } finally {
        foreach ($variable in $variables) { [Environment]::SetEnvironmentVariable($variable,$previas[$variable]) }
    }
}
