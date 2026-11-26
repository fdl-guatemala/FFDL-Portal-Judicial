# Carga desde el arnés solo después de verificar destino y copiar el código.
function Usar-BloqueoPropuesto3D6([string]$proyecto, [string]$raiz) {
    $copia=(Resolve-Path -LiteralPath $proyecto).ProviderPath
    if ($copia -cne (Join-Path $raiz 'maven\backend') -or (Split-Path -Leaf $raiz) -cnotmatch '^legacy3d6-pg-[a-f0-9]{12}$') {
        throw 'La propuesta solo puede integrarse en la copia temporal 3D.6'
    }
    $modulo=Join-Path $copia 'src/main/java/com/ffdl/webjudicial/legacy'
    $repositorio=Join-Path $modulo 'repository/LegacyPreparacionRepository.java'
    $verificador=Join-Path $modulo 'config/LegacyPreparacionHttpConfig.java'
    function Sustituir3D6([string]$archivo,[string]$original,[string]$cambio) {
        $texto=[IO.File]::ReadAllText($archivo).Replace("`r`n","`n")
        $original=$original.Replace("`r`n","`n")
        if ([regex]::Matches($texto,[regex]::Escape($original)).Count -ne 1) {
            throw 'El código de 3D.5 cambió. Revisar la propuesta antes del ensayo.'
        }
        [IO.File]::WriteAllText($archivo,$texto.Replace($original,$cambio.Replace("`r`n","`n")))
    }
    Sustituir3D6 $repositorio @'
                SELECT id, estado, retener_hasta
                FROM public.legacy_lote
                WHERE propietario_id=:propietario AND fuente='EXCEL' AND sha256=decode(:sha,'hex')
                FOR UPDATE
'@ @'
                SELECT id, estado, retener_hasta
                FROM legacy_privado.bloquear_lote_excel(:propietario, pg_catalog.decode(:sha,'hex'))
'@
    Sustituir3D6 $verificador @'
                               AND p.prosecdef AND has_function_privilege(p.oid,'EXECUTE'))
'@ @'
                               AND p.prosecdef AND has_function_privilege(p.oid,'EXECUTE')
                               AND NOT (p.oid=to_regprocedure('legacy_privado.bloquear_lote_excel(integer,bytea)')
                                   AND p.proowner=to_regrole('legacy_bloqueo_lote')
                                   AND p.proconfig @> ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=3s']))
                       AND has_function_privilege(to_regprocedure('legacy_privado.bloquear_lote_excel(integer,bytea)'), 'EXECUTE')
'@
    Sustituir3D6 $verificador @'
                                       AND NOT (n.nspname='public' AND c.relname='legacy_lote' AND a.attname='id')
'@ '                                       '
}
