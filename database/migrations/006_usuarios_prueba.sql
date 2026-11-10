-- Usuarios de prueba locales.
-- Requiere que existan los siete roles iniciales y la sucursal 901.
-- Es idempotente: no modifica usuarios existentes con el mismo correo.
BEGIN;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (
            VALUES
                ('Asistente'),
                ('Asesor legal'),
                ('Gerente de sucursal'),
                ('Gerencia general'),
                ('Auditoria'),
                ('Jefe de operaciones')
        ) AS requeridos(nombre)
        WHERE NOT EXISTS (
            SELECT 1 FROM roles r WHERE r.nombre = requeridos.nombre
        )
    ) THEN
        RAISE EXCEPTION 'No existen todos los roles requeridos para los usuarios de prueba';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM sucursales WHERE id = 901) THEN
        RAISE EXCEPTION 'No existe la sucursal 901 requerida para los usuarios de prueba';
    END IF;
END
$$;

INSERT INTO usuarios (
    nombre,
    correo,
    contrasena_hash,
    rol_id,
    sucursal_id,
    activo,
    version
)
SELECT datos.nombre,
       datos.correo,
       '$2a$10$0/8pD6oEUc.f/7vX9/b/OuA2Kq9wP09.L4O8tO.K/k7H2WbE/jTJi',
       rol.id,
       CASE WHEN datos.requiere_sucursal THEN 901 ELSE NULL END,
       true,
       0
FROM (
    VALUES
        ('Usuario asistente de prueba', 'asistente@test.com', 'Asistente', true),
        ('Usuario asesor legal de prueba', 'asesorlegal@test.com', 'Asesor legal', true),
        ('Usuario gerente de sucursal de prueba', 'gerentedesucursal@test.com', 'Gerente de sucursal', true),
        ('Usuario gerencia general de prueba', 'gerenciageneral@test.com', 'Gerencia general', false),
        ('Usuario auditoria de prueba', 'auditoria@test.com', 'Auditoria', false),
        ('Usuario jefe de operaciones de prueba', 'jefedeoperaciones@test.com', 'Jefe de operaciones', false)
) AS datos(nombre, correo, rol_nombre, requiere_sucursal)
JOIN roles rol ON rol.nombre = datos.rol_nombre
ON CONFLICT (correo) DO NOTHING;

COMMIT;
