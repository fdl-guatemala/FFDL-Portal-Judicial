BEGIN;

INSERT INTO public.roles (nombre) VALUES
    ('Admin'),
    ('Asistente'),
    ('Asesor legal'),
    ('Gerente de sucursal'),
    ('Gerencia general'),
    ('Auditoria'),
    ('Jefe de operaciones');

INSERT INTO public.estados (nombre, es_final) VALUES
    ('Finalizado', true),
    ('Suspendido', false),
    ('Reabierto', false);

INSERT INTO public.categorias_documento (nombre) VALUES
    ('Cheque'),
    ('Pagaré'),
    ('Documento judicial'),
    ('Identificación'),
    ('Otro');

COMMIT;
