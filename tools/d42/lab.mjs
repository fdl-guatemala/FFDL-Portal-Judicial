import { randomBytes } from 'node:crypto';
import { spawn } from 'node:child_process';
import { createReadStream } from 'node:fs';
import { chmod, mkdir, readFile, realpath, writeFile } from 'node:fs/promises';
import { basename, dirname, isAbsolute, relative, resolve, join, sep } from 'node:path';
import { pipeline } from 'node:stream/promises';
import { fileURLToPath } from 'node:url';

export const here = fileURLToPath(new URL('.', import.meta.url));
export const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aJ84AAAAASUVORK5CYII=', 'base64');
export const documentId = '00000000-0000-4000-8000-000000000042';
const composeFile = join(here, 'compose.yaml');
const repository = await realpath(resolve(here, '../..'));
const psql = ['exec', '-T', 'db', 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1', '-U', 'd42_fixture', '-d', 'd42_synthetic'];

export function processRun(command, args, options = {}) {
  const child = spawn(command, args, { windowsHide: true, ...options });
  let errors = '';
  child.stderr?.setEncoding('utf8').on('data', (chunk) => { errors = (errors + chunk).slice(-8000); });
  const done = new Promise((resolve, reject) => {
    child.on('error', reject);
    child.on('close', (code) => {
      if (code === 0) resolve();
      else reject(new Error(`${command} terminó con código ${code}: ${errors.trim()}`));
    });
  });
  done.catch(() => {});
  child.stdin?.on('error', () => {});
  return { child, done };
}

export async function externalPath(path) {
  const absolute = resolve(path);
  const parent = await realpath(dirname(absolute));
  const proposed = join(parent, basename(absolute));
  const target = await realpath(proposed).catch((error) => {
    if (error.code !== 'ENOENT') throw error;
    return proposed;
  });
  const fromRepo = relative(repository, target);
  if (target !== proposed || !fromRepo ||
      (!isAbsolute(fromRepo) && fromRepo !== '..' && !fromRepo.startsWith('..' + sep))) {
    throw new Error('Usa un destino externo al repositorio y sin enlaces simbólicos');
  }
  return target;
}

async function collect(run, data) {
  const output = [];
  run.child.stdout.on('data', (chunk) => output.push(chunk));
  run.child.stdin.end(data);
  await run.done;
  return Buffer.concat(output).toString('utf8').trim();
}

export class Lab {
  constructor(root, metadata) {
    this.root = root;
    this.project = 'webjudicial-d42-' + metadata.id;
    this.kind = metadata.kind;
    this.documents = join(root, 'documentos');
    this.captureLock = join(root, '.captura');
    this.env = Object.fromEntries(Object.entries(process.env).filter(([name]) =>
      !/^(COMPOSE_|D42_)/i.test(name)));
    Object.assign(this.env, {
      D42_INSTANCE: metadata.id,
      D42_PASSWORD: metadata.password,
      D42_DOCUMENTS: this.documents,
    });
  }

  static async create(path, kind) {
    const root = await externalPath(path);
    await mkdir(root, { mode: 0o700 });
    const metadata = { id: randomBytes(12).toString('hex'), password: randomBytes(24).toString('hex'), kind };
    await mkdir(join(root, 'documentos'));
    // El bind es sintético. El directorio padre privado protege el acceso desde el host.
    if (process.platform !== 'win32') await chmod(join(root, 'documentos'), 0o1777);
    await writeFile(join(root, 'instance.json'), JSON.stringify(metadata), { flag: 'wx', mode: 0o600 });
    await writeFile(join(root, '.compose.env'), '', { flag: 'wx', mode: 0o600 });
    const lab = await Lab.open(root);
    const label = 'label=com.docker.compose.project=' + lab.project;
    for (const args of [['ps', '-aq'], ['volume', 'ls', '-q'], ['network', 'ls', '-q']]) {
      if (await lab.docker([...args, '--filter', label])) throw new Error('Proyecto D4.2 ya existente');
    }
    await lab.compose(['config', '--quiet']);
    await lab.compose(['up', '-d', '--wait', '--wait-timeout', '90', 'db']);
    const [network] = JSON.parse(await lab.docker(['network', 'inspect', lab.project + '_isolated']));
    if (!network.Internal || network.Labels?.['com.docker.compose.project'] !== lab.project) {
      throw new Error('Red D4.2 no acreditada');
    }
    await lab.assertService('db');
    return lab;
  }

  static async open(path) {
    const root = await externalPath(path);
    const metadata = JSON.parse(await readFile(join(root, 'instance.json'), 'utf8'));
    if (!/^[a-f0-9]{24}$/.test(metadata.id) || !/^[a-f0-9]{48}$/.test(metadata.password) ||
        !['source', 'restore'].includes(metadata.kind) ||
        await realpath(join(root, 'documentos')) !== join(root, 'documentos')) {
      throw new Error('Instancia sintética D4.2 inválida');
    }
    return new Lab(root, metadata);
  }

  run(args, options) {
    return processRun('docker', ['compose', '--project-name', this.project,
      '--env-file', join(this.root, '.compose.env'), '-f', composeFile, ...args],
    { env: this.env, ...options });
  }

  docker(args) {
    return collect(processRun('docker', args, { env: this.env }));
  }

  compose(args) {
    return collect(this.run(args));
  }

  async assertService(service, { running = true } = {}) {
    const id = await this.compose(['ps', '-a', '-q', service]);
    if (!/^[a-f0-9]{12,64}$/.test(id)) throw new Error(`Servicio D4.2 ausente: ${service}`);
    const [info] = JSON.parse(await this.docker(['inspect', id]));
    const labels = info.Config.Labels;
    if (labels['ffdl.d42'] !== this.env.D42_INSTANCE ||
        labels['com.docker.compose.project'] !== this.project ||
        labels['com.docker.compose.service'] !== service ||
        Object.keys(info.HostConfig.PortBindings ?? {}).length ||
        Object.keys(info.NetworkSettings.Networks).join() !== this.project + '_isolated' ||
        (running && !info.State.Running)) throw new Error(`Servicio D4.2 no acreditado: ${service}`);
    if (service === 'db' && (info.Mounts.length !== 1 ||
        info.Mounts[0].Name !== this.project + '_postgres' ||
        info.Mounts[0].Destination !== '/var/lib/postgresql/data')) throw new Error('Volumen ajeno a D4.2');
    if (service === 'app' && (info.Mounts.length !== 1 || info.Mounts[0].Type !== 'bind' ||
        resolve(info.Mounts[0].Source) !== this.documents ||
        info.Mounts[0].Destination !== '/data/uploads/documentos')) throw new Error('Montaje ajeno a D4.2');
    return info;
  }

  sql(input) {
    return collect(this.run(psql), input + '\n');
  }

  psql() {
    return this.run(psql);
  }

  async executeFile(file, args = psql) {
    const run = this.run(args, { stdio: ['pipe', 'ignore', 'pipe'] });
    await Promise.all([pipeline(createReadStream(file), run.child.stdin), run.done]);
  }

  async startApp() {
    await this.compose(['up', '-d', '--wait', '--wait-timeout', '150', 'app']);
    const info = await this.assertService('app');
    if (info.State.Health?.Status !== 'healthy') throw new Error('Spring Boot no está healthy');
  }
}

export async function init(path) {
  const lab = await Lab.create(path, 'source');
  for (const file of ['../../database/schema.sql', '../../database/data.sql', 'fixture.sql']) {
    await lab.executeFile(resolve(here, file));
  }
  await writeFile(join(lab.documents, documentId), png, { flag: 'wx', mode: 0o644 });
  await lab.startApp();
  return lab;
}
