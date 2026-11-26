param([Parameter(Mandatory)][string]$Directorio)
$ErrorActionPreference='Stop'
$raiz=(Resolve-Path -LiteralPath $Directorio).ProviderPath
$parent=(Resolve-Path -LiteralPath 'backend/target').ProviderPath
if ((Split-Path -Parent $raiz) -cne $parent -or (Split-Path -Leaf $raiz) -cnotmatch '^legacy3c4d-pg-[a-f0-9]{12}$' -or
    ((Get-Item -LiteralPath $raiz).Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw 'Ruta temporal no autorizada' }
$token=(Split-Path -Leaf $raiz).Substring('legacy3c4d-pg-'.Length)
$bin=Join-Path $raiz 'pgsql/bin'
if ((Test-Path -LiteralPath (Join-Path $raiz 'cluster')) -or !(Test-Path -LiteralPath (Join-Path $bin 'postgres.exe'))) {
    throw 'El directorio requiere binarios portatiles y ningun cluster anterior'
}
. ([ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_nodos.ps1')))
if ((Pg4D postgres @('--version')) -notmatch 'PostgreSQL\) 17\.') { throw 'PostgreSQL 17 requerido' }
$claveAdmin=[guid]::NewGuid().ToString('N')
$anterior=$env:PGPASSWORD
$opciones=$env:PGOPTIONS
$env:PGOPTIONS=$null
$env:PGPASSWORD=$claveAdmin
$origen=Nuevo-Nodo4D 'cluster'
$pass=Join-Path $raiz 'inicio.pass'
$correcto=$false
try {
    [IO.File]::WriteAllText($pass,$claveAdmin)
    Pg4D initdb @('-D',$origen.dir,'-U','legacy_fixture','--encoding=UTF8','--locale=C','--auth=scram-sha-256',"--pwfile=$pass") | Out-Null
    Remove-Item -LiteralPath $pass -Force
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
    $Base="legacy3b1_$token"
    Crear-Base4D
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/009_legacy_preparacion_financiera_test.sql').Path
    $Base="legacy3b3_$token"
    Crear-Base4D
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/legacy_3b3_fallos.sql').Path
    Ejecutar-Script4D $origen (Resolve-Path 'database/migrations/010_legacy_disposicion_suspensiones.sql').Path
    $regresion="legacy3c1_$token"
    Consulta4D $origen "ALTER DATABASE $Base RENAME TO $regresion" 'legacy_fixture' $claveAdmin 'postgres' | Out-Null
    $Base=$regresion
    Verificar4D $origen
    $env:LEGACY_3B2_TEST_PASSWORD=[guid]::NewGuid().ToString('N')
    $semilla=Join-Path $raiz 'regresion-seed.sql'
    @"
CREATE ROLE legacy_writer LOGIN PASSWORD '$env:LEGACY_3B2_TEST_PASSWORD';
INSERT INTO public.usuarios(nombre,correo,contrasena_hash,rol_id,activo)
SELECT 'Sintetico',x.correo,'sin-autenticacion',r.id,x.activo
FROM (VALUES (1,'uno@example.test','Admin',true),(2,'dos@example.test','Admin',true),
             (3,'tres@example.test','Auditoria',true),(4,'cuatro@example.test','Admin',false)) x(orden,correo,rol,activo)
JOIN public.roles r ON r.nombre=x.rol ORDER BY x.orden;
GRANT SELECT (id,activo,rol_id) ON public.usuarios TO legacy_writer;
GRANT SELECT (id,nombre) ON public.roles TO legacy_writer;
GRANT SELECT, INSERT ON public.legacy_lote,public.legacy_analisis,public.legacy_operacion_origen,
  public.legacy_incidencia,public.legacy_revision,public.legacy_evento TO legacy_writer;
GRANT UPDATE(id,retener_hasta) ON public.legacy_lote TO legacy_writer;
GRANT USAGE ON SEQUENCE public.legacy_analisis_id_seq,public.legacy_incidencia_id_seq,public.legacy_evento_id_seq TO legacy_writer;
GRANT SELECT, INSERT, UPDATE ON public.legacy_disposicion,public.legacy_suspension,public.legacy_disposicion_evento TO legacy_writer;
-- El ensayo histórico comparte un rol para guardar y disponer. Este selector invocador
-- conserva ese fixture sin usar el módulo HTTP ni la función privilegiada de 012.
CREATE SCHEMA legacy_privado;
REVOKE ALL ON SCHEMA legacy_privado FROM PUBLIC;
CREATE FUNCTION legacy_privado.bloquear_lote_excel(actor integer, huella bytea)
RETURNS TABLE (id uuid, estado varchar, retener_hasta timestamptz)
LANGUAGE sql SECURITY INVOKER SET search_path=pg_catalog,pg_temp AS 'SELECT l.id,l.estado,l.retener_hasta
    FROM public.legacy_lote l WHERE l.propietario_id=actor AND l.fuente=''EXCEL'' AND l.sha256=huella FOR UPDATE OF l';
REVOKE EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea) FROM PUBLIC;
GRANT USAGE ON SCHEMA legacy_privado TO legacy_writer;
GRANT EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea) TO legacy_writer;
CREATE TRIGGER legacy_test_fallo BEFORE INSERT ON public.legacy_disposicion_evento
    FOR EACH ROW EXECUTE FUNCTION legacy_test.fallar_insercion();
"@ | Set-Content -LiteralPath $semilla -Encoding ascii
    Ejecutar-Script4D $origen $semilla
    Remove-Item -LiteralPath $semilla -Force
    $baselineReg=Volcado-Judicial4D $origen

    $purga="legacy3c3a_$token"
    $Base=$purga
    Crear-Base4D
    Ejecutar-Script4D $origen (Resolve-Path 'database/migrations/010_legacy_disposicion_suspensiones.sql').Path
    Ejecutar-Script4D $origen (Resolve-Path 'database/migrations/011_legacy_evidencia_disposicion.sql').Path
    $env:LEGACY_PURGA_EJECUTOR_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:LEGACY_PURGA_FIXTURE_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:LEGACY_PURGA_TESTIGO=[guid]::NewGuid().ToString()
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/legacy_3c3a_purga.sql').Path @('-v',"testigo=$env:LEGACY_PURGA_TESTIGO",
        '-v',"password_ejecutor=$env:LEGACY_PURGA_EJECUTOR_PASSWORD",'-v',"password_fixture=$env:LEGACY_PURGA_FIXTURE_PASSWORD")
    $env:LEGACY_EVALUADOR_PASSWORD=[guid]::NewGuid().ToString('N')
    $env:LEGACY_EVAL_SIN_PERMISOS_PASSWORD=[guid]::NewGuid().ToString('N')
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/legacy_3c3c_evaluacion.sql').Path @(
        '-v',"password_evaluador=$env:LEGACY_EVALUADOR_PASSWORD",'-v',"password_sin_permisos=$env:LEGACY_EVAL_SIN_PERMISOS_PASSWORD")
    $env:LEGACY_4A_APP=[guid]::NewGuid().ToString('N')
    $env:LEGACY_4A_EJECUTOR=[guid]::NewGuid().ToString('N')
    Ejecutar-Script4D $origen (Resolve-Path 'database/tests/legacy_3c4a_ejecutor.sql').Path @(
        '-v',"password_app=$env:LEGACY_4A_APP",'-v',"password_invocador=$env:LEGACY_4A_EJECUTOR")
    $baselinePurga=Volcado-Judicial4D $origen

    $env:JAVA_HOME='C:/Program Files/Java/jdk-25.0.5.0.3'
    $proyecto=(New-Item -ItemType Directory -Path (Join-Path $raiz 'maven/backend') -Force).FullName
    Copy-Item -LiteralPath 'backend/pom.xml','backend/src' -Destination $proyecto -Recurse
    Copy-Item -LiteralPath 'database' -Destination (Split-Path -Parent $proyecto) -Recurse
    $m=Get-ChildItem "$env:USERPROFILE/.m2/wrapper/dists/apache-maven-3.10.0-bin" -Recurse -Filter mvn.cmd | Select-Object -First 1
    $junit=(New-Item -ItemType Directory -Path (Join-Path $raiz 'junit')).FullName
    $mavenArgs=@('-o',"-Dmaven.repo.local=$env:USERPROFILE/.m2/repository","-DargLine=-Djava.io.tmpdir=`"$junit`"",
        "-Dlegacy.test.jdbc=jdbc:postgresql://127.0.0.1:$($origen.puerto)/$regresion",'-Dlegacy.test.disposicion=true',
        "-Dlegacy.purga.jdbc=jdbc:postgresql://127.0.0.1:$($origen.puerto)/$purga",'-Dlegacy.ejecutor.laboratorio=true',
        '-Dtest=LegacyImportTests,LegacyPreviewTests,LegacyPreparacionTests,LegacyPurgaTests,LegacyEvaluacionDisposicionConfigTests,LegacyEvaluacionDisposicionTests,LegacyEjecutorRestringidoTests','verify')
    Push-Location -LiteralPath $proyecto
    try {
        & $m.FullName @mavenArgs
        if ($LASTEXITCODE -ne 0) { throw 'Maven verify fallo' }
    } finally { Pop-Location }
    $Base=$regresion
    if ((Volcado-Judicial4D $origen) -cne $baselineReg) { throw 'Regresion modifico tablas o secuencias judiciales' }
    $Base=$purga
    if ((Volcado-Judicial4D $origen) -cne $baselinePurga) { throw 'Pruebas del ejecutor modificaron datos judiciales' }
    $jar=Get-ChildItem (Join-Path $proyecto 'target') -Filter '*.jar' | Select-Object -First 1
    if (!$jar) { throw 'JAR verificado ausente' }
    $contenido=& (Join-Path $env:JAVA_HOME 'bin/jar.exe') tf $jar.FullName
    if ($LASTEXITCODE -ne 0 -or ($contenido | Select-String 'LegacyPurga|LegacyEjecutorRestringido|legacy_3c4[abcd]_')) {
        throw 'Ejecutor o fixtures en el JAR operativo'
    }
    'JAR sin ejecutor destructivo; volcados judiciales de regresion identicos.'
    $informes=(New-Item -ItemType Directory -Path (Join-Path $parent 'legacy3c4d-reports') -Force).FullName
    Copy-Item (Join-Path $proyecto 'target/surefire-reports/com.ffdl.webjudicial.legacy.*Tests.txt') $informes -Force
    $ensayo=[ScriptBlock]::Create((Get-Content -Raw -LiteralPath 'database/tests/legacy_3c4d_replicacion.ps1'))
    & $ensayo -Directorio $raiz -Base $purga -PuertoOrigen $origen.puerto |
        Tee-Object -FilePath (Join-Path $informes 'replicacion.txt')
    $correcto=$true
} finally {
    if ((Test-Path -LiteralPath (Join-Path $origen.dir 'postmaster.pid'))) { Detener4D $origen }
    if (Test-Path -LiteralPath $pass) { Remove-Item -LiteralPath $pass -Force }
    $env:PGPASSWORD=$anterior
    $env:PGOPTIONS=$opciones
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
