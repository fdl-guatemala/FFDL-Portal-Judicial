BEGIN;

INSERT INTO estados (nombre, es_final)
VALUES
    ('Finalizado', true),
    ('Suspendido', false),
    ('Reabierto', false)
ON CONFLICT (nombre) DO NOTHING;

COMMIT;
