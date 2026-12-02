import { createCipheriv, createDecipheriv, createHash, randomBytes } from 'node:crypto';
import { createReadStream, createWriteStream } from 'node:fs';
import { open } from 'node:fs/promises';
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';

const nonceSize = 12;
const tagSize = 16;

export function readKey(value) {
  const key = Buffer.from(value ?? '', 'base64');
  if (key.length !== 32 || key.toString('base64') !== value) {
    throw new Error('D42_KEY debe contener 32 bytes aleatorios en Base64');
  }
  return key;
}

export async function digest(file) {
  const hash = createHash('sha256');
  let bytes = 0;
  for await (const chunk of createReadStream(file)) {
    hash.update(chunk);
    bytes += chunk.length;
  }
  return { bytes, sha256: hash.digest('hex') };
}

export async function seal(source, target, key, context) {
  const nonce = randomBytes(nonceSize);
  const cipher = createCipheriv('aes-256-gcm', key, nonce, { authTagLength: tagSize });
  cipher.setAAD(Buffer.from(context));
  async function* encrypted() {
    yield nonce;
    for await (const chunk of createReadStream(source)) yield cipher.update(chunk);
    yield cipher.final();
    yield cipher.getAuthTag();
  }
  await pipeline(Readable.from(encrypted()), createWriteStream(target, { flags: 'wx', mode: 0o600 }));
  const out = await open(target, 'r+');
  try {
    await out.sync();
  } finally {
    await out.close();
  }
}

export async function unseal(source, target, key, context) {
  const input = await open(source, 'r');
  try {
    const { size } = await input.stat();
    if (size <= nonceSize + tagSize) throw new Error('Objeto cifrado incompleto');
    const nonce = Buffer.alloc(nonceSize);
    const tag = Buffer.alloc(tagSize);
    if ((await input.read(nonce, 0, nonceSize, 0)).bytesRead !== nonceSize ||
        (await input.read(tag, 0, tagSize, size - tagSize)).bytesRead !== tagSize) {
      throw new Error('Objeto cifrado incompleto');
    }
    const decipher = createDecipheriv('aes-256-gcm', key, nonce, { authTagLength: tagSize });
    decipher.setAAD(Buffer.from(context));
    decipher.setAuthTag(tag);
    async function* decrypted() {
      const buffer = Buffer.alloc(64 * 1024);
      const end = size - tagSize;
      for (let offset = nonceSize; offset < end;) {
        const { bytesRead } = await input.read(buffer, 0, Math.min(buffer.length, end - offset), offset);
        if (!bytesRead) throw new Error('Objeto cifrado incompleto');
        offset += bytesRead;
        yield decipher.update(buffer.subarray(0, bytesRead));
      }
      yield decipher.final();
    }
    await pipeline(Readable.from(decrypted()), createWriteStream(target, { flags: 'wx', mode: 0o600 }));
  } finally {
    await input.close();
  }
}
