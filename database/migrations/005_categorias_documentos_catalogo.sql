-- MANUAL. Reemplaza el texto de categoría por una FK al catálogo administrable.
BEGIN;
SET LOCAL lock_timeout = '5s';
CREATE TABLE categorias_documento (
    id int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre varchar(100) NOT NULL UNIQUE,
    CONSTRAINT ck_categorias_documento_nombre CHECK (btrim(nombre) <> '')
);
INSERT INTO categorias_documento(nombre)
VALUES ('Cheque'), ('Pagaré'), ('Documento judicial'), ('Identificación'), ('Otro');
ALTER TABLE documentos ADD COLUMN categoria_id int;
UPDATE documentos d
SET categoria_id = c.id
FROM categorias_documento c
WHERE c.nombre = d.categoria;
ALTER TABLE documentos ALTER COLUMN categoria_id SET NOT NULL;
ALTER TABLE documentos ADD CONSTRAINT fk_documentos_categoria
    FOREIGN KEY (categoria_id) REFERENCES categorias_documento(id);
ALTER TABLE documentos DROP CONSTRAINT ck_documentos_categoria;
ALTER TABLE documentos DROP COLUMN categoria;
COMMIT;
