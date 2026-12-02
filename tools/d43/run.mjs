import { randomUUID } from 'node:crypto';
import { readFile, rename, writeFile } from 'node:fs/promises';
import { isAbsolute, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { readKey } from '../d42/crypto.mjs';
import { externalPath, Lab, processRun } from '../d42/lab.mjs';
import { exists, inventory, requireSpace, transfer, uuid } from './transfer.mjs';

const here = fileURLToPath(new URL('.', import.meta.url));
const script = join(here, 'run.mjs');
const d42 = join(here, '../d42/backup.mjs');
const env = process.env;
const seconds = (name, fallback) => {
  const value = env[name] ?? fallback;
  if (!/^[1-9][0-9]{0,6}$/.test(value ?? '') || Number(value) > 2147483) {
    throw new Error('VARIABLE_INVALIDA_' + name);
  }
  return Number(value) * 1000;
};
const absolute = (name) => {
  if (!env[name] || !isAbsolute(env[name])) throw new Error('RUTA_ABSOLUTA_REQUERIDA_' + name);
  return resolve(env[name]);
};
const guardId = (id) => {
  if (!uuid.test(id ?? '')) throw new Error('ID_DE_CONJUNTO_INVALIDO');
  return id;
};
const json = async (path) => JSON.parse(await readFile(path, 'utf8'));
const cleanEnv = Object.fromEntries(Object.entries(env).filter(([name]) =>
  !/^(D42_|D43_KEY_FILE$|CREDENTIALS_DIRECTORY$)/i.test(name)));

async function run(executable, args, label, timeout, { signal, key, input } = {}) {
  signal?.throwIfAborted();
  const grace = seconds('D43_GRACE_SECONDS', '15');
  const separateGroup = process.platform !== 'win32';
  const { child, done } = processRun(executable, args, {
    detached: separateGroup,
    env: key ? { ...cleanEnv, D42_KEY: key } : cleanEnv,
  });
  let stdout = '';
  child.stdout.setEncoding('utf8').on('data', (chunk) => {
    stdout = (stdout + chunk).slice(-65536);
  });
  child.stdin.end(input);
  let reason;
  let hardLimit;
  function forceStop() {
    if (separateGroup && child.pid) {
      try { process.kill(-child.pid, 'SIGKILL'); } catch (error) {
        if (error.code !== 'ESRCH') child.kill('SIGKILL');
      }
    } else child.kill('SIGKILL');
  }
  function stop(message) {
    if (reason) return;
    reason = new Error(label + '_' + message);
    child.kill('SIGTERM');
    hardLimit = setTimeout(forceStop, grace);
  }
  const cancel = () => stop('INTERRUMPIDO');
  const deadline = setTimeout(() => stop('TIMEOUT'), timeout);
  signal?.addEventListener('abort', cancel, { once: true });
  try {
    await done;
    if (reason) throw reason;
    return stdout.trim();
  } catch {
    throw reason ?? new Error(label + '_FALLO');
  } finally {
    clearTimeout(deadline);
    clearTimeout(hardLimit);
    if (reason && separateGroup) forceStop();
    signal?.removeEventListener('abort', cancel);
  }
}

async function alert(event, code, id) {
  const record = JSON.stringify({ component: 'webjudicial-backup', at: new Date().toISOString(), event, code, id });
  console.error(record);
  if (!env.D43_ALERT_HOOK) return;
  try {
    await run(absolute('D43_ALERT_HOOK'), [], 'ALERTA', seconds('D43_ALERT_SECONDS', '10'), { input: record + '\n' });
  } catch {
    console.error(JSON.stringify({ component: 'webjudicial-backup', event: 'alert-hook-failed' }));
  }
}

async function sourceLab() {
  const lab = await Lab.open(absolute('D43_SOURCE'));
  if (lab.kind !== 'source') throw new Error('ORIGEN_SINTETICO_REQUERIDO');
  return lab;
}

async function recover(lab) {
  if (!(await exists(lab.captureLock))) return;
  if (!(await exists(join(lab.captureLock, 'pending')))) throw new Error('CAPTURA_SIN_REGISTRO_REQUIERE_REVISION');
  await run(process.execPath, [d42, 'resume', lab.root], 'REANUDACION', seconds('D43_RECOVERY_SECONDS', '180'));
  console.log(JSON.stringify({ event: 'recovered', project: lab.project }));
}

async function writeRecord(target, value) {
  const partial = target + '.' + randomUUID() + '.tmp';
  await writeFile(partial, JSON.stringify(value), { flag: 'wx', mode: 0o600, flush: true });
  await rename(partial, target);
}

function disjoint(paths) {
  for (const first of paths) {
    for (const second of paths.filter((path) => path !== first)) {
      const delta = relative(first, second);
      if (!delta || (!isAbsolute(delta) && delta !== '..' && !delta.startsWith('..' + sep))) {
        throw new Error('RUTAS_D43_SUPERPUESTAS');
      }
    }
  }
  if (new Set(paths).size !== paths.length) throw new Error('RUTAS_D43_SUPERPUESTAS');
}

async function storage(lab) {
  const local = await externalPath(absolute('D43_LOCAL_ROOT'));
  const state = await externalPath(absolute('D43_STATE'));
  const external = absolute('D43_EXTERNAL_ROOT');
  disjoint([lab.root, local, state, external]);
  if (!/^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/.test(env.D43_EXTERNAL_ID ?? '')) {
    throw new Error('IDENTIDAD_EXTERNA_INVALIDA');
  }
  return { local, state, external, destination: env.D43_EXTERNAL_ID, project: lab.project };
}

async function publish(config, id, signal) {
  const record = await json(join(config.state, id + '.json'));
  if (record.id !== id || record.project !== config.project) throw new Error('REGISTRO_DE_CAPTURA_INVALIDO');
  const raw = await run(process.execPath, [script, 'transfer-worker', id], 'ENTREGA_EXTERNA',
    seconds('D43_TRANSFER_SECONDS', '900'), { signal });
  const receipt = JSON.parse(raw);
  if (receipt.id !== id || !/^[a-f0-9]{64}$/.test(receipt.sha256)) throw new Error('RECIBO_EXTERNO_INVALIDO');
  const target = join(config.state, 'last-ok.json');
  const last = await exists(target) ? await json(target) : undefined;
  if (!last || last.project !== config.project || last.destination !== config.destination ||
      Date.parse(record.capturedNotBefore) >= Date.parse(last.capturedNotBefore)) {
    await writeRecord(target, { id, project: config.project, destination: config.destination,
      capturedNotBefore: record.capturedNotBefore, verifiedAt: new Date().toISOString(), receipt: receipt.sha256 });
  }
  console.log(JSON.stringify({ event: 'verified-external', id, receipt: receipt.sha256 }));
}

async function main(mode, argument, signal) {
  const lab = await sourceLab();
  if (mode === 'recover' || mode === 'finalize') {
    await recover(lab);
    if (mode === 'finalize' && ['timeout', 'signal', 'core-dump', 'watchdog'].includes(env.SERVICE_RESULT)) {
      await alert('systemd-failure', env.SERVICE_RESULT);
    }
    return;
  }
  const config = await storage(lab);
  if (mode === 'check') {
    const target = join(config.state, 'last-ok.json');
    if (!(await exists(target))) throw new Error('SIN_RESPALDO_EXTERNO_VERIFICADO');
    const status = await json(target);
    const timestamp = Date.parse(status.capturedNotBefore);
    if (status.destination !== config.destination || status.project !== config.project ||
        !uuid.test(status.id ?? '') || !/^[a-f0-9]{64}$/.test(status.receipt ?? '') ||
        !Number.isFinite(timestamp) || timestamp > Date.now()) throw new Error('ESTADO_DE_FRESCURA_INVALIDO');
    if (Date.now() - timestamp >= seconds('D43_MAX_AGE_SECONDS')) throw new Error('RESPALDO_EXTERNO_VENCIDO');
    console.log(JSON.stringify({ event: 'fresh', id: status.id }));
    return;
  }
  if (mode === 'transfer-worker') {
    const id = guardId(argument);
    const record = await json(join(config.state, id + '.json'));
    if (record.project !== config.project || record.id !== id) throw new Error('REGISTRO_DE_CAPTURA_INVALIDO');
    const external = await externalPath(config.external);
    disjoint([lab.root, config.local, config.state, external]);
    console.log(JSON.stringify(await transfer(config.local, external, id, config.destination, record.files)));
    return;
  }
  if (mode === 'retry') {
    await recover(lab);
    await publish(config, guardId(argument), signal);
    return;
  }
  if (mode !== 'backup') throw new Error('MODO_D43_INVALIDO');
  await recover(lab);
  if (!/^[1-9][0-9]{0,21}$/.test(env.D43_MIN_LOCAL_BYTES ?? '')) throw new Error('D43_MIN_LOCAL_BYTES_INVALIDO');
  for (const path of [lab.root, config.local, config.state]) {
    if (!(await exists(path))?.isDirectory()) throw new Error('DIRECTORIO_LOCAL_D43_NO_DISPONIBLE');
    await requireSpace(path, BigInt(env.D43_MIN_LOCAL_BYTES));
  }
  const credential = env.CREDENTIALS_DIRECTORY ? join(env.CREDENTIALS_DIRECTORY, 'd42-key') : absolute('D43_KEY_FILE');
  const key = (await readFile(credential, 'utf8')).trim();
  readKey(key);
  const capturedNotBefore = new Date().toISOString();
  let raw;
  try {
    raw = await run(process.execPath, [d42, 'backup', lab.root, config.local], 'CAPTURA',
      seconds('D43_CAPTURE_SECONDS', '900'), { signal, key });
  } finally {
    await recover(lab);
  }
  const result = JSON.parse(raw);
  const id = guardId(result.id);
  const files = await inventory(join(config.local, id));
  await writeRecord(join(config.state, id + '.json'), { id, project: config.project, capturedNotBefore, files });
  console.log(JSON.stringify({ event: 'captured-local', id }));
  await publish(config, id, signal);
}

const [mode, argument] = process.argv.slice(2);
const controller = new AbortController();
process.on('SIGINT', () => controller.abort(new Error('INTERRUMPIDO')));
process.on('SIGTERM', () => controller.abort(new Error('INTERRUMPIDO')));
try {
  await main(mode, argument, controller.signal);
} catch (error) {
  const message = /^[A-Z0-9_]+$/.test(error.message) ? error.message : 'ERROR_D43';
  if (mode !== 'transfer-worker') await alert(mode === 'check' ? 'stale' : 'failure', message, argument);
  process.exitCode = 1;
}
