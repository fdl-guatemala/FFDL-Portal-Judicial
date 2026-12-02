package com.ffdl.webjudicial.legacy.config;

import org.springframework.jdbc.core.JdbcOperations;

/** Contrato del borrador 012, comprobado exclusivamente en el laboratorio. */
public final class LegacyPreparacionBloqueo {
    private LegacyPreparacionBloqueo() {}

    public static boolean verificado(JdbcOperations sql, String rolPrincipal) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                WITH identidades AS (
                    SELECT tecnico.oid AS tecnico, escritor.oid AS escritor, principal.oid AS principal
                    FROM pg_catalog.pg_roles tecnico, pg_catalog.pg_roles escritor, pg_catalog.pg_roles principal
                    WHERE tecnico.rolname='legacy_bloqueo_lote' AND escritor.rolname=session_user
                      AND escritor.rolname='legacy_writer' AND escritor.rolname=current_user
                      AND escritor.rolcanlogin
                      AND NOT (escritor.rolsuper OR escritor.rolcreatedb OR escritor.rolcreaterole
                               OR escritor.rolreplication OR escritor.rolbypassrls)
                      AND principal.rolname=? AND principal.oid<>escritor.oid AND principal.oid<>tecnico.oid
                      AND NOT (tecnico.rolcanlogin OR tecnico.rolinherit OR tecnico.rolsuper OR tecnico.rolcreatedb
                               OR tecnico.rolcreaterole OR tecnico.rolreplication OR tecnico.rolbypassrls)
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_catalog.pg_auth_members m
                          WHERE tecnico.oid IN (m.roleid, m.member) OR escritor.oid=m.member)
                ), funcion AS (
                    SELECT p.oid, n.oid AS esquema
                    FROM identidades i
                    JOIN pg_catalog.pg_proc p ON p.proowner=i.tecnico
                    JOIN pg_catalog.pg_namespace n ON n.oid=p.pronamespace
                    WHERE n.nspname='legacy_privado' AND p.proname='bloquear_lote_excel'
                      AND p.prokind='f' AND p.prosecdef AND p.proretset AND p.provolatile='v' AND p.proparallel='u'
                      AND p.prolang=(SELECT oid FROM pg_catalog.pg_language WHERE lanname='plpgsql')
                      AND p.prorettype='record'::regtype AND p.pronargdefaults=0 AND p.provariadic=0
                      AND p.proargtypes='23 17'::oidvector
                      AND p.proallargtypes=ARRAY['integer'::regtype::oid,'bytea'::regtype::oid,'uuid'::regtype::oid,
                                                'varchar'::regtype::oid,'timestamptz'::regtype::oid]
                      AND p.proargmodes=ARRAY['i','i','t','t','t']::"char"[]
                      AND p.proargnames=ARRAY['actor','huella','id','estado','retener_hasta']
                      AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=3s']
                      AND pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(
                          pg_catalog.replace(p.prosrc, chr(13)||chr(10), chr(10)), 'UTF8')), 'hex')=
                          '916ff1910971ea87713f29f964e20912ed50604b454fa9826e77d6b6fca6302a'
                      AND pg_catalog.has_function_privilege(i.escritor,p.oid,'EXECUTE')
                      AND pg_catalog.has_function_privilege(i.principal,p.oid,'EXECUTE') IS FALSE
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_catalog.aclexplode(coalesce(p.proacl, pg_catalog.acldefault('f', p.proowner))) a
                          WHERE a.privilege_type='EXECUTE'
                            AND (a.grantee NOT IN (i.tecnico,i.escritor) OR (a.grantee=i.escritor AND a.is_grantable)))
                ), funcion_cartera AS (
                    SELECT p.oid
                    FROM identidades i JOIN pg_catalog.pg_proc p ON p.proowner=i.tecnico
                    JOIN pg_catalog.pg_namespace n ON n.oid=p.pronamespace
                    WHERE n.nspname='legacy_privado' AND p.proname='bloquear_lote_cartera'
                      AND p.prokind='f' AND p.prosecdef AND p.proretset AND p.provolatile='v' AND p.proparallel='u'
                      AND p.prolang=(SELECT oid FROM pg_catalog.pg_language WHERE lanname='plpgsql')
                      AND p.prorettype='record'::regtype AND p.pronargdefaults=0 AND p.provariadic=0
                      AND p.proargtypes='23 2950'::oidvector
                      AND p.proallargtypes=ARRAY['integer'::regtype::oid,'uuid'::regtype::oid,'uuid'::regtype::oid,
                                                'varchar'::regtype::oid,'timestamptz'::regtype::oid]
                      AND p.proargmodes=ARRAY['i','i','t','t','t']::"char"[]
                      AND p.proargnames=ARRAY['sucursal','lote','id','estado','retener_hasta']
                      AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=3s']
                      AND pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(
                          pg_catalog.replace(p.prosrc, chr(13)||chr(10), chr(10)), 'UTF8')), 'hex')='31fc8fee532d758328285b4aabcaca28e52c0460319a25ec0d7284fe342ed52b'
                      AND pg_catalog.has_function_privilege(i.escritor,p.oid,'EXECUTE')
                      AND pg_catalog.has_function_privilege(i.principal,p.oid,'EXECUTE') IS FALSE
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_catalog.aclexplode(coalesce(p.proacl,pg_catalog.acldefault('f',p.proowner))) a
                          WHERE a.privilege_type='EXECUTE'
                            AND (a.grantee NOT IN (i.tecnico,i.escritor) OR (a.grantee=i.escritor AND a.is_grantable)))
                )
                SELECT EXISTS (
                    SELECT 1 FROM identidades i CROSS JOIN funcion f
                    WHERE (to_regclass('public.legacy_publicacion_cartera') IS NULL OR EXISTS (SELECT 1 FROM funcion_cartera))
                      AND pg_catalog.has_schema_privilege(i.escritor,f.esquema,'USAGE')
                      AND pg_catalog.has_schema_privilege(i.tecnico,f.esquema,'USAGE')
                      AND pg_catalog.has_schema_privilege(i.tecnico,'public','USAGE')
                      AND pg_catalog.has_database_privilege(i.tecnico,current_database(),'CREATE,TEMP') IS FALSE
                      AND pg_catalog.has_database_privilege(i.escritor,current_database(),'CREATE,TEMP') IS FALSE
                      AND pg_catalog.has_column_privilege(i.tecnico,'public.legacy_lote','id','UPDATE')
                      AND NOT EXISTS (
                          SELECT 1 FROM unnest(ARRAY['id','propietario_id','fuente','sha256','estado','retener_hasta']) a
                          WHERE pg_catalog.has_column_privilege(i.tecnico,'public.legacy_lote',a,'SELECT') IS NOT TRUE)
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_catalog.pg_namespace n
                          WHERE n.nspname !~ '^pg_' AND n.nspname<>'information_schema'
                            AND (pg_catalog.has_schema_privilege(i.tecnico,n.oid,'CREATE') IS NOT FALSE
                              OR pg_catalog.has_schema_privilege(i.escritor,n.oid,'CREATE') IS NOT FALSE))
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_catalog.pg_proc p JOIN pg_catalog.pg_namespace n ON n.oid=p.pronamespace
                          WHERE n.nspname !~ '^pg_' AND n.nspname<>'information_schema' AND p.oid<>f.oid
                            AND p.oid NOT IN (SELECT oid FROM funcion_cartera)
                            AND p.prosecdef AND (pg_catalog.has_function_privilege(i.escritor,p.oid,'EXECUTE') IS NOT FALSE
                              OR pg_catalog.has_function_privilege(i.tecnico,p.oid,'EXECUTE') IS NOT FALSE))
                      AND NOT EXISTS (
                          SELECT 1 FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace
                          WHERE n.nspname !~ '^pg_' AND n.nspname<>'information_schema'
                            AND CASE WHEN c.relkind IN ('r','p','v','m','f') THEN
                                pg_catalog.has_table_privilege(i.tecnico,c.oid,'DELETE,TRUNCATE,TRIGGER,MAINTAIN,REFERENCES') IS NOT FALSE
                                OR pg_catalog.has_table_privilege(i.escritor,c.oid,'DELETE,TRUNCATE,TRIGGER,MAINTAIN') IS NOT FALSE
                                OR pg_catalog.has_any_column_privilege(i.tecnico,c.oid,'INSERT,REFERENCES') IS NOT FALSE
                                OR (NOT (n.nspname='public' AND c.relname IN (
                                    'legacy_lote','legacy_analisis','legacy_operacion_origen','legacy_incidencia',
                                    'legacy_revision','legacy_evento','legacy_publicacion_cartera'))
                                    AND pg_catalog.has_any_column_privilege(i.escritor,c.oid,'INSERT') IS NOT FALSE)
                                OR (NOT (n.nspname='public' AND c.relname='legacy_publicacion_cartera')
                                    AND pg_catalog.has_any_column_privilege(i.escritor,c.oid,'UPDATE') IS NOT FALSE)
                                OR EXISTS (
                                    SELECT 1 FROM pg_catalog.pg_attribute a
                                    WHERE a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped
                                      AND (
                                        pg_catalog.has_column_privilege(i.tecnico,c.oid,a.attnum,'UPDATE')
                                            IS DISTINCT FROM (n.nspname='public' AND c.relname='legacy_lote' AND a.attname='id')
                                        OR (n.nspname='public' AND c.relname='legacy_publicacion_cartera'
                                            AND a.attname NOT IN ('version','lote_id','analisis_id')
                                            AND pg_catalog.has_column_privilege(i.escritor,c.oid,a.attnum,'UPDATE'))
                                        OR pg_catalog.has_column_privilege(i.tecnico,c.oid,a.attnum,'SELECT')
                                            IS DISTINCT FROM (n.nspname='public' AND c.relname='legacy_lote'
                                                AND (a.attname IN ('id','propietario_id','fuente','sha256','estado','retener_hasta')
                                                    OR (a.attname='sucursal_id' AND EXISTS (SELECT 1 FROM funcion_cartera))))
                                        OR (n.nspname='public' AND c.relname='legacy_publicacion_cartera'
                                            AND pg_catalog.has_column_privilege(i.escritor,c.oid,a.attnum,'UPDATE WITH GRANT OPTION'))
                                        OR pg_catalog.has_column_privilege(i.tecnico,c.oid,a.attnum,
                                            'SELECT WITH GRANT OPTION,UPDATE WITH GRANT OPTION') IS NOT FALSE))
                              WHEN c.relkind='S' THEN
                                pg_catalog.has_sequence_privilege(i.tecnico,c.oid,'SELECT,USAGE,UPDATE') IS NOT FALSE
                                OR pg_catalog.has_sequence_privilege(i.escritor,c.oid,'UPDATE') IS NOT FALSE
                                OR (NOT (n.nspname='public' AND c.relname IN (
                                    'legacy_analisis_id_seq','legacy_incidencia_id_seq','legacy_evento_id_seq'))
                                    AND pg_catalog.has_sequence_privilege(i.escritor,c.oid,'USAGE') IS NOT FALSE)
                              ELSE false END))
                """, Boolean.class, rolPrincipal));
    }
}
