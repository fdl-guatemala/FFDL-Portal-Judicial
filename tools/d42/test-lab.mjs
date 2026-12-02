import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { cp, mkdir, readFile, readdir, rename, truncate, writeFile } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { backup, restore } from './backup.mjs';
import { Lab, documentId, here, init, png, processRun } from './lab.mjs';

if (!process.argv[2]) throw new Error('Usa un directorio privado y vacío fuera del repositorio');
const root = resolve(process.argv[2]);
assert.deepEqual(await readdir(root), []);
const origin = await init(join(root, 'origen'));
const repository = join(root, 'respaldos');
const authority = join(root, 'autoridad');
const purged = '00000000-0000-4000-8000-000000000043';
const stored = join(origin.documents, documentId);
const key = randomBytes(32);
process.env.D42_RECEIPT_KEY = randomBytes(32).toString('base64');
process.env.D42_CONTROL_KEY = randomBytes(32).toString('base64');

async function authorityFor(generation) {
  const rows = await origin.sql('SELECT json_agg(e ORDER BY confirmada_en) FROM legacy_evidencia_disposicion e;');
  const input = join(root, `evidence-${generation}.json`);
  await writeFile(input, rows, { flag: 'wx', mode: 0o600 });
  const run = processRun(process.platform === 'win32' ? 'powershell.exe' : 'pwsh',
    ['-NoProfile', '-NonInteractive', '-File', join(here, 'fixture-authority.ps1'),
      '-Authority', authority, '-Receipts', input, '-Generation', String(generation)]);
  run.child.stdin.end();
  const output = [];
  for await (const chunk of run.child.stdout) output.push(chunk);
  await run.done;
  process.env.D42_EXPECTED_CONTROL = Buffer.concat(output).toString().trim();
  assert.match(process.env.D42_EXPECTED_CONTROL, /^[a-f0-9]{64}$/);
}

async function rejectBackup(message) {
  await assert.rejects(backup(origin, repository, key), message);
  assert.equal((await origin.assertService('app')).State.Health.Status, 'healthy');
  assert.deepEqual(await readdir(repository), [before.id]);
}

await authorityFor(1);
const h2b = join(root, 'h2b-evidence.json');
await writeFile(h2b, JSON.stringify({ h2b: true }), { flag: 'wx', mode: 0o600 });
const gate = processRun(process.platform === 'win32' ? 'powershell.exe' : 'pwsh',
  ['-NoProfile', '-NonInteractive', '-File', join(here, 'evidence.ps1'),
    '-Authority', authority, '-DatabaseEvidence', h2b], { stdio: ['ignore', 'ignore', 'pipe'] });
await assert.rejects(gate.done, /H2B_REQUIERE_CONCILIACION_Y_GENERACION_EXTERNA_AUTORIZADAS/);
console.log('H2B SIN CONTINUIDAD ACREDITADA BLOQUEADO POR LA COMPUERTA');
const before = await backup(origin, repository, key, {
  async onFence() {
    assert.equal((await origin.assertService('app', { running: false })).State.Running, false);
    await assert.rejects(origin.sql("SET lock_timeout='250ms'; UPDATE casos SET correlativo=2;"), /lock timeout/);
  },
});
console.log('CAPTURA Y ESCRITURA CONCURRENTE BLOQUEADA', JSON.stringify(before));
assert.equal(await origin.sql('SELECT correlativo FROM casos;'), '1');
const set = join(repository, before.id);
const restoredPath = join(root, 'restauracion-ok');
const restored = await restore(set, restoredPath, key, authority);
assert.deepEqual(await readFile(join(restoredPath, 'documentos', documentId)), png);
const recovered = await Lab.open(restoredPath);
assert.notEqual(recovered.project, origin.project);
assert.equal(await recovered.sql('SELECT correlativo FROM casos;'), '1');
assert.equal(await recovered.compose(['exec', '-T', 'app', 'curl', '-s', '-o', '/dev/null',
  '-w', '%{http_code}', 'http://127.0.0.1:8080/api/auth/me']), '401');
console.log('RESTAURACION Y SPRING BOOT VERIFICADOS', JSON.stringify(restored));

await rename(stored, join(root, 'fixture-temporal.png'));
try {
  await rejectBackup(/Archivo faltante/);
} finally {
  await rename(join(root, 'fixture-temporal.png'), stored);
}
console.log('ARCHIVO FALTANTE: CAPTURA RECHAZADA Y SERVICIO HEALTHY');

await writeFile(stored, Buffer.concat([png, Buffer.from('alterado')]));
try {
  await rejectBackup(/Tamaño de documento alterado/);
} finally {
  await writeFile(stored, png);
}
console.log('ARCHIVO ALTERADO: CAPTURA RECHAZADA Y SERVICIO HEALTHY');

const broken = join(root, 'corrupto', before.id);
await mkdir(join(root, 'corrupto'));
await cp(set, broken, { recursive: true });
const encryptedDocument = join(broken, 'documentos', documentId + '.gcm');
const corrupt = await readFile(encryptedDocument);
corrupt[12] ^= 1;
await writeFile(encryptedDocument, corrupt);
await assert.rejects(restore(broken, join(root, 'destino-corrupto'), key, authority), /authenticate/);
await assert.rejects(readFile(join(root, 'destino-corrupto', 'instance.json')), { code: 'ENOENT' });
await truncate(join(broken, 'db.dump.gcm'), 8);
await assert.rejects(restore(broken, join(root, 'destino-incompleto'), key, authority), /Objeto cifrado incompleto/);
await assert.rejects(restore(set, join(root, 'destino-clave-erronea'), randomBytes(32), authority), /authenticate/);
console.log('COPIAS CORRUPTA, INCOMPLETA Y CLAVE INCORRECTA RECHAZADAS ANTES DE CREAR DESTINO');

const noEvidence = join(root, 'sin-evidencia');
await assert.rejects(restore(set, noEvidence, key), /AUTORIDAD_DE_PURGAS_REQUERIDA/);
assert.equal(await (await Lab.open(noEvidence)).compose(['ps', '-a', '-q', 'app']), '');

await origin.sql(`BEGIN;
DELETE FROM legacy_lote WHERE id = '${purged}';
INSERT INTO legacy_evidencia_disposicion VALUES (
  '00000000-0000-4000-8000-000000000054', '00000000-0000-4000-8000-000000000055',
  '${purged}', '00000000-0000-4000-8000-000000000057',
  '2020-01-02T00:00:00Z', 'RETENCION_90D_V1', 'd42_fixture', 'CONFIRMADA', 1, 0, 0, 0, 0, 0
);
COMMIT;`);
await authorityFor(2);
const old = join(root, 'anterior-a-purga');
await assert.rejects(restore(set, old, key, authority), /CONTENIDO_LEGACY_REINTRODUCIDO/);
const quarantined = await Lab.open(old);
assert.equal(await quarantined.compose(['ps', '-a', '-q', 'app']), '');
assert.equal(await quarantined.sql(`SELECT count(*) FROM legacy_lote WHERE id = '${purged}';`), '1');
assert.match(await readFile(join(old, 'QUARANTINE'), 'utf8'), /no habilitada/);
console.log('AUSENCIA DE EVIDENCIA Y RESTAURACION PREPURGA EN CUARENTENA');

const after = await backup(origin, repository, key);
const afterPath = join(root, 'posterior-a-purga');
const afterRestored = await restore(join(repository, after.id), afterPath, key, authority);
assert.equal(await (await Lab.open(afterPath)).sql(`SELECT count(*) FROM legacy_lote WHERE id = '${purged}';`), '0');
console.log('POSTPURGA VERIFICADA', JSON.stringify({ backup: after, restore: afterRestored }));
