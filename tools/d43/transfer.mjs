import assert from 'node:assert/strict';
import { constants } from 'node:fs';
import { copyFile, lstat, mkdir, mkdtemp, open, readFile, readdir, rename, stat, statfs, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { digest } from '../d42/crypto.mjs';

export const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;

export async function exists(path) {
  return lstat(path).catch((error) => {
    if (error.code !== 'ENOENT') throw error;
    return undefined;
  });
}

export async function requireSpace(path, bytes) {
  const fs = await statfs(path, { bigint: true });
  if (fs.bavail * fs.bsize < bytes) throw new Error('ESPACIO_INSUFICIENTE');
}

export async function inventory(directory) {
  for (const path of [directory, join(directory, 'documentos')]) {
    if (!(await lstat(path)).isDirectory()) throw new Error('ESTRUCTURA_DE_CONJUNTO_INVALIDA');
  }
  assert.deepEqual((await readdir(directory)).sort(), ['db.dump.gcm', 'documentos', 'manifest.json.gcm']);
  const names = ['db.dump.gcm', 'manifest.json.gcm'];
  for (const doc of (await readdir(join(directory, 'documentos'))).sort()) {
    if (!doc.endsWith('.gcm') || !uuid.test(doc.slice(0, -4))) throw new Error('DOCUMENTO_CIFRADO_INVALIDO');
    names.push('documentos/' + doc);
  }
  const files = [];
  for (const name of names) {
    const source = join(directory, name);
    if (!(await lstat(source)).isFile()) throw new Error('OBJETO_CIFRADO_NO_REGULAR');
    const hash = await digest(source);
    if (hash.bytes <= 28) throw new Error('OBJETO_CIFRADO_INCOMPLETO');
    files.push({ name, ...hash });
  }
  return files;
}

async function verify(root, expected) {
  const receipt = join(root, 'receipt.json');
  if (!(await lstat(root)).isDirectory() || !(await lstat(receipt)).isFile()) {
    throw new Error('RECIBO_EXTERNO_INVALIDO');
  }
  assert.deepEqual(JSON.parse(await readFile(receipt, 'utf8')), expected);
  assert.deepEqual(await inventory(join(root, expected.id)), expected.files);
  return (await digest(receipt)).sha256;
}

async function destinationIdentity(root, expected) {
  const info = await stat(root, { bigint: true });
  const marker = join(root, '.webjudicial-d43-destination');
  if (!info.isDirectory() || !(await lstat(marker)).isFile() ||
      (await readFile(marker, 'utf8')).trim() !== expected) throw new Error('DESTINO_EXTERNO_NO_ACREDITADO');
  return `${info.dev}:${info.ino}`;
}

export async function transfer(local, external, id, destination, expectedFiles) {
  if (!uuid.test(id)) throw new Error('ID_DE_CONJUNTO_INVALIDO');
  const identity = await destinationIdentity(external, destination);
  const source = join(local, id);
  const files = await inventory(source);
  assert.deepEqual(files, expectedFiles);
  const receipt = { version: 1, id, destination, files };
  const final = join(external, id);
  if (!(await exists(final))) {
    await requireSpace(external, files.reduce((bytes, file) => bytes + BigInt(file.bytes), 4096n));
    const partial = await mkdtemp(join(external, '.partial-' + id + '-'));
    const payload = join(partial, id);
    await mkdir(payload, { mode: 0o700 });
    await mkdir(join(payload, 'documentos'), { mode: 0o700 });
    for (const { name } of files) {
      const target = join(payload, name);
      await copyFile(join(source, name), target, constants.COPYFILE_EXCL);
      const out = await open(target, 'r+');
      try { await out.sync(); } finally { await out.close(); }
    }
    await writeFile(join(partial, 'receipt.json'), JSON.stringify(receipt),
      { flag: 'wx', mode: 0o600, flush: true });
    await verify(partial, receipt);
    assert.equal(await destinationIdentity(external, destination), identity);
    if (await exists(final)) throw new Error('DESTINO_YA_PUBLICADO');
    await rename(partial, final);
  }
  const sha256 = await verify(final, receipt);
  assert.equal(await destinationIdentity(external, destination), identity);
  return { id, sha256 };
}
