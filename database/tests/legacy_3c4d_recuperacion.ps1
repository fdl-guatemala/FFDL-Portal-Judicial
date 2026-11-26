# Fase PITR y conciliacion, exclusivamente dentro del arnes 3C.4D.
if ((Identificado4D $primario) -or (Identificado4D $replica)) { throw 'Falta aislar los nodos anteriores' }
$ancla=(Get-Content -Raw -LiteralPath $anclaWal | ConvertFrom-Json)
if ($ancla.lsn -cne $punto -or $ancla.segmento -cne $segmento -or
    (Get-FileHash -LiteralPath (Join-Path $archivo $segmento)).Hash -cne $ancla.sha256 -or
    (Test-Path -LiteralPath (Join-Path (Join-Path $respaldo 'pg_wal') $segmento))) {
    throw 'Respaldo o testigo WAL no permite probar la falta de cola'
}
Get-ChildItem -LiteralPath $archivo -File | Where-Object Name -cne $segmento | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $archivoSinCola $_.Name)
}
function Preparar-Pitr4D($nodo,[string]$rutaWal) {
    Clonar4D $respaldo $nodo
    [IO.File]::WriteAllText((Join-Path $nodo.dir 'recovery.signal'),'')
    $ruta=$rutaWal.Replace('\','/')
    [IO.File]::WriteAllText((Join-Path $nodo.dir 'postgresql.auto.conf'),@"
archive_mode = off
restore_command = 'powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "$archivador" "$ruta/%f" "%p" -Restaurar'
recovery_target_name = 'legacy_4d_cobertura'
recovery_target_timeline = '1'
recovery_target_action = 'promote'
"@)
}

Preparar-Pitr4D $incompleto $archivoSinCola
$fallido=Iniciar4D $incompleto 'pitr-falta-wal'
if (!$fallido.WaitForExit(35000)) { throw 'pg_ctl no termino durante la prueba de WAL ausente' }
# pg_ctl puede anunciar conexiones de solo lectura antes de resolver el objetivo de recuperacion.
# El control queda cerrado hasta observar el resultado terminal de PostgreSQL.
$logIncompleto=Join-Path $raiz 'pitr-falta-wal.log'
Esperar4D {
    (Select-String -LiteralPath $logIncompleto -Pattern 'recovery ended before configured recovery target was reached') -and
    !(Test-Path -LiteralPath (Join-Path $incompleto.dir 'postmaster.pid'))
} 'La ausencia del WAL objetivo no se detecto como fallo de recuperacion' 35
$medidas.pitr_sin_cola_bloqueado=$true

$cronometro.Restart()
Preparar-Pitr4D $pitr $archivo
Iniciar4D $pitr 'pitr-completo' | Out-Null
Verificar4D $pitr
Esperar4D { (Consulta4D $pitr 'SELECT pg_is_in_recovery()') -eq 'f' } 'PITR completo no promovido'
$medidas.pitr_ms=$cronometro.ElapsedMilliseconds
$medidas.timeline_pitr=(Consulta4D $pitr 'SELECT pg_walfile_name(pg_current_wal_lsn())').Substring(0,8)
$reportePitr=Join-Path $raiz 'pitr-completo.log'
if (!(Select-String -LiteralPath $reportePitr -Pattern 'recovery stopping at restore point "legacy_4d_cobertura"') -or
    (Consulta4D $pitr "SELECT pg_last_wal_replay_lsn() >= '$punto'::pg_lsn") -ne 't') {
    throw 'PITR no acredita el objetivo WAL'
}
foreach ($item in $cohorte) {
    if ((Estado-Lote4D $pitr $item) -ne '0|1|1') { throw 'PITR sin cobertura de contenido, evidencia u outbox' }
}
$persistidos=@(Eventos-Outbox4C $bin $pitr.puerto $Base $clavePublicador)
$parciales=Verificar-Registro4B $registro $flujo $macRecibo $sellos $macSello $anclaParcial
if ($parciales.Count -ne 2 -or $persistidos.Count -ne 4 -or
    @($persistidos | Where-Object estado -eq 'PENDIENTE').Count -ne 3) { throw 'Estados de recuperacion inesperados' }
$bloqueado=$false
try {
    Sellar-Registro4B $registro $flujo $macRecibo $sellos $macSello 2 @($persistidos.clave_ejecucion) | Out-Null
} catch {
    if ($_.Exception.Message -cne 'PUBLICACIONES_PENDIENTES') { throw }
    $bloqueado=$true
}
if (!$bloqueado) { throw 'Se sello una cobertura parcial' }

foreach ($evento in $persistidos) {
    $pub=Publicar-Evento4C $bin $pitr.puerto $Base $clavePublicador $registro $flujo $macRecibo $evento
    if (!$pub) { throw 'Publicacion tras PITR sin acuse' }
}
$eventosFinales=@(Eventos-Outbox4C $bin $pitr.puerto $Base $clavePublicador)
$externos=Leer-Registro4B $registro $flujo $macRecibo
foreach ($evento in $eventosFinales) {
    $pareja=@($externos | Where-Object { $_.recibo.clave_ejecucion -ceq $evento.clave_ejecucion })
    if ($pareja.Count -ne 1 -or $evento.estado -cne 'PUBLICADO' -or $pareja[0].hash -cne $evento.recibo_hash) {
        throw 'Acuse no verificado antes de confirmar cobertura'
    }
}
$esperadas=@($cohorte.clave | Sort-Object)
if (($esperadas -join '|') -ne ((@($eventosFinales.clave_ejecucion | Sort-Object)) -join '|')) {
    throw 'El conjunto recuperado no cubre el ensayo'
}
$final=Sellar-Registro4B $registro $flujo $macRecibo $sellos $macSello 2 $esperadas
Nuevo-Objeto4B (Join-Path $custodia 'ultimo-control.json') ($final | ConvertTo-Json -Compress)
$confirmados=Verificar-Registro4B $registro $flujo $macRecibo $sellos $macSello $final
if ($confirmados.Count -ne 4 -or (Volcado-Judicial4D $pitr) -cne $judicial) {
    throw 'Conciliacion o proteccion judicial incompleta'
}
$medidas.outbox_confirmados=$eventosFinales.Count
$medidas.recibos_autenticados=$confirmados.Count
$medidas.punto_control=$final.generacion
$medidas | ConvertTo-Json -Compress
'PITR verificado. Cuatro disposiciones conciliadas, incluidas la asincrona y la que carecio de respuesta al cliente.'
