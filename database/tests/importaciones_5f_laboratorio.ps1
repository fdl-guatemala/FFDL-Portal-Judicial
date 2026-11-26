# Run from the repository root with Java 25 and PostgreSQL 17 portable binaries.
param(
    [Parameter(Mandatory)][string]$Directorio,
    [Parameter(Mandatory)][string]$BinClientes
)
$ErrorActionPreference='Stop'
$raiz=(Resolve-Path -LiteralPath $Directorio).ProviderPath
$parent=(Resolve-Path -LiteralPath 'backend/target').ProviderPath
$nombre=Split-Path -Leaf $raiz
if ((Split-Path -Parent $raiz) -cne $parent -or $nombre -cnotmatch '^importaciones5f-pg-[a-f0-9]{12}$' -or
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
function Volcado-Ordenado($nodo) {
    # pg_dump emits COPY tuples in physical order, which changes when a fixture is updated and restored.
    $tuplas=$null
    foreach ($linea in ((Volcado-Judicial4D $nodo) -split "`n")) {
        if ($null -ne $tuplas) {
            if ($linea -ceq '\.') {
                $tuplas.Sort([StringComparer]::Ordinal)
                $tuplas
                $tuplas=$null
                $linea
            } else { $tuplas.Add($linea) }
        } else {
            $linea
            if ($linea -cmatch '^COPY .+ FROM stdin;$') {
                $tuplas=[Collections.Generic.List[string]]::new()
            }
        }
    }
    if ($null -ne $tuplas) { throw 'Bloque COPY incompleto' }
}
$verificar=(Get-Command Verificar4D).ScriptBlock.ToString().Replace("(Join-Path " + '$bin' + " 'pg_isready.exe')",
    "(Join-Path " + '$clientes' + " 'pg_isready.exe')")
Set-Item Function:Verificar4D ([ScriptBlock]::Create($verificar))
if ((Pg4D postgres @('--version')) -notmatch 'PostgreSQL\) 17\.') { throw 'Se requiere PostgreSQL 17' }
$claveAdmin=[guid]::NewGuid().ToString('N')
$claveLectura=[guid]::NewGuid().ToString('N')
$Base='importaciones5f_'+$nombre.Substring('importaciones5f-pg-'.Length)
$nodo=Nuevo-Nodo4D 'cluster'
$pass=Join-Path $raiz 'inicio.pass'
$seed=Join-Path $raiz 'catalogos-lab.sql'
if ((Test-Path -LiteralPath $pass) -or (Test-Path -LiteralPath $seed)) { throw 'Archivos temporales ya existen' }
$variables='PGPASSWORD','PGOPTIONS','PGHOSTADDR','PGSERVICE','PGSERVICEFILE','FFDL_IMPORTACIONES5F_JDBC','FFDL_IMPORTACIONES5F_ROOT',
    'FFDL_IMPORTACIONES5F_OWNER_PASSWORD','POSTGRES_PASSWORD','FFDL_IMPORTACIONES5F_USER_PASSWORD'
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
    $ddl=[IO.File]::ReadAllText((Resolve-Path 'database/DB_judicial.sql').Path)
    if ($ddl -notmatch 'juzgado varchar\(150\),' -or $ddl -notmatch 'cancelado boolean not null default false,') { throw 'DDL inicial inesperado' }
    $ddl=$ddl.Replace('juzgado varchar(150),', 'juzgado varchar(150), juzgado_id int REFERENCES juzgados(id), no_proceso varchar(50), transaccion boolean,')
    $ddl=$ddl.Replace('cancelado boolean not null default false,','cancelado boolean,')
    $ddl=$ddl.Replace('demanda_presentada boolean not null default false,','demanda_presentada boolean not null default true,')
    $ddl=$ddl.Replace('costas_procesales numeric(12,2) not null default 0','costas_procesales numeric(12,2) not null default 500.00')
    $ddl="CREATE TABLE juzgados(id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,nombre varchar(150) NOT NULL UNIQUE CHECK (btrim(nombre) <> ''));`n$ddl"
    $ddl+="`nCREATE TABLE correlativos_sucursal(sucursal_id int PRIMARY KEY REFERENCES sucursales(id),siguiente bigint NOT NULL DEFAULT 351 CHECK (siguiente BETWEEN 1 AND 2147483648));"
    $ddlPath=Join-Path $raiz 'schema-lab.sql'
    [IO.File]::WriteAllText($ddlPath,$ddl)
    Ejecutar-Script4D $nodo $ddlPath
    $env:FFDL_IMPORTACIONES5F_USER_PASSWORD=[guid]::NewGuid().ToString('N')
    $hashSource=Join-Path $raiz 'HashLab.java'
    @'
class HashLab {
  public static void main(String[] args) {
    System.out.println(org.springframework.security.crypto.bcrypt.BCrypt.hashpw(
      System.getenv("FFDL_IMPORTACIONES5F_USER_PASSWORD"), org.springframework.security.crypto.bcrypt.BCrypt.gensalt()));
  }
}
'@ | Set-Content -LiteralPath $hashSource -Encoding ascii
    $crypto=Get-ChildItem "$env:USERPROFILE/.m2/repository/org/springframework/security/spring-security-crypto/7.1.2" -Filter 'spring-security-crypto-7.1.2.jar'
    $hash=& (Join-Path $env:JAVA_HOME 'bin/java.exe') -cp $crypto.FullName $hashSource
    if ($LASTEXITCODE -or $hash -notmatch '^\$2[aby]?\$') { throw 'Hash sintetico ausente' }
    Remove-Item -LiteralPath $hashSource -Force
    @"
CREATE ROLE historical_auth LOGIN PASSWORD '$claveLectura' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
INSERT INTO public.sucursales(id,codigo,nombre) OVERRIDING SYSTEM VALUE VALUES (901,'A','Alfa'),(902,'B','Beta');
INSERT INTO public.juzgados(nombre) VALUES ('Juzgado Alfa'),('Juzgado Doble'),('JUZGADO DOBLE');
INSERT INTO public.usuarios(id,nombre,correo,contrasena_hash,rol_id,sucursal_id,activo) OVERRIDING SYSTEM VALUE
SELECT fixture.id,fixture.nombre,fixture.nombre || '@example.test','$hash',r.id,fixture.sucursal,true
FROM (VALUES (9001,'admin','Admin',null::int),(9002,'asistente','Asistente',901),(9003,'asesor','Asesor legal',902),
             (9004,'asistentedos','Asistente',901),(9005,'sinsucursal','Asistente',null::int),
             (9006,'gerente','Gerente de sucursal',901)) fixture(id,nombre,rol,sucursal)
JOIN public.roles r ON r.nombre=fixture.rol;
GRANT SELECT ON public.usuarios,public.roles,public.sucursales TO historical_auth;
GRANT SELECT ON public.juzgados,public.oficiales,public.tipos_juicio,public.tipos_garantia,public.estados TO historical_auth;
GRANT UPDATE(nombre) ON public.usuarios TO historical_auth;
"@ | Set-Content -LiteralPath $seed -Encoding ascii
    Ejecutar-Script4D $nodo $seed
    Remove-Item -LiteralPath $seed -Force
    $antes=(Volcado-Ordenado $nodo) -join "`n"
    $env:FFDL_IMPORTACIONES5F_JDBC="jdbc:postgresql://127.0.0.1:$($nodo.puerto)/$Base"
    $env:FFDL_IMPORTACIONES5F_ROOT=$raiz
    $env:FFDL_IMPORTACIONES5F_OWNER_PASSWORD=$claveAdmin
    $env:POSTGRES_PASSWORD=$claveLectura
    Push-Location -LiteralPath 'backend'
    try {
        & .\mvnw.cmd -o '-Dtest=HistoricalBranchScopePostgresTests' verify
        if ($LASTEXITCODE) { throw 'Fallo la prueba de PostgreSQL' }
    } finally { Pop-Location }
    if (((Volcado-Ordenado $nodo) -join "`n") -cne $antes) { throw 'El volcado cambio respecto de la linea base' }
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
