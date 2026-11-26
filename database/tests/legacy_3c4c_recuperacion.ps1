# La base restaurada ya contiene los tres lotes; el origen sigue detenido.
$anclaAnterior = $controlAnterior
$parciales = Verificar-Registro4B $registro $flujo $claveRecibos $controles $claveControl $anclaAnterior
if ($parciales.Count -ne 2 -or (Test-Path -LiteralPath (Join-Path $clusterOrigen 'postmaster.pid'))) {
    throw 'OUTBOX_FUENTE_NO_AISLADA'
}
# La cadena y el sello antiguos son validos. Su cobertura es insuficiente.
Debe-Fallar { Exigir-Cobertura4C $parciales } 'COBERTURA_PUBLICACION_INCOMPLETA'
$diagnostico4C.bloqueoSinOrigen++
foreach ($item in $cohorte) {
    if ((ContenidoVisible $puerto 'legacy_rec_fixture' $item.lote) -ne 't') { throw 'OUTBOX_RESTAURACION_INCOMPLETA' }
}

# Simular que vuelven a estar disponibles los datos persistidos del origen.
# No se elimina el directorio original ni se presupone que un respaldo antiguo cubra el COMMIT.
$env:PGPASSWORD=$secretOrig
$logReinicio=Join-Path $raiz 'origen-reinicio.log'
$reinicio=Start-Process -WindowStyle Hidden -PassThru -FilePath (Join-Path $bin 'pg_ctl.exe') -ArgumentList "-D `"$clusterOrigen`" -l `"$logReinicio`" -o `"-h 127.0.0.1 -p $PuertoOrigen`" -w start" -RedirectStandardOutput (Join-Path $raiz 'origen-reinicio.out') -RedirectStandardError (Join-Path $raiz 'origen-reinicio.err')
$listoOrigen=$false
for ($i=0;$i -lt 60;$i++) {
    if (OrigenIdentificado) {
        & (Join-Path $bin 'pg_isready.exe') -q -h 127.0.0.1 -p $PuertoOrigen -d postgres
        if ($LASTEXITCODE -eq 0) { $listoOrigen=$true; break }
    }
    $reinicio.Refresh()
    if ($reinicio.HasExited -and $reinicio.ExitCode -ne 0) { break }
    Start-Sleep -Milliseconds 250
}
if (!$listoOrigen) { throw 'OUTBOX_ORIGEN_NO_REINICIADO' }
VerificarInstancia $PuertoOrigen 'legacy_fixture' $Base $clusterOrigen
$recuperados = @(Eventos-Fuente4C)
$pendienteRecuperado = @($recuperados | Where-Object estado -eq 'PENDIENTE')
if ($recuperados.Count -ne 3 -or $pendienteRecuperado.Count -ne 1 -or
    $pendienteRecuperado[0].clave_ejecucion -cne $cohorte[2].clave) { throw 'OUTBOX_EVENTO_DURABLE_NO_RECUPERADO' }
Publicar-Fuente4C $pendienteRecuperado[0] | Out-Null
$confirmadas = @(Eventos-Fuente4C)
$legitimos = Leer-Registro4B $registro $flujo $claveRecibos
Exigir-Cobertura4C $legitimos
foreach ($evento in $confirmadas) {
    $pareja = @($legitimos | Where-Object { $_.recibo.clave_ejecucion -ceq $evento.clave_ejecucion })
    if ($pareja.Count -ne 1 -or $evento.estado -ne 'PUBLICADO' -or $pareja[0].hash -cne $evento.recibo_hash) {
        throw 'OUTBOX_SELLO_SIN_ACUSE_COMPROBADO'
    }
    $original = Datos-Recibo4B $evento
    foreach ($campo in $original.Keys) {
        if ($original[$campo] -cne $pareja[0].recibo[$campo]) { throw 'OUTBOX_SELLO_CONTENIDO_NO_COINCIDE' }
    }
}
$controlFinal = Sellar-Registro4B $registro $flujo $claveRecibos $controles $claveControl 2 @(Obtener-Cobertura4C)
$anclaRuta = Join-Path $custodia 'ultimo-control.json'
Nuevo-Objeto4B $anclaRuta ($controlFinal | ConvertTo-Json -Compress)
$ancla = Get-Content -LiteralPath $anclaRuta -Raw | ConvertFrom-Json
$legitimos = Verificar-Registro4B $registro $flujo $claveRecibos $controles $claveControl $ancla
# Sin el registro externo, los acuses locales no autorizan reapertura.
Debe-Fallar { Verificar-Registro4B (Join-Path $raiz 'registro-perdido-4c') $flujo $claveRecibos $controles $claveControl $ancla } 'REGISTRO_NO_DISPONIBLE'
$diagnostico4C.bloqueoSinOrigen++
$env:PGPASSWORD=$secretOrig
if ((Judicial $PuertoOrigen 'legacy_fixture') -cne $antesOrigen) { throw 'OUTBOX_CAMBIOS_JUDICIALES' }
Detener-Origen
$env:PGPASSWORD = $secretAdmin
$secretoPublicadorRec = [guid]::NewGuid().ToString('N')
QueryLab $puerto 'legacy_rec_fixture' $Base "ALTER ROLE legacy_4c_publicador PASSWORD '$secretoPublicadorRec'" | Out-Null

function Confirmar-Restaurados4C {
    $eventos = @(Eventos-Outbox4C $bin $puerto $Base $secretoPublicadorRec)
    foreach ($evento in $eventos) {
        # El instante local de reaplicacion difiere. La referencia conserva el recibo original.
        Confirmar-Recibo4C $bin $puerto $Base $secretoPublicadorRec $registro $flujo $claveRecibos $evento -Conciliacion | Out-Null
    }
    $eventos = @(Eventos-Outbox4C $bin $puerto $Base $secretoPublicadorRec)
    if ($eventos.Count -ne $cohorte.Count -or @($eventos | Where-Object estado -ne 'PUBLICADO').Count) {
        throw 'OUTBOX_RESTAURADO_NO_CONCILIADO'
    }
}
