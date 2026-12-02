import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { readFile, writeFile } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { readKey } from '../d42/crypto.mjs';
import { restore } from '../d42/backup.mjs';
import { documentId, here, Lab, png, processRun } from '../d42/lab.mjs';

export async function verifyExternalRestore(root) {
  const source = await Lab.open(join(root, 'synthetic'));
  const status = JSON.parse(await readFile(join(root, 'state', 'last-ok.json'), 'utf8'));
  assert.equal(status.project, source.project);
  const set = join(root, 'external', status.id, status.id);
  const authority = join(root, 'restore-authority');
  const receipts = join(root, 'restore-receipts.json');
  await writeFile(receipts, await source.sql('SELECT json_agg(e) FROM legacy_evidencia_disposicion e;'),
    { flag: 'wx', mode: 0o600 });
  process.env.D42_RECEIPT_KEY = randomBytes(32).toString('base64');
  process.env.D42_CONTROL_KEY = randomBytes(32).toString('base64');
  const signer = processRun(process.platform === 'win32' ? 'powershell.exe' : 'pwsh',
    ['-NoProfile', '-NonInteractive', '-File', join(here, 'fixture-authority.ps1'),
      '-Authority', authority, '-Receipts', receipts, '-Generation', '1']);
  signer.child.stdin.end();
  let pin = '';
  for await (const chunk of signer.child.stdout) pin += chunk;
  await signer.done;
  process.env.D42_EXPECTED_CONTROL = pin.trim();
  const key = readKey((await readFile(join(root, 'test-key'), 'utf8')).trim());

  const blocked = join(root, 'external-quarantine');
  await assert.rejects(restore(set, blocked, key), /AUTORIDAD_DE_PURGAS_REQUERIDA/);
  assert.equal(await (await Lab.open(blocked)).compose(['ps', '-a', '-q', 'app']), '');
  const target = join(root, 'external-restored');
  await restore(set, target, key, authority);
  assert.deepEqual(await readFile(join(target, 'documentos', documentId)), png);
  assert.equal((await (await Lab.open(target)).assertService('app')).State.Health.Status, 'healthy');
  console.log('Restauración desde la copia externa comprobada. Sin evidencia, destino en cuarentena.');
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  if (!process.argv[2]) throw new Error('Indica el directorio del ensayo D4.3');
  await verifyExternalRestore(resolve(process.argv[2]));
}
