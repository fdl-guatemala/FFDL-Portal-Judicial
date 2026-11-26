-- Alta puntual autorizada, no migración de esquema. Solo desarrollo webjudicial.
-- No repetir: la guarda aborta si existen sucursales o datos operativos.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='10s';
SET LOCAL statement_timeout='30s';
LOCK TABLE public.sucursales IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE public.casos,public.actuaciones IN SHARE MODE;
DO $registration_guard$
BEGIN
 IF current_database()<>'webjudicial' OR current_user<>'webjudicial' THEN
   RAISE EXCEPTION 'Destino no autorizado';
 END IF;
 IF EXISTS(SELECT 1 FROM public.sucursales) THEN
   RAISE EXCEPTION 'Sucursales cambiaron desde verificacion; no insertar';
 END IF;
 IF EXISTS(SELECT 1 FROM public.sucursales
           WHERE lower(btrim(codigo)) IN ('gua','maz','que')
              OR lower(btrim(nombre)) IN ('guatemala','mazatenango','quetzaltenango')) THEN
   RAISE EXCEPTION 'Nombre o codigo duplicado';
 END IF;
 IF EXISTS(SELECT 1 FROM public.casos) OR EXISTS(SELECT 1 FROM public.actuaciones) THEN
   RAISE EXCEPTION 'Estado operativo no esperado; revisar antes de continuar';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM public.usuarios u JOIN public.roles r ON r.id=u.rol_id
               WHERE u.id=2 AND u.activo AND r.nombre='Admin' AND u.sucursal_id IS NULL) THEN
   RAISE EXCEPTION 'Administrador conservado no valido';
 END IF;
END $registration_guard$;
INSERT INTO public.sucursales(codigo,nombre)
VALUES ('GUA','Guatemala'),('MAZ','Mazatenango'),('QUE','Quetzaltenango')
RETURNING id,codigo,nombre;
DO $registration_final$
BEGIN
 IF (SELECT count(*) FROM public.sucursales)<>3
 OR (SELECT count(*) FROM public.sucursales WHERE (codigo,nombre) IN
     (('GUA','Guatemala'),('MAZ','Mazatenango'),('QUE','Quetzaltenango')))<>3 THEN
   RAISE EXCEPTION 'Catalogo no coincide con los tres registros autorizados';
 END IF;
END $registration_final$;
COMMIT;
