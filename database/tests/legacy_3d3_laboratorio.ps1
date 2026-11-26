# Desde la raíz, pasar un directorio backend/target/legacy3d3-pg-<12 hex> o legacy3d5-pg-<12 hex>.
# Para probar 012 usar legacy3d6-pg-, legacy3e1-pg- o legacy3e3-pg- seguido de 12 hex con -BloqueoPropuesto.
# Prepararlo con PostgreSQL 17 portátil bajo pgsql/ y la compilación legacy-lab bajo angular/browser/.
# Las pruebas usan clientes CLI locales en C:/Program Files/PostgreSQL/18/bin y Chrome.
param([Parameter(Mandatory)][string]$Directorio, [switch]$PruebaJudicial, [switch]$BloqueoPropuesto)
$ErrorActionPreference='Stop'
$raiz=(Resolve-Path -LiteralPath $Directorio).ProviderPath
$parent=(Resolve-Path -LiteralPath 'backend/target').ProviderPath
if ((Split-Path -Parent $raiz) -cne $parent -or (Split-Path -Leaf $raiz) -cnotmatch '^legacy3(d[356]|e[13])-pg-[a-f0-9]{12}$' -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw 'Ruta temporal no autorizada' }
$deriva=(Split-Path -Leaf $raiz).StartsWith('legacy3e1-')
$revocacion=(Split-Path -Leaf $raiz).StartsWith('legacy3e3-')
if ($BloqueoPropuesto.IsPresent -ne ($deriva -or $revocacion -or (Split-Path -Leaf $raiz).StartsWith('legacy3d6-'))) {
    throw 'El borrador requiere su propio directorio temporal 3D.6, 3E.1 o 3E.3'
}
$token=(Split-Path -Leaf $raiz).Substring('legacy3d3-pg-'.Length)
$bin=Join-Path $raiz 'pgsql/bin'
if ((Test-Path -LiteralPath (Join-Path $raiz 'cluster')) -or !(Test-Path -LiteralPath (Join-Path $bin 'postgres.exe')) -or
    !(Test-Path -LiteralPath (Join-Path $raiz 'angular/browser/index.html'))) {
    throw 'El directorio requiere binarios portatiles, compilacion Angular y ningun cluster anterior'
}
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_nodos.ps1')))
$clientes='C:/Program Files/PostgreSQL/18/bin'
if (!(Test-Path (Join-Path $clientes 'psql.exe'))) { throw 'Clientes PostgreSQL locales ausentes' }
function Pg4D([string]$exe,[string[]]$argumentos) {
    $dir=if ($exe -in 'psql','createdb','pg_dump','pg_isready') { $clientes } else { $bin }
    & (Join-Path $dir "$exe.exe") @argumentos
    if ($LASTEXITCODE -ne 0) { throw "$exe fallo: $LASTEXITCODE" }
}
$verificar=(Get-Command Verificar4D).ScriptBlock.ToString().Replace("(Join-Path " + '$bin' + " 'pg_isready.exe')","(Join-Path " + '$clientes' + " 'pg_isready.exe')")
Set-Item -Path Function:Verificar4D -Value ([ScriptBlock]::Create($verificar))
if ((Pg4D postgres @('--version')) -notmatch 'PostgreSQL\) 17\.') { throw 'PostgreSQL 17 requerido' }
function Canonizar-Volcado3D3([string]$volcado) {
    # La reactivacion del usuario sintetico puede mover su tupla. Ordenar solo las filas de cada COPY.
    [regex]::Replace($volcado, '(?ms)(^COPY [^\n]* FROM stdin;\n)(.*?)(^\\\.$)', {
        param($bloque)
        [string[]]$filas=$bloque.Groups[2].Value.TrimEnd([char]10).Split([char]10,
            [StringSplitOptions]::RemoveEmptyEntries)
        [Array]::Sort($filas,[StringComparer]::Ordinal)
        $datos=if ($filas.Count) { ($filas -join "`n") + "`n" } else { '' }
        $bloque.Groups[1].Value + $datos + $bloque.Groups[3].Value
    })
}
function Crear-CertificadoLocal3D3([string]$nombre) {
    $ssl=Join-Path $env:LOCALAPPDATA 'Programs/Git/usr/bin/openssl.exe'
    $sslConf=Join-Path $raiz 'tls.cnf'
    @'
[req]
distinguished_name=dn
[dn]
CN=127.0.0.1
'@ | Set-Content -LiteralPath $sslConf -Encoding ascii
    $argumentos='req -config "'+$sslConf+'" -x509 -newkey rsa:2048 -sha256 -nodes -days 1 -subj /CN=127.0.0.1'
    $argumentos+=' -addext subjectAltName=IP:127.0.0.1 -addext basicConstraints=critical,CA:TRUE'
    $argumentos+=' -keyout "'+(Join-Path $raiz "$nombre.key")+'" -out "'+(Join-Path $raiz "$nombre.crt")+'"'
    $tls=Start-Process -FilePath $ssl -WindowStyle Hidden -PassThru -Wait -ArgumentList $argumentos `
        -RedirectStandardError (Join-Path $raiz "$nombre.err") -RedirectStandardOutput (Join-Path $raiz "$nombre.out")
    if ($tls.ExitCode -or !(Test-Path -LiteralPath (Join-Path $raiz "$nombre.crt"))) {
        throw 'Certificado temporal no generado'
    }
}
$claveAdmin=[guid]::NewGuid().ToString('N')
$anterior=$env:PGPASSWORD
$opciones=$env:PGOPTIONS
$previas=@{}
foreach ($variable in 'LEGACY_3B2_TEST_PASSWORD','LEGACY_3D3_AUTH_PASSWORD','LEGACY_3D3_FIXTURE_PASSWORD',
        'LEGACY_3D3_USER_PASSWORD','LEGACY_3D3_ROOT','LEGACY_3D3_PSQL','LEGACY_3D3_BROWSER_SCRIPT',
        'LEGACY_PREPARACION_API_LAB_MARKER','LEGACY_3D3_URL','LEGACY_PREPARACION_DB_PASSWORD',
        'POSTGRES_PASSWORD','JAVA_HOME') {
    $previas[$variable]=[Environment]::GetEnvironmentVariable($variable)
}
$env:PGOPTIONS=$null
$env:PGPASSWORD=$claveAdmin
$origen=Nuevo-Nodo4D 'cluster'
$pass=Join-Path $raiz 'inicio.pass'
$correcto=$false
try {
    [IO.File]::WriteAllText($pass,$claveAdmin)
    Pg4D initdb @('-D',$origen.dir,'-U','legacy_fixture','--encoding=UTF8','--locale=C','--auth=scram-sha-256',"--pwfile=$pass") | Out-Null
    Remove-Item -LiteralPath $pass -Force
    Crear-CertificadoLocal3D3 'tls'
    Crear-CertificadoLocal3D3 'tls-falsa'
    Copy-Item -LiteralPath (Join-Path $raiz 'tls.crt') -Destination (Join-Path $origen.dir 'server.crt')
    Copy-Item -LiteralPath (Join-Path $raiz 'tls.key') -Destination (Join-Path $origen.dir 'server.key')
    Add-Content -LiteralPath (Join-Path $origen.dir 'postgresql.conf') -Value 'ssl = on'
    Iniciar4D $origen 'origen-regresion' | Out-Null
    Verificar4D $origen 'postgres'
    function Crear-Base4D {
        Pg4D createdb ((Conexion4D $origen 'legacy_fixture')+@($Base))
        Verificar4D $origen
        foreach ($sql in 'database/DB_judicial.sql','database/migrations/003_solicitudes_presentacion.sql',
                'database/migrations/008_marcas_historicas_nullable.sql','database/migrations/009_legacy_preparacion_financiera.sql') {
            Ejecutar-Script4D $origen (Resolve-Path -LiteralPath $sql).Path
        }
    }
    $env:LEGACY_3B2_TEST_PASSWORD=[guid]::NewGuid().ToString('N')
    Consulta4D $origen "CREATE ROLE legacy_writer LOGIN PASSWORD '$env:LEGACY_3B2_TEST_PASSWORD'" 'legacy_fixture' $claveAdmin 'postgres' | Out-Null
    $e2e="legacy3d1_$token"
    $env:LEGACY_3D3_AUTH_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:POSTGRES_PASSWORD=$env:LEGACY_3D3_AUTH_PASSWORD
    $env:LEGACY_PREPARACION_DB_PASSWORD=$env:LEGACY_3B2_TEST_PASSWORD
    $env:LEGACY_3D3_FIXTURE_PASSWORD=$claveAdmin
    $env:LEGACY_3D3_USER_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:LEGACY_3D3_ROOT=$raiz
    $env:LEGACY_3D3_PSQL=Join-Path $clientes 'psql.exe'
    $env:LEGACY_3D3_BROWSER_SCRIPT=(Resolve-Path -LiteralPath 'database/tests/legacy_3d3_navegador.mjs').Path
    $env:LEGACY_PREPARACION_API_LAB_MARKER=[guid]::NewGuid().ToString()
    $env:JAVA_HOME='C:/Program Files/Java/jdk-25.0.5.0.3'

    $Base=$e2e
    Crear-Base4D
    Ejecutar-Script4D $origen (Resolve-Path 'database/migrations/010_legacy_disposicion_suspensiones.sql').Path
    Ejecutar-Script4D $origen (Resolve-Path 'database/migrations/011_legacy_evidencia_disposicion.sql').Path
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/legacy_3d1_api.sql').Path @('-v',"testigo=$env:LEGACY_PREPARACION_API_LAB_MARKER")
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/legacy_3d5_conexion_dual.sql').Path
    Ejecutar-Script4D $origen (Resolve-Path 'database/proposals/012_legacy_bloqueo_lote.sql').Path @('-v',"testigo=$env:LEGACY_PREPARACION_API_LAB_MARKER")
    $env:LEGACY_3D3_URL="jdbc:postgresql://127.0.0.1:$($origen.puerto)/$e2e"
    $hashSource=Join-Path $raiz 'HashLab.java'
    @'
class HashLab {
  public static void main(String[] args) {
    var value=System.getenv("LEGACY_3D3_USER_PASSWORD");
    System.out.println(org.springframework.security.crypto.bcrypt.BCrypt.hashpw(value,
      org.springframework.security.crypto.bcrypt.BCrypt.gensalt()));
  }
}
'@ | Set-Content -LiteralPath $hashSource -Encoding ascii
    $crypto=(Get-ChildItem "$env:USERPROFILE/.m2/repository/org/springframework/security/spring-security-crypto" -Recurse -Filter 'spring-security-crypto-7.1.2.jar' | Select-Object -First 1).FullName
    $hash=& (Join-Path $env:JAVA_HOME 'bin/java.exe') -cp $crypto $hashSource
    if ($LASTEXITCODE -or $hash -notmatch '^\$2[aby]?\$') { throw 'No se pudo generar credencial sintetica bcrypt' }
    Remove-Item -LiteralPath $hashSource -Force
    $roles=Join-Path $raiz 'roles.sql'
    @"
CREATE ROLE legacy_auth LOGIN PASSWORD '$env:LEGACY_3D3_AUTH_PASSWORD' NOSUPERUSER NOCREATEROLE NOCREATEDB NOREPLICATION NOBYPASSRLS;
GRANT SELECT ON public.usuarios,public.roles,public.sucursales,public.casos,public.demandados,public.actuaciones TO legacy_auth;
GRANT UPDATE (nombre) ON public.usuarios TO legacy_auth;
UPDATE public.usuarios SET contrasena_hash='$hash';
INSERT INTO public.sucursales(codigo,nombre) VALUES ('SINT-33','Sucursal sintetica de laboratorio');
UPDATE public.usuarios SET sucursal_id=(SELECT id FROM sucursales WHERE codigo='SINT-33')
WHERE correo='tres@example.test';
"@ | Set-Content -LiteralPath $roles -Encoding ascii
    Ejecutar-Script4D $origen $roles
    Remove-Item -LiteralPath $roles -Force
    $minimos=Consulta4D $origen "SELECT session_user,has_column_privilege('usuarios','nombre','UPDATE'),has_column_privilege('usuarios','id','UPDATE'),has_table_privilege('legacy_lote','INSERT'),has_table_privilege('casos','UPDATE')" 'legacy_auth' $env:LEGACY_3D3_AUTH_PASSWORD
    if ($minimos -ne 'legacy_auth|t|f|f|f') { throw 'Privilegios inesperados de autenticacion' }
    $writer=Consulta4D $origen "SELECT session_user,has_any_column_privilege('usuarios','UPDATE'),has_table_privilege('legacy_lote','INSERT'),has_table_privilege('casos','UPDATE'),has_sequence_privilege(pg_get_serial_sequence('casos','id'),'USAGE,UPDATE')" 'legacy_writer' $env:LEGACY_3B2_TEST_PASSWORD
    if ($writer -ne 'legacy_writer|f|t|f|f') { throw 'Privilegios inesperados de preparacion' }
    'Permisos verificados: autenticacion UPDATE solo usuarios.nombre; escritor inserta Legacy y carece de escritura judicial.'
    $baselineE2e=Volcado-Judicial4D $origen

    $proyecto=(New-Item -ItemType Directory -Path (Join-Path $raiz 'maven/backend') -Force).FullName
    Copy-Item -LiteralPath 'backend/pom.xml','backend/src' -Destination $proyecto -Recurse
    Copy-Item -LiteralPath 'database' -Destination (Split-Path -Parent $proyecto) -Recurse
    $m=Get-ChildItem "$env:USERPROFILE/.m2/wrapper/dists/apache-maven-3.10.0-bin" -Recurse -Filter mvn.cmd | Select-Object -First 1
    $junit=(New-Item -ItemType Directory -Path (Join-Path $raiz 'junit')).FullName
    $pruebas=if ($BloqueoPropuesto) { 'LegacyBloqueoLoteLabTests,LegacyNavegadorLabTests,LegacyImportTests,LegacyPreviewTests,LegacyPreparacionApiConfigTests' }
        else { 'LegacyNavegadorLabTests' }
    if ($deriva) { $pruebas+=',LegacyBloqueoDerivaLabTests' }
    $mavenArgs=@('-o',"-Dmaven.repo.local=$env:USERPROFILE/.m2/repository","-DargLine=-Djava.io.tmpdir=`"$junit`"",
        '-Dspring.devtools.add-properties=false','-Dlogging.level.root=WARN',"-Dtest=$pruebas",'verify')
    if ($BloqueoPropuesto) { $mavenArgs+=@('-Dlegacy.3d6.bloqueo=true') }
    if ($deriva) { $mavenArgs+=@('-Dlegacy.3e1.deriva=true') }
    if ($revocacion) { $mavenArgs+=@('-Dlegacy.3e3.revocacion=true') }
    Push-Location -LiteralPath $proyecto
    try {
        & $m.FullName @mavenArgs
        if ($LASTEXITCODE -ne 0) { throw 'Maven verify fallo' }
        if ($deriva -or $revocacion) {
            # Chrome requiere una base inicialmente vacía. Ejecutar HTTP después de ese flujo.
            $httpArgs=@($mavenArgs | Where-Object { $_ -ne 'verify' -and $_ -notlike '-Dtest=*' })
            $httpArgs+=@("-Dlegacy.http.test.jdbc=$env:LEGACY_3D3_URL",'-Dtest=LegacyPreparacionHttpTests','test')
            & $m.FullName @httpArgs
            if ($LASTEXITCODE -ne 0) { throw 'Regresion HTTP de preparacion fallo' }
        }
    } finally { Pop-Location }
    $Base=$e2e
    $posterior=Volcado-Judicial4D $origen
    if ((Canonizar-Volcado3D3 $posterior) -cne (Canonizar-Volcado3D3 $baselineE2e)) {
        throw 'Flujo Chrome altero contenido, esquema o secuencias judiciales'
    }
    if ($posterior -cne $baselineE2e) { 'Diferencia de orden fisico de filas, sin cambios de contenido.' }
    'Chrome: contenido, esquema y secuencias judiciales identicos tras autenticar y guardar.'
    $jar=Get-ChildItem (Join-Path $proyecto 'target') -Filter '*.jar' | Select-Object -First 1
    if (!$jar) { throw 'JAR verificado ausente' }
    $contenido=& (Join-Path $env:JAVA_HOME 'bin/jar.exe') tf $jar.FullName
    if ($LASTEXITCODE -ne 0 -or ($contenido | Select-String 'LegacyPurga|LegacyEjecutorRestringido|legacy_3c4[abcd]_|LegacyNavegadorLabTests|LegacyRevocacionLab|LegacyBloqueo(Lote|Deriva)LabTests|012_legacy_bloqueo_lote')) {
        throw 'Ejecutor o fixtures en el JAR operativo'
    }
    'JAR sin ejecutor destructivo ni clases del arnes.'
    $carpetaInformes=if ($revocacion) { 'legacy3e3-reports' }
        elseif ($deriva) { 'legacy3e1-reports' }
        elseif ($BloqueoPropuesto) { 'legacy3d6-reports' }
        elseif ($PruebaJudicial) { 'legacy3d5-regresion-judicial' }
        elseif ((Split-Path -Leaf $raiz).StartsWith('legacy3d5-')) { 'legacy3d5-reports' }
        else { 'legacy3d3-reports' }
    $informes=(New-Item -ItemType Directory -Path (Join-Path $parent $carpetaInformes) -Force).FullName
    Copy-Item (Join-Path $proyecto 'target/surefire-reports/lab.legacy3d3.*Tests.txt') $informes -Force
    if ($BloqueoPropuesto) {
        Copy-Item (Join-Path $proyecto 'target/surefire-reports/*Tests.txt') $informes -Force
    }
    if ($revocacion) {
        $reporte=Join-Path $proyecto 'target/surefire-reports/TEST-lab.legacy3d3.LegacyNavegadorLabTests.xml'
        [xml]$suite=Get-Content -LiteralPath $reporte -Raw -Encoding UTF8
        $salida=($suite.SelectNodes('//system-out') | ForEach-Object { $_.InnerText }) -join "`n"
        if ($salida -match 'SINT-3E3-') { throw 'Se detectaron valores de filas en el log del ensayo' }
        $lineas=@($salida -split "`r?`n" | Where-Object { $_ -match '^3E\.3 (control|orden)' })
        if ($lineas.Count -ne 8) { throw 'Evidencia incompleta de la ventana de revocacion' }
        $lineas | Set-Content -LiteralPath (Join-Path $informes 'revocacion.txt') -Encoding UTF8
    }
    Copy-Item -LiteralPath (Join-Path $raiz 'navegador-preparacion.log'),(Join-Path $raiz 'navegador-dev.log') -Destination $informes -Force
    if ($PruebaJudicial) {
        # Las escrituras judiciales deliberadas se prueban solo después del cotejo de aislamiento.
        Consulta4D $origen @'
GRANT SELECT, INSERT ON public.auditoria TO legacy_auth;
GRANT INSERT, UPDATE ON public.roles,public.sucursales,public.casos TO legacy_auth;
GRANT SELECT, INSERT, UPDATE ON public.correlativos_sucursal TO legacy_auth;
GRANT INSERT ON public.usuarios TO legacy_auth;
GRANT UPDATE (version,correo,contrasena_hash,rol_id,sucursal_id,activo) ON public.usuarios TO legacy_auth;
GRANT USAGE ON SEQUENCE public.auditoria_id_seq,public.roles_id_seq,public.sucursales_id_seq,
    public.casos_id_seq,public.usuarios_id_seq TO legacy_auth;
'@ | Out-Null
        $judicialArgs=@($mavenArgs | Where-Object { $_ -ne 'verify' -and $_ -notlike '-Dtest=*' })
        $judicialArgs+=@('-Dlegacy.3d5.judicial=true',
            '-Dtest=LegacyNavegadorLabTests,CasoServiceTests,ActuacionServiceTests,DemandadoServiceTests,UltimoAdminServiceTests','test')
        Push-Location -LiteralPath $proyecto
        try {
            & $m.FullName @judicialArgs
            if ($LASTEXITCODE -ne 0) { throw 'Regresion judicial en navegador fallo' }
        } finally { Pop-Location }
        Copy-Item -LiteralPath (Join-Path $raiz 'navegador-judicial.log') -Destination $informes -Force
        Copy-Item (Join-Path $proyecto 'target/surefire-reports/com.ffdl.webjudicial.auth.*Tests.txt') $informes -Force
    }
    $correcto=$true
} finally {
    if ((Test-Path -LiteralPath (Join-Path $origen.dir 'postmaster.pid'))) { Detener4D $origen }
    if (Test-Path -LiteralPath $pass) { Remove-Item -LiteralPath $pass -Force }
    $env:PGPASSWORD=$anterior
    $env:PGOPTIONS=$opciones
    foreach ($variable in $previas.Keys) { [Environment]::SetEnvironmentVariable($variable,$previas[$variable]) }
    if ($correcto) {
        $check=(Resolve-Path -LiteralPath $raiz).ProviderPath
        $activos=@(Get-ChildItem -LiteralPath $check -Directory | Where-Object {
            Test-Path -LiteralPath (Join-Path $_.FullName 'postmaster.pid') })
        if ($check -cne $raiz -or (Split-Path -Parent $check) -cne $parent -or $activos.Count) {
            throw 'Ruta o procesos no autorizan limpieza'
        }
        [IO.Directory]::Delete(('\\?\' + $check),$true)
        if (Test-Path -LiteralPath $raiz) { throw 'No se retiro el laboratorio' }
        'Recursos temporales retirados.'
    }
}
