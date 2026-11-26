-- Consulta de auditoria, NO es una migracion. Sin DDL, DML o datos personales.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT json_build_object(
 'database',current_database(),'user',current_user,
 'readOnly',current_setting('transaction_read_only'),
 'serverVersion',current_setting('server_version'),
 'endpoint','127.0.0.1:5433','capturedEpoch',extract(epoch from transaction_timestamp())::bigint,
 'catalogs',json_build_object(
  'sucursales',(SELECT coalesce(json_agg(row_to_json(s) ORDER BY id),'[]'::json) FROM sucursales s),
  'juzgados',(SELECT coalesce(json_agg(row_to_json(s) ORDER BY id),'[]'::json) FROM juzgados s),
  'tipos_juicio',(SELECT coalesce(json_agg(row_to_json(s) ORDER BY id),'[]'::json) FROM tipos_juicio s),
  'tipos_garantia',(SELECT coalesce(json_agg(row_to_json(s) ORDER BY id),'[]'::json) FROM tipos_garantia s),
  'oficiales',(SELECT coalesce(json_agg(row_to_json(s) ORDER BY id),'[]'::json) FROM oficiales s),
  'estados',(SELECT coalesce(json_agg(row_to_json(s) ORDER BY id),'[]'::json) FROM estados s)),
 'occupancy',(SELECT coalesce(json_agg(json_build_object('sucursal_id',sucursal_id,'correlativo',correlativo) ORDER BY sucursal_id,correlativo),'[]'::json) FROM casos),
 'counts',json_build_object('casos',(SELECT count(*) FROM casos),'demandados',(SELECT count(*) FROM demandados),'grupos',(SELECT count(*) FROM grupos),'actuaciones',(SELECT count(*) FROM actuaciones),'documentos',(SELECT count(*) FROM documentos),'usuarios',(SELECT count(*) FROM usuarios),'roles',(SELECT count(*) FROM roles),'activeAdmins',(SELECT count(*) FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE r.nombre='Admin' AND u.activo)),
 'schema',(SELECT json_agg(json_build_object('table',table_name,'column',column_name,'nullable',is_nullable,'maxLength',character_maximum_length,'default',column_default) ORDER BY table_name,ordinal_position) FROM information_schema.columns WHERE table_schema='public' AND table_name IN ('casos','demandados','actuaciones','grupos')),
 'integrity',json_build_object(
  'unvalidatedConstraints',(SELECT count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE n.nspname='public' AND NOT c.convalidated),
  'invalidIndexes',(SELECT count(*) FROM pg_index i JOIN pg_class t ON t.oid=i.indrelid JOIN pg_namespace n ON n.oid=t.relnamespace WHERE n.nspname='public' AND NOT i.indisvalid),
  'duplicateCorrelativos',(SELECT count(*) FROM (SELECT sucursal_id,correlativo FROM casos GROUP BY sucursal_id,correlativo HAVING count(*)>1) x)));
COMMIT;
