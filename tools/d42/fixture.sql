BEGIN;
INSERT INTO sucursales (codigo, nombre) VALUES ('D42', 'Sucursal sintética D4.2');
INSERT INTO usuarios (nombre, correo, contrasena_hash, rol_id, activo)
SELECT 'Cuenta sintética D4.2', 'd42@example.invalid', 'SIN_CREDENCIAL', id, false
FROM roles WHERE nombre = 'Admin';
INSERT INTO casos (sucursal_id, correlativo) SELECT id, 1 FROM sucursales WHERE codigo = 'D42';
INSERT INTO documentos (caso_id, nombre, ruta, tipo, tamano_bytes, subido_por, categoria_id)
SELECT c.id, 'fixture.png', '00000000-0000-4000-8000-000000000042', 'image/png', 68, u.id, k.id
FROM casos c CROSS JOIN usuarios u
CROSS JOIN (SELECT id FROM categorias_documento ORDER BY id LIMIT 1) k;
INSERT INTO legacy_lote (id, propietario_id, fuente, sha256, tamano_bytes)
SELECT '00000000-0000-4000-8000-000000000043', id, 'EXCEL', sha256(convert_to('D42', 'UTF8')), 3
FROM usuarios WHERE correo = 'd42@example.invalid';
INSERT INTO legacy_evidencia_disposicion VALUES (
    '00000000-0000-4000-8000-000000000044', '00000000-0000-4000-8000-000000000045',
    '00000000-0000-4000-8000-000000000046', '00000000-0000-4000-8000-000000000047',
    '2020-01-01T00:00:00Z', 'RETENCION_90D_V1', 'd42_fixture', 'CONFIRMADA', 1, 0, 0, 0, 0, 0
);
COMMIT;
