-- MANUAL. Agrega la categoría funcional de los documentos sin modificar archivos existentes.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE documentos ADD COLUMN categoria varchar(50) NOT NULL DEFAULT 'Otro';
ALTER TABLE documentos ALTER COLUMN categoria DROP DEFAULT;
ALTER TABLE documentos ADD CONSTRAINT ck_documentos_categoria
    CHECK (categoria IN ('Cheque', 'Pagaré', 'Documento judicial', 'Identificación', 'Otro'));
COMMIT;
