-- Executed by the isolated 6B runner after taking the initial backup.
CREATE TEMP TABLE evidencia_inicial AS TABLE i6b.evidencia_estado;
GRANT SELECT ON evidencia_inicial TO i6b_lector, i6b_escritor;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM evidencia_inicial WHERE revision = 1
        AND catalogo = '94beb736b54187e844dcd281986e7b9bade25e254a70ff4cbc992d248b50d28d'
        AND registro = 'a2c66e11da70e63274379cd5b3f3d7af078f6fd4ee8ee61694e3aa78fbbfb527') THEN
        RAISE EXCEPTION 'El vector de referencia sha256-v1 no coincide';
    END IF;
END $$;

SET ROLE i6b_escritor;
INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (2,'Alta sintetica');
RESET ROLE;
DO $$ BEGIN
    IF (SELECT revision FROM i6b.evidencia_estado) <> 2 OR
       (SELECT catalogo FROM i6b.evidencia_estado) = (SELECT catalogo FROM evidencia_inicial) THEN
        RAISE EXCEPTION 'Alta sin cambio de evidencia';
    END IF;
END $$;

SET ROLE i6b_escritor;
UPDATE i6b.estados SET nombre = 'Renombre sintetico' WHERE id = 1;
RESET ROLE;
DO $$ BEGIN
    IF (SELECT revision FROM i6b.evidencia_estado) <> 3 OR
       (SELECT registro FROM i6b.evidencia_estado) = (SELECT registro FROM evidencia_inicial) THEN
        RAISE EXCEPTION 'Renombre sin invalidacion';
    END IF;
END $$;
CREATE TEMP TABLE evidencia_renombrada AS TABLE i6b.evidencia_estado;

SET ROLE i6b_escritor;
UPDATE i6b.estados SET es_final = true WHERE id = 1;
RESET ROLE;
DO $$ BEGIN
    IF (SELECT revision FROM i6b.evidencia_estado) <> 4 OR
       (SELECT registro FROM i6b.evidencia_estado) = (SELECT registro FROM evidencia_renombrada) THEN
        RAISE EXCEPTION 'Atributo sin invalidacion';
    END IF;
END $$;

SET ROLE i6b_escritor;
UPDATE i6b.estados SET nombre = 'Estado sintetico', es_final = false WHERE id = 1;
DELETE FROM i6b.estados WHERE id = 2;
RESET ROLE;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM i6b.evidencia_estado a, evidencia_inicial b
                   WHERE a.revision = 6 AND a.catalogo = b.catalogo AND a.registro = b.registro) THEN
        RAISE EXCEPTION 'La evidencia no distingue el cambio revertido';
    END IF;
END $$;

SET ROLE i6b_escritor;
DELETE FROM i6b.estados WHERE id = 1;
RESET ROLE;
DO $$ BEGIN
    IF (SELECT revision <> 7 OR registro IS NOT NULL FROM i6b.evidencia_estado) THEN
        RAISE EXCEPTION 'Eliminacion sin invalidacion';
    END IF;
END $$;

SET ROLE i6b_escritor;
INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (1,'Estado sintetico');
RESET ROLE;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM i6b.evidencia_estado a, evidencia_inicial b
                   WHERE a.revision = 8 AND a.catalogo = b.catalogo AND a.registro = b.registro) THEN
        RAISE EXCEPTION 'La evidencia no distingue la recreacion identica';
    END IF;
END $$;

BEGIN;
SET LOCAL ROLE i6b_escritor;
INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (9,'Sin confirmar');
ROLLBACK;
DO $$ BEGIN
    BEGIN
        INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (9,'Primera operacion');
        INSERT INTO i6b.estados(id,nombre) OVERRIDING SYSTEM VALUE VALUES (9,'Error por ID');
        RAISE EXCEPTION 'Se esperaba error de integridad';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    IF EXISTS (SELECT 1 FROM i6b.estados WHERE id=9) OR
       (SELECT revision <> 8 FROM i6b.evidencia_estado) THEN
        RAISE EXCEPTION 'Quedo un cambio de una transaccion revertida';
    END IF;
END $$;

SET ROLE i6b_escritor;
COPY i6b.juzgados(id,nombre) FROM STDIN;
10	Primero
11	Segundo
\.
DO $$ BEGIN
    BEGIN
        EXECUTE 'ALTER TABLE i6b.estados DISABLE TRIGGER revisar';
        RAISE EXCEPTION 'El escritor puede desactivar el control';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    BEGIN
        TRUNCATE i6b.juzgados;
        RAISE EXCEPTION 'El escritor obtuvo TRUNCATE';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    BEGIN
        UPDATE i6b.revision SET valor=0;
        RAISE EXCEPTION 'El escritor puede alterar la evidencia';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    BEGIN
        SET LOCAL session_replication_role = replica;
        RAISE EXCEPTION 'El escritor obtuvo SET privilegiado';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
RESET ROLE;
DO $$ BEGIN
    IF (SELECT valor FROM i6b.revision WHERE catalogo='juzgados') <> 1 OR
       (SELECT count(*) FROM i6b.juzgados) <> 2 THEN
        RAISE EXCEPTION 'COPY no quedo reflejado en la revision';
    END IF;
END $$;

BEGIN;
SET LOCAL session_replication_role = replica;
TRUNCATE i6b.juzgados;
COMMIT;
DO $$ BEGIN
    IF (SELECT valor FROM i6b.revision WHERE catalogo='juzgados') <> 2 OR
       EXISTS (SELECT 1 FROM i6b.juzgados) OR
       (SELECT revision FROM i6b.evidencia_estado) <> 8 OR
       (SELECT count(*) FROM pg_trigger WHERE tgname='revisar' AND tgenabled='A'
         AND tgrelid IN (SELECT oid FROM pg_class WHERE relnamespace='i6b'::regnamespace)) <> 5 THEN
        RAISE EXCEPTION 'TRUNCATE, aislamiento por catalogo o cobertura incompletos';
    END IF;
END $$;

BEGIN READ ONLY;
SET LOCAL ROLE i6b_lector;
SELECT i6b.bloquear('estados');
DO $$ BEGIN
    BEGIN
        UPDATE i6b.estados SET nombre='Escritura ajena';
        RAISE EXCEPTION 'Lectura con escritura';
    EXCEPTION WHEN insufficient_privilege OR read_only_sql_transaction THEN NULL; END;
    BEGIN
        LOCK TABLE i6b.estados IN SHARE MODE;
        RAISE EXCEPTION 'Bloqueo directo concedido';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    BEGIN
        PERFORM i6b.bloquear('revision');
        RAISE EXCEPTION 'Se permitio un objeto fuera del listado';
    EXCEPTION WHEN invalid_parameter_value THEN NULL; END;
    IF NOT EXISTS (SELECT 1 FROM i6b.evidencia_estado a, evidencia_inicial b
                   WHERE a.revision <> b.revision AND a.catalogo = b.catalogo AND a.registro = b.registro) THEN
        RAISE EXCEPTION 'La revision obsoleta debe bloquear aun con huellas iguales';
    END IF;
END $$;
COMMIT;

BEGIN;
SET LOCAL ROLE i6b_lector;
DO $$ BEGIN
    BEGIN
        UPDATE i6b.estados SET nombre='Sin privilegio real';
        RAISE EXCEPTION 'El lector obtuvo escritura en una transaccion normal';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
ROLLBACK;
