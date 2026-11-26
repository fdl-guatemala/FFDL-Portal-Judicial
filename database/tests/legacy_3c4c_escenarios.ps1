# Fase de origen de 3C.4C, ejecutada con el contexto verificado del arnes de restauracion.
$rutaModulo4C = (Resolve-Path -LiteralPath 'database/tests/legacy_3c4c_publicador.ps1').Path
. ([ScriptBlock]::Create([IO.File]::ReadAllText($rutaModulo4C)))
$controlCobertura = Join-Path $custodia 'cobertura-origen.json'
$diagnostico4C = [pscustomobject]@{ rollbacks=0; pendientesSinRecibo=0; pendientesConRecibo=0; bloqueoSinOrigen=0 }

function Eventos-Fuente4C {
    Eventos-Outbox4C $bin $PuertoOrigen $Base $secretoPublicador
}
function Publicar-Fuente4C($Evento,[string]$Destino=$registro,[switch]$Corte) {
    Publicar-Evento4C $bin $PuertoOrigen $Base $secretoPublicador $Destino $flujo $claveRecibos $Evento -CorteAntesDelAcuse:$Corte
}
function Comprobar-Rollback4C($PrimerLote) {
    $env:PGPASSWORD = $secretOrig
    $estado = QueryLab $PuertoOrigen 'legacy_fixture' $Base "SELECT (SELECT count(*) FROM public.legacy_lote WHERE id='$($PrimerLote.lote)'), (SELECT count(*) FROM public.legacy_operacion_origen o JOIN public.legacy_analisis a ON a.id=o.analisis_id WHERE a.lote_id='$($PrimerLote.lote)'), (SELECT count(*) FROM public.legacy_evidencia_disposicion WHERE clave_ejecucion='$($PrimerLote.clave)'), (SELECT count(*) FROM legacy_4c.outbox WHERE clave_ejecucion='$($PrimerLote.clave)')"
    if ($estado -ne '1|1|0|0') { throw 'OUTBOX_ROLLBACK_INCOMPLETO' }
    $diagnostico4C.rollbacks++
}
function Reiniciar-Publicadores4C($Evento) {
    $jobs = @()
    try {
        foreach ($intento in 1..2) {
            $jobs += Start-Job -ScriptBlock {
                param($modulo,$publicador,$bin,$puerto,$base,$secreto,$ruta,$flujo,$clave,$json)
                $ErrorActionPreference='Stop'
                . ([ScriptBlock]::Create([IO.File]::ReadAllText($modulo)))
                . ([ScriptBlock]::Create([IO.File]::ReadAllText($publicador)))
                $evento = $json | ConvertFrom-Json
                $vigente = @(Eventos-Outbox4C $bin $puerto $base $secreto | Where-Object evento_id -ceq $evento.evento_id)
                if ($vigente.Count -ne 1) { throw 'OUTBOX_NO_ENCONTRADO_AL_REINICIAR' }
                Publicar-Evento4C $bin $puerto $base $secreto $ruta $flujo $clave $vigente[0]
            } -ArgumentList $rutaModulo,$rutaModulo4C,$bin,$PuertoOrigen,$Base,$secretoPublicador,$registro,$flujo,$claveRecibos,($Evento | ConvertTo-Json -Compress)
        }
        $jobs | Wait-Job -Timeout 25 | Out-Null
        if (@($jobs | Where-Object State -ne 'Completed').Count) {
            $jobs | Receive-Job -ErrorAction Continue | Out-Null
            throw 'OUTBOX_PUBLICADORES_CONCURRENTES_FALLARON'
        }
        $acuses = @($jobs | Receive-Job)
        if ($acuses.Count -ne 2 -or $acuses[0] -cne $acuses[1]) { throw 'OUTBOX_ACUSES_CONCURRENTES_DIFIEREN' }
    } finally { $jobs | Remove-Job -Force }
}
function Capturar-Cobertura4C {
    $env:PGPASSWORD = $secretOrig
    # El orden de locks coincide con evidencia -> outbox del trigger. La ventana del ensayo
    # queda cerrada a nuevas purgas cuando se obtiene este conjunto exacto.
    $alcance = ($cohorte | ForEach-Object { "'$($_.lote)'" }) -join ','
    $consulta = @"
BEGIN;
LOCK TABLE public.legacy_evidencia_disposicion IN SHARE MODE;
LOCK TABLE legacy_4c.outbox IN SHARE MODE;
SELECT json_build_object(
    'confirmadas',(SELECT json_agg(clave_ejecucion ORDER BY clave_ejecucion)
                   FROM public.legacy_evidencia_disposicion WHERE lote_ref IN ($alcance)),
    'outbox',(SELECT json_agg(clave_ejecucion ORDER BY clave_ejecucion) FROM legacy_4c.outbox));
COMMIT;
"@
    $salida = @(QueryLab $PuertoOrigen 'legacy_fixture' $Base $consulta | Where-Object { $_.StartsWith('{') })
    if ($salida.Count -ne 1) { throw 'COBERTURA_ORIGEN_NO_CAPTURADA' }
    $estado = $salida[0] | ConvertFrom-Json
    if ($estado.confirmadas.Count -ne $cohorte.Count -or
        ($estado.confirmadas -join '|') -cne ($estado.outbox -join '|')) { throw 'COBERTURA_ORIGEN_INCONSISTENTE' }
    $cuerpo = [ordered]@{flujo=$flujo; claves=@($estado.confirmadas)} | ConvertTo-Json -Compress
    $sobre = [ordered]@{ cuerpo=$cuerpo; mac=(Mac-4B $claveControl 'cobertura-origen-v1' $cuerpo) } | ConvertTo-Json -Compress
    Nuevo-Objeto4B $controlCobertura $sobre
}
function Exigir-Cobertura4C($Recibos) {
    if (!(Test-Path -LiteralPath $controlCobertura -PathType Leaf)) { throw 'COBERTURA_ORIGEN_NO_DISPONIBLE' }
    $sobre = [IO.File]::ReadAllText($controlCobertura) | ConvertFrom-Json
    if ((Mac-4B $claveControl 'cobertura-origen-v1' $sobre.cuerpo) -cne $sobre.mac) { throw 'COBERTURA_ORIGEN_NO_AUTENTICA' }
    $cuerpo = $sobre.cuerpo | ConvertFrom-Json
    if ($cuerpo.flujo -cne $flujo -or $cuerpo.claves.Count -ne $cohorte.Count) { throw 'COBERTURA_ORIGEN_INVALIDA' }
    $claves = @($Recibos | ForEach-Object { $_.recibo.clave_ejecucion } | Sort-Object)
    if (($claves -join '|') -cne ($cuerpo.claves -join '|')) { throw 'COBERTURA_PUBLICACION_INCOMPLETA' }
}
function Obtener-Cobertura4C {
    $sobre = [IO.File]::ReadAllText($controlCobertura) | ConvertFrom-Json
    if ((Mac-4B $claveControl 'cobertura-origen-v1' $sobre.cuerpo) -cne $sobre.mac) { throw 'COBERTURA_ORIGEN_NO_AUTENTICA' }
    $datos = $sobre.cuerpo | ConvertFrom-Json
    if ($datos.flujo -cne $flujo -or $datos.claves.Count -ne $cohorte.Count) { throw 'COBERTURA_ORIGEN_INVALIDA' }
    return $datos.claves
}

# Rollback real de la sentencia por error inducido durante el INSERT del outbox.
$env:PGPASSWORD = $env:LEGACY_4A_EJECUTOR
$primerTramite = $cohorte[0].tramite
$probarRollback = @'
DO $lab$
BEGIN
    PERFORM set_config('legacy_test.fallo_outbox','on',true);
    PERFORM legacy_4a.purgar_tramite('TRAMITE');
    RAISE EXCEPTION 'EL_OUTBOX_NO_FALLO';
EXCEPTION WHEN check_violation THEN
    IF SQLERRM <> 'LAB_OUTBOX_FALLO_INDUCIDO' THEN RAISE; END IF;
END $lab$;
'@
QueryLab $PuertoOrigen 'legacy_4a_ejecutor' $Base ($probarRollback.Replace('TRAMITE',$primerTramite)) | Out-Null
Comprobar-Rollback4C $cohorte[0]
$env:PGPASSWORD = $env:LEGACY_4A_EJECUTOR
# En esta invocacion, evidencia, borrado y evento existen hasta el rollback deliberado.
QueryLab $PuertoOrigen 'legacy_4a_ejecutor' $Base "BEGIN; SELECT legacy_4a.purgar_tramite('$primerTramite'); ROLLBACK;" | Out-Null
Comprobar-Rollback4C $cohorte[0]
$privilegios = @'
DO $lab$
BEGIN
    BEGIN
        PERFORM legacy_4a.purgar_tramite('TRAMITE');
        RAISE EXCEPTION 'PUBLICADOR_PUEDE_PURGAR';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    IF has_any_column_privilege('public.legacy_operacion_origen','SELECT')
       OR has_table_privilege('legacy_4c.outbox','DELETE')
       OR has_any_column_privilege('public.casos','UPDATE')
       OR has_sequence_privilege('public.casos_id_seq','USAGE,UPDATE') THEN
        RAISE EXCEPTION 'PUBLICADOR_PRIVILEGIOS_EXCESIVOS';
    END IF;
END $lab$;
'@
Consultar-Outbox4C $bin $PuertoOrigen $Base $secretoPublicador ($privilegios.Replace('TRAMITE',$primerTramite)) | Out-Null

Purgar-Fuente $cohorte[0]
$primero = @(Eventos-Fuente4C)[0]
if ($primero.estado -ne 'PENDIENTE' -or (Leer-Registro4B $registro $flujo $claveRecibos).Count -ne 0) {
    throw 'OUTBOX_COMMIT_SIN_EVENTO_PENDIENTE'
}
# Durante la escritura, colisionar con un directorio en el destino atomico.
$falloEscritura = (New-Item -ItemType Directory (Join-Path $raiz 'registro-fallo-escritura')).FullName
New-Item -ItemType Directory (Join-Path $falloEscritura '00000001.rec') | Out-Null
try { Publicar-Fuente4C $primero $falloEscritura | Out-Null; throw 'OUTBOX_FALLO_ESCRITURA_NO_INDUCIDO' }
catch [IO.IOException] { }
if (@(Eventos-Fuente4C)[0].estado -ne 'PENDIENTE' -or @(Get-ChildItem -LiteralPath $falloEscritura -Filter '*.tmp').Count) {
    throw 'OUTBOX_FALLO_ESCRITURA_DEJO_ACUSE_O_RESIDUOS'
}
$diagnostico4C.pendientesSinRecibo++
$previo = Publicar-Fuente4C $primero
if ((Publicar-Fuente4C $primero) -cne $previo) { throw 'OUTBOX_REINTENTO_CAMBIO_RECIBO' }
$reescritura = @'
DO $lab$
BEGIN
    UPDATE legacy_4c.outbox SET recibo_hash=repeat('0',64) WHERE clave_ejecucion='CLAVE';
    RAISE EXCEPTION 'SE_MODIFICO_UN_ACUSE';
EXCEPTION WHEN object_not_in_prerequisite_state THEN
    IF SQLERRM <> 'LAB_OUTBOX_CONFIRMACION_INMUTABLE' THEN RAISE; END IF;
END $lab$;
'@
Consultar-Outbox4C $bin $PuertoOrigen $Base $secretoPublicador ($reescritura.Replace('CLAVE',$primero.clave_ejecucion)) | Out-Null

Purgar-Fuente $cohorte[1]
$segundo = @(Eventos-Fuente4C)[1]
Debe-Fallar { Publicar-Fuente4C $segundo -Corte } 'OUTBOX_CORTE_ANTES_DEL_ACUSE_SIMULADO'
if (@(Eventos-Fuente4C)[1].estado -ne 'PENDIENTE' -or (Leer-Registro4B $registro $flujo $claveRecibos).Count -ne 2) {
    throw 'OUTBOX_NO_REPRESENTO_ACUSE_PERDIDO'
}
$diagnostico4C.pendientesConRecibo++
Reiniciar-Publicadores4C $segundo
$dosConfirmadas = @(Eventos-Fuente4C)
if (@($dosConfirmadas | Where-Object estado -ne 'PUBLICADO').Count -ne 0) { throw 'OUTBOX_NO_RECUPERO_ACUSE' }
$controlAnterior = Sellar-Registro4B $registro $flujo $claveRecibos $controles $claveControl 1 @($dosConfirmadas.clave_ejecucion)

Purgar-Fuente $cohorte[2]
$confirmadas = @(Eventos-Fuente4C)
$pendientes = @($confirmadas | Where-Object estado -eq 'PENDIENTE').Count
if ($pendientes -ne 1) { throw 'OUTBOX_FALTA_EL_PENDIENTE_PREVIO_A_PERDIDA' }
Debe-Fallar { Sellar-Registro4B $registro $flujo $claveRecibos $controles $claveControl 2 @($confirmadas.clave_ejecucion) } 'PUBLICACIONES_PENDIENTES'
Capturar-Cobertura4C
