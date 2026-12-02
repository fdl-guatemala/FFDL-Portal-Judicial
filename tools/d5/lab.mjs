import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { chmod, mkdir, readFile, writeFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { externalPath, processRun } from '../d42/lab.mjs';

const repository = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
export const password = 'D5!SoloPruebas2026';

export class DeploymentLab {
  constructor(root, instance) {
    this.root = root;
    this.project = instance.project;
    this.closure = ['compose', '-p', this.project, '--env-file', join(root, 'synthetic.env'),
      '-f', join(repository, 'compose.yaml'), '-f', join(repository, 'compose.prod.yaml'),
      '-f', join(root, 'ports.yaml')];
    this.env = Object.fromEntries(Object.entries(process.env).filter(([name]) =>
      !/^(COMPOSE_|POSTGRES_|SERVER_HOST$|SERVER_BIND_IP$|DOCUMENTOS_HOST_PATH$|DOCKER_HOST$|DOCKER_CONTEXT$)/i.test(name)));
  }

  static async create(path) {
    const root = await externalPath(path);
    await mkdir(root, { mode: 0o700 });
    const documents = join(root, 'documents');
    await mkdir(documents);
    if (process.platform !== 'win32') await chmod(documents, 0o1777);
    const project = 'webjudicial-d5-' + randomBytes(10).toString('hex');
    const record = { project };
    await writeFile(join(root, 'instance.json'), JSON.stringify(record), { flag: 'wx', mode: 0o600 });
    await writeFile(join(root, 'synthetic.env'),
      `POSTGRES_DB=d5_synthetic\nPOSTGRES_USER=d5_fixture\nPOSTGRES_PASSWORD=${randomBytes(24).toString('hex')}\nSERVER_HOST=localhost\nSERVER_BIND_IP=127.0.0.1\nDOCUMENTOS_HOST_PATH='${documents.replaceAll('\\', '/')}'\n`,
      { flag: 'wx', mode: 0o600 });
    await writeFile(join(root, 'ports.yaml'), `services:
  caddy:
    ports: !override
      - target: 80
        host_ip: \${SERVER_BIND_IP}
        protocol: tcp
      - target: 443
        host_ip: \${SERVER_BIND_IP}
        protocol: tcp
`, { flag: 'wx' });
    return new DeploymentLab(root, record);
  }

  static async open(path) {
    const root = await externalPath(path);
    const record = JSON.parse(await readFile(join(root, 'instance.json'), 'utf8'));
    assert.match(record.project, /^webjudicial-d5-[a-f0-9]{20}$/);
    return new DeploymentLab(root, record);
  }

  async docker(args, input) {
    const run = processRun('docker', args, { env: this.env });
    const out = [];
    run.child.stdout.on('data', (chunk) => out.push(chunk));
    run.child.stdin.end(input);
    await run.done;
    return Buffer.concat(out).toString('utf8').trim();
  }

  compose(args, input) {
    return this.docker([...this.closure, ...args], input);
  }

  async inspect(service) {
    const id = await this.compose(['ps', '-a', '-q', service]);
    assert.match(id, /^[a-f0-9]{12,64}$/);
    const [info] = JSON.parse(await this.docker(['inspect', id]));
    assert.equal(info.Config.Labels['com.docker.compose.project'], this.project);
    assert.equal(info.Config.Labels['com.docker.compose.service'], service);
    return info;
  }

  async sql(input) {
    const db = await this.inspect('db');
    assert.ok(db.Mounts.some((volume) => volume.Name === this.project + '_postgres_data'));
    return this.compose(['exec', '-T', 'db', 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1',
      '-U', 'd5_fixture', '-d', 'd5_synthetic'], input);
  }

  async ports() {
    const https = await this.compose(['port', 'caddy', '443']);
    const http = await this.compose(['port', 'caddy', '80']);
    assert.match(https, /^127\.0\.0\.1:\d+$/);
    assert.match(http, /^127\.0\.0\.1:\d+$/);
    return { https: Number(https.split(':')[1]), http: Number(http.split(':')[1]) };
  }

  async ready(services = ['db', 'app', 'caddy'], options = []) {
    await this.compose(['up', '-d', '--no-build', '--wait', '--wait-timeout', '180', ...options, ...services]);
    for (const service of services) {
      const info = await this.inspect(service);
      assert.equal(info.State.Health?.Status, 'healthy');
    }
  }
}

async function init(path) {
  const lab = await DeploymentLab.create(path);
  const label = 'label=com.docker.compose.project=' + lab.project;
  for (const args of [['ps', '-aq'], ['volume', 'ls', '-q'], ['network', 'ls', '-q']]) {
    assert.equal(await lab.docker([...args, '--filter', label]), '');
  }
  await lab.compose(['config', '--quiet']);
  await lab.compose(['build', 'app', 'caddy']);
  await lab.ready(['db']);
  for (const file of ['database/schema.sql', 'database/data.sql']) {
    await lab.sql(await readFile(join(repository, file), 'utf8'));
  }
  const hash = await lab.compose(['run', '--no-deps', '--rm', '-T', '--entrypoint', 'caddy',
    'caddy', 'hash-password', '--plaintext', password]);
  assert.match(hash, /^\$2[aby]\$\d\d\$[./A-Za-z0-9]{53}$/);
  await lab.sql(`
BEGIN;
INSERT INTO sucursales (codigo, nombre) VALUES ('D5A', 'Sucursal sintética A'), ('D5B', 'Sucursal sintética B');
INSERT INTO usuarios (nombre, correo, contrasena_hash, rol_id, sucursal_id)
SELECT r.nombre, fixture.correo || '@d5.invalid', '${hash}', r.id, s.id
FROM (VALUES ('Admin','admin',NULL), ('Asistente','asistente','D5A'), ('Asesor legal','asesor','D5A'),
 ('Gerente de sucursal','gerente','D5A'), ('Gerencia general','general',NULL),
 ('Auditoria','auditoria',NULL), ('Jefe de operaciones','jefe',NULL), ('Asistente','otra','D5B'))
 AS fixture(rol,correo,sucursal)
 JOIN roles r ON r.nombre=fixture.rol LEFT JOIN sucursales s ON s.codigo=fixture.sucursal;
INSERT INTO casos (sucursal_id, correlativo, no_expediente)
SELECT id, 900, 'D5-' || codigo FROM sucursales;
COMMIT;
`);
  await lab.ready();
  console.log(JSON.stringify({ project: lab.project, ...await lab.ports() }));
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  if (process.argv[2] !== 'init' || !process.argv[3]) throw new Error('Uso: node tools/d5/lab.mjs init DIRECTORIO_NUEVO');
  await init(process.argv[3]);
}
