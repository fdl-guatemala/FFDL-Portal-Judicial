import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { mkdir, readFile, readdir, writeFile } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { setTimeout as pause } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import { init, processRun } from '../d42/lab.mjs';
import { exists } from './transfer.mjs';
import { verifyExternalRestore } from './test-restore.mjs';

if (!process.argv[2]) throw new Error('Indica un directorio privado externo al repositorio');
const root = resolve(process.argv[2]);
const source = join(root, 'synthetic');
assert.deepEqual(await readdir(root), []);
const lab = await init(source);
const local = join(root, 'sets');
const state = join(root, 'state');
const external = join(root, 'external');
const secret = join(root, 'test-key');
const runner = fileURLToPath(new URL('./run.mjs', import.meta.url));
const d42 = fileURLToPath(new URL('../d42/backup.mjs', import.meta.url));
for (const path of [local, state, external]) await mkdir(path, { mode: 0o700 });
await writeFile(secret, randomBytes(32).toString('base64'), { mode: 0o600, flag: 'wx' });
const env = { ...process.env, D43_SOURCE: source, D43_LOCAL_ROOT: local, D43_STATE: state,
  D43_EXTERNAL_ROOT: external, D43_EXTERNAL_ID: 'synthetic-target',
  D43_KEY_FILE: secret, D43_MIN_LOCAL_BYTES: '4096', D43_MAX_AGE_SECONDS: '600',
  D43_CAPTURE_SECONDS: '160', D43_TRANSFER_SECONDS: '30', D43_RECOVERY_SECONDS: '150', D43_GRACE_SECONDS: '2' };
delete env.CREDENTIALS_DIRECTORY;

async function command(args, overrides = {}, fails) {
  const run = processRun(process.execPath, [runner, ...args], { env: { ...env, ...overrides } });
  run.child.stdin.end();
  let out = '';
  run.child.stdout.setEncoding('utf8').on('data', (chunk) => { out += chunk; });
  if (fails) await assert.rejects(run.done, fails);
  else await run.done;
  return out.trim().split('\n').filter(Boolean).map(JSON.parse);
}

async function healthy() {
  for (const service of ['db', 'app']) assert.equal((await lab.assertService(service)).State.Health.Status, 'healthy');
}

await command(['check'], {}, /SIN_RESPALDO_EXTERNO_VERIFICADO/);
await command(['backup'], { D43_MIN_LOCAL_BYTES: '9999999999999999999999' }, /ESPACIO_INSUFICIENTE/);
await healthy();
assert.deepEqual(await readdir(local), []);
console.log('Espacio insuficiente detectado antes de detener Spring Boot');

const [capture] = await command(['backup'], {}, /ENTREGA_EXTERNA_FALLO/);
assert.equal(capture.event, 'captured-local');
const id = capture.id;
assert.equal((await readdir(local)).length, 1);
assert.equal(await exists(join(state, 'last-ok.json')), undefined);
await healthy();
console.log('Destino inaccesible: copia cifrada local conservada, alerta emitida');

await writeFile(join(external, '.webjudicial-d43-destination'), 'synthetic-target\n', { flag: 'wx' });
const [receipt] = await command(['retry', id]);
assert.equal(receipt.event, 'verified-external');
assert.match(receipt.receipt, /^[a-f0-9]{64}$/);
const remoteFile = join(external, id, id, 'db.dump.gcm');
const original = await readFile(remoteFile);
assert.deepEqual(original, await readFile(join(local, id, 'db.dump.gcm')));
assert.deepEqual(await command(['retry', id]), [receipt]);
const last = await readFile(join(state, 'last-ok.json'), 'utf8');
await writeFile(remoteFile, Buffer.concat([original, Buffer.from('alterado')]));
try {
  await command(['retry', id], {}, /ENTREGA_EXTERNA_FALLO/);
  assert.equal(await readFile(join(state, 'last-ok.json'), 'utf8'), last);
} finally { await writeFile(remoteFile, original); }
assert.equal((await command(['check']))[0].event, 'fresh');
await command(['check'], { D43_MAX_AGE_SECONDS: '1' }, /RESPALDO_EXTERNO_VENCIDO/);
console.log('Recepción cotejada, reintento idempotente, alteración rechazada y alerta de antigüedad');

async function blockCapture() {
  const sql = lab.psql();
  let output = '';
  sql.child.stdout.setEncoding('utf8').on('data', (chunk) => { output += chunk; });
  sql.child.stdin.write("BEGIN; LOCK TABLE documentos IN ROW EXCLUSIVE MODE; SELECT 'D43_HELD';\n");
  const deadline = Date.now() + 12000;
  while (!output.includes('D43_HELD') && Date.now() < deadline) await pause(100);
  assert.match(output, /D43_HELD/);
  return async () => {
    sql.child.stdin.end('ROLLBACK;\n');
    await sql.done;
  };
}

let release = await blockCapture();
try {
  await command(['backup'], { D43_CAPTURE_SECONDS: '6' }, /CAPTURA_TIMEOUT/);
  await healthy();
  assert.equal(await exists(lab.captureLock), undefined);
} finally { await release(); }
console.log('Timeout durante la captura: Spring Boot y PostgreSQL recuperados');

release = await blockCapture();
const interruption = processRun(process.execPath, [d42, 'backup', source, local],
  { env: { ...process.env, D42_KEY: (await readFile(secret, 'utf8')).trim() } });
interruption.child.stdin.end();
try {
  const deadline = Date.now() + 15000;
  let stopped = false;
  while (Date.now() < deadline) {
    if (await exists(join(lab.captureLock, 'pending')) &&
        !(await lab.assertService('app', { running: false })).State.Running) {
      stopped = true;
      break;
    }
    await pause(100);
  }
  assert.equal(stopped, true);
  interruption.child.kill('SIGKILL');
  await assert.rejects(interruption.done);
  assert.equal((await command(['recover']))[0].event, 'recovered');
  await healthy();
  assert.equal(await exists(lab.captureLock), undefined);
} finally { await release(); }
console.log('Interrupción con Spring Boot detenido: recuperación mediante registro persistente');
await verifyExternalRestore(root);
