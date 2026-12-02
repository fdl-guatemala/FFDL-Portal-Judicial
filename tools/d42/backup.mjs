import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { createWriteStream } from 'node:fs';
import { chmod, copyFile, lstat, mkdir, mkdtemp, readFile, readdir, rename, rm, writeFile } from 'node:fs/promises';
import { basename, dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';
import { pipeline } from 'node:stream/promises';
import { Lab, externalPath, here, init, processRun } from './lab.mjs';
import { digest, readKey, seal, unseal } from './crypto.mjs';

const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;
const countsSql = "SELECT format('SELECT %L, count(*) FROM %I.%I', tablename, schemaname, tablename) FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename;";
const documentsSql = "SELECT coalesce(json_agg(json_build_object('id', id, 'name', ruta, 'bytes', tamano_bytes) ORDER BY id), '[]') FROM public.documentos;";
const markerSql = "SELECT count(*) FROM public.usuarios WHERE correo = 'd42@example.invalid';";
const dumpArgs = ['exec', '-T', 'db', 'pg_dump', '-U', 'd42_fixture', '-d', 'd42_synthetic', '-Fc', '--no-owner', '--no-acl'];

async function counts(lab) {
  const output = await lab.sql(countsSql.slice(0, -1) + '\n\\gexec');
  return Object.fromEntries(output.split('\n').map((line) => {
    const [table, number] = line.trim().split('|');
    return [table, Number(number)];
  }));
}

async function documents(lab) {
  const rows = JSON.parse(await lab.sql(documentsSql));
  const names = new Set();
  for (const row of rows) {
    if (!uuid.test(row.name) || names.has(row.name) || !Number.isSafeInteger(row.bytes) || row.bytes < 1) {
      throw new Error('Metadatos de documento inválidos o duplicados');
    }
    names.add(row.name);
  }
  return rows;
}

async function fence(lab) {
  const run = lab.psql();
  let output = '';
  const ready = new Promise((resolve, reject) => {
    run.child.stdout.setEncoding('utf8').on('data', (chunk) => {
      output += chunk;
      if (output.includes('D42_FENCED')) resolve();
    });
    run.done.then(() => reject(new Error('Se cerró la barrera SQL')), reject);
  });
  run.child.stdin.write(`BEGIN;
SET LOCAL lock_timeout = '12s';
SELECT format('LOCK TABLE %I.%I IN SHARE MODE', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename
\\gexec
SELECT 'D42_FENCED';
`);
  await ready;
  return async () => {
    run.child.stdin.end("ROLLBACK;\nSELECT 'D42_RELEASED';\n");
    await run.done;
    if (!output.includes('D42_RELEASED')) throw new Error('Se perdió la barrera SQL durante la captura');
  };
}

async function directoryFiles(path) {
  const files = await readdir(path, { withFileTypes: true });
  if (files.some((file) => !file.isFile() || !uuid.test(file.name))) {
    throw new Error('El directorio contiene entradas distintas de archivos UUID regulares');
  }
  return files.map((file) => file.name).sort();
}

async function captureDocuments(lab, stage, rows) {
  const names = await directoryFiles(lab.documents);
  const present = new Set(names);
  const registered = new Map(rows.map((row) => [row.name, row.bytes]));
  for (const name of registered.keys()) {
    if (!present.has(name)) throw new Error(`Archivo faltante: ${name}`);
  }
  const files = [];
  for (const name of names) {
    const original = join(lab.documents, name);
    const staged = join(stage, 'documentos', name);
    if (!(await lstat(original)).isFile()) throw new Error('Archivo no regular');
    await copyFile(original, staged);
    const fingerprint = await digest(staged);
    if (registered.has(name) && registered.get(name) !== fingerprint.bytes) {
      throw new Error(`Tamaño de documento alterado: ${name}`);
    }
    files.push({ name, ...fingerprint, orphan: !registered.has(name) });
  }
  return files;
}

function aad(id, object) {
  return `webjudicial-d42:1:${id}:${object}`;
}

export async function resume(lab, activeCapture = false) {
  if (lab.kind !== 'source') throw new Error('Solo se puede reanudar el origen sintético');
  const marker = join(lab.captureLock, 'pending');
  const { pid } = JSON.parse(await readFile(marker, 'utf8'));
  if (!Number.isSafeInteger(pid) || pid < 1) throw new Error('Registro de recuperación inválido');
  if (!activeCapture) {
    try {
      process.kill(pid, 0);
      throw new Error('La captura sigue activa');
    } catch (error) {
      if (error.code !== 'ESRCH') throw error;
    }
  }
  await lab.assertService('db', { running: false });
  await lab.assertService('app', { running: false });
  await lab.startApp();
}

export async function backup(lab, destination, key, { onFence, signal } = {}) {
  if (lab.kind !== 'source') throw new Error('Origen de respaldo sintético requerido');
  const target = await externalPath(destination);
  const relation = relative(lab.root, target);
  if (!relation || (!isAbsolute(relation) && relation !== '..' && !relation.startsWith('..' + sep))) {
    throw new Error('El repositorio de respaldos debe quedar fuera de la instancia');
  }
  await lab.assertService('db');
  const app = await lab.assertService('app');
  if (app.State.Health?.Status !== 'healthy' || await lab.sql(markerSql) !== '1') {
    throw new Error('Origen sintético D4.2 no acreditado');
  }
  await mkdir(lab.captureLock, { mode: 0o700 });
  const id = randomUUID();
  const start = performance.now();
  let stage;
  let temporary;
  let pending = false;
  let manifest;
  try {
    stage = await mkdtemp(join(lab.captureLock, 'plain-'));
    await mkdir(join(stage, 'documentos'), { mode: 0o700 });
    await writeFile(join(lab.captureLock, 'pending'), JSON.stringify({ id, pid: process.pid }),
      { flag: 'wx', mode: 0o600, flush: true });
    pending = true;
    const downtime = performance.now();
    try {
      await lab.compose(['stop', '--timeout', '30', 'app']);
      const stopped = await lab.assertService('app', { running: false });
      if (stopped.State.Running) throw new Error('Spring Boot sigue activo');
      const release = await fence(lab);
      try {
        const cut = new Date().toISOString();
        signal?.throwIfAborted();
        await onFence?.();
        const rows = await documents(lab);
        const files = await captureDocuments(lab, stage, rows);
        const tableCounts = await counts(lab);
        const dump = join(stage, 'db.dump');
        const run = lab.run(dumpArgs, { stdio: ['ignore', 'pipe', 'pipe'] });
        await Promise.all([
          pipeline(run.child.stdout, createWriteStream(dump, { flags: 'wx', mode: 0o600 })), run.done,
        ]);
        assert.deepEqual(await directoryFiles(lab.documents), files.map((file) => file.name));
        for (const file of files) {
          const { bytes, sha256 } = await digest(join(lab.documents, file.name));
          if (bytes !== file.bytes || sha256 !== file.sha256) throw new Error('Archivo modificado durante la captura');
        }
        manifest = { format: 1, id, cut, postgres: await lab.sql('SHOW server_version;'),
          counts: tableCounts, documents: rows, files, database: await digest(dump) };
      } finally {
        await release();
      }
    } finally {
      await resume(lab, true);
      pending = false;
    }
    const downtimeMs = Math.round(performance.now() - downtime);
    signal?.throwIfAborted();
    await mkdir(target, { recursive: true, mode: 0o700 });
    temporary = await mkdtemp(join(target, '.incomplete-'));
    await mkdir(join(temporary, 'documentos'), { mode: 0o700 });
    await writeFile(join(stage, 'manifest.json'), JSON.stringify(manifest), { flag: 'wx', mode: 0o600 });
    for (const object of ['db.dump', 'manifest.json', ...manifest.files.map((f) => 'documentos/' + f.name)]) {
      signal?.throwIfAborted();
      await seal(join(stage, object), join(temporary, object + '.gcm'), key, aad(id, object));
      const check = join(stage, 'check');
      await unseal(join(temporary, object + '.gcm'), check, key, aad(id, object));
      assert.deepEqual(await digest(check), await digest(join(stage, object)));
      await rm(check);
    }
    signal?.throwIfAborted();
    await rename(temporary, join(target, id));
    temporary = undefined;
    return { id, downtimeMs, elapsedMs: Math.round(performance.now() - start), counts: manifest.counts };
  } finally {
    if (stage) await rm(stage, { recursive: true, force: true });
    if (temporary) await rm(temporary, { recursive: true, force: true });
    if (!pending) await rm(lab.captureLock, { recursive: true, force: true });
  }
}

const legacySql = `
SELECT json_build_object(
  'h2b', EXISTS (SELECT 1 FROM pg_namespace WHERE nspname IN ('historico7a', 'historico7b')),
  'visible', coalesce((SELECT json_agg(id) FROM (
    SELECT id FROM public.legacy_lote UNION SELECT lote_id FROM public.legacy_analisis
    UNION SELECT lote_id FROM public.legacy_evento WHERE lote_id IS NOT NULL
  ) visible), '[]'),
  'receipts', coalesce((SELECT json_agg(e) FROM public.legacy_evidencia_disposicion e), '[]')
);
`;

async function verifyEvidence(lab, authority, stage) {
  if (!authority) throw new Error('AUTORIDAD_DE_PURGAS_REQUERIDA');
  const file = join(stage, 'legacy.json');
  await writeFile(file, await lab.sql(legacySql), { flag: 'wx', mode: 0o600 });
  const executable = process.platform === 'win32' ? 'powershell.exe' : 'pwsh';
  const run = processRun(executable, ['-NoProfile', '-NonInteractive', '-File',
    join(here, 'evidence.ps1'), '-Authority', resolve(authority), '-DatabaseEvidence', file],
  { stdio: ['ignore', 'ignore', 'pipe'] });
  await run.done;
}

export async function restore(set, destination, key, authority) {
  const start = performance.now();
  const source = await externalPath(set);
  const id = basename(source);
  if (!uuid.test(id)) throw new Error('ID de conjunto incompleto o inválido');
  const target = await externalPath(destination);
  const stage = await mkdtemp(join(dirname(target), '.restore-d42-'));
  let lab;
  try {
    await unseal(join(source, 'manifest.json.gcm'), join(stage, 'manifest.json'), key, aad(id, 'manifest.json'));
    const manifest = JSON.parse(await readFile(join(stage, 'manifest.json'), 'utf8'));
    if (manifest.id !== id || manifest.format !== 1 || !/^17\./.test(manifest.postgres) ||
        manifest.files.some((f) => !uuid.test(f.name)) ||
        new Set(manifest.files.map((f) => f.name)).size !== manifest.files.length) {
      throw new Error('Manifiesto incompatible');
    }
    assert.deepEqual((await readdir(source)).sort(), ['db.dump.gcm', 'documentos', 'manifest.json.gcm']);
    assert.deepEqual((await readdir(join(source, 'documentos'))).sort(),
      manifest.files.map((f) => f.name + '.gcm').sort());
    await mkdir(join(stage, 'documentos'), { mode: 0o700 });
    const objects = new Map([['db.dump', manifest.database],
      ...manifest.files.map((file) => ['documentos/' + file.name, file])]);
    for (const [object, expected] of objects) {
      await unseal(join(source, object + '.gcm'), join(stage, object), key, aad(id, object));
      assert.deepEqual(await digest(join(stage, object)), { bytes: expected.bytes, sha256: expected.sha256 });
    }
    lab = await Lab.create(target, 'restore');
    await writeFile(join(lab.root, 'QUARANTINE'), 'Restauración no habilitada.\n',
      { flag: 'wx', mode: 0o600 });
    await lab.executeFile(join(stage, 'db.dump'), ['exec', '-T', 'db', 'pg_restore', '-U', 'd42_fixture',
      '-d', 'd42_synthetic', '--no-owner', '--no-acl', '--exit-on-error', '--single-transaction']);
    assert.equal(await lab.sql(markerSql), '1');
    assert.deepEqual(await counts(lab), manifest.counts);
    assert.deepEqual(await documents(lab), manifest.documents);
    for (const row of manifest.documents) {
      assert.equal(objects.get('documentos/' + row.name)?.bytes, row.bytes);
    }
    for (const file of manifest.files) {
      const targetFile = join(lab.documents, file.name);
      await copyFile(join(stage, 'documentos', file.name), targetFile);
      if (process.platform !== 'win32') await chmod(targetFile, 0o644);
    }
    await verifyEvidence(lab, authority, stage);
    await lab.startApp();
    await rm(join(lab.root, 'QUARANTINE'));
    return { id, project: lab.project, elapsedMs: Math.round(performance.now() - start) };
  } finally {
    await rm(stage, { recursive: true, force: true });
  }
}

async function main() {
  const [command, first, second, third] = process.argv.slice(2);
  if (!first) throw new Error('Uso: init INSTANCIA | backup INSTANCIA REPOSITORIO | restore CONJUNTO INSTANCIA AUTORIDAD | resume INSTANCIA');
  if (command === 'init') return { project: (await init(first)).project };
  if (command === 'resume') {
    const lab = await Lab.open(first);
    await resume(lab);
    await rm(lab.captureLock, { recursive: true, force: true });
    return { project: lab.project };
  }
  if (!second) throw new Error('Indica el destino del respaldo o de la restauración');
  const key = readKey(process.env.D42_KEY);
  if (command === 'backup') {
    const controller = new AbortController();
    const cancel = () => controller.abort(new Error('Captura interrumpida'));
    process.on('SIGINT', cancel);
    process.on('SIGTERM', cancel);
    try {
      return await backup(await Lab.open(first), second, key, { signal: controller.signal });
    } finally {
      process.off('SIGINT', cancel);
      process.off('SIGTERM', cancel);
    }
  }
  if (command === 'restore') return restore(first, second, key, third);
  throw new Error('Comando D4.2 desconocido');
}

if (process.argv[1] && resolve(process.argv[1]) === join(here, 'backup.mjs')) {
  main().then((result) => console.log(JSON.stringify(result))).catch((error) => {
    console.error(error.message);
    process.exitCode = 1;
  });
}
