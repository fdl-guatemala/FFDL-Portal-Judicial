import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { request as httpRequest } from 'node:http';
import { DeploymentLab, password } from './lab.mjs';
import { png } from '../d42/lab.mjs';
import { client, connection, login } from './https.mjs';

const lab = await DeploymentLab.open(process.argv[2]);
const suffix = randomBytes(3).toString('hex');
const print = (group, detail) => console.log(JSON.stringify({ group, detail }));
let server = await connection(lab);
const rootCA = server.ca;
const guest = client(server);
const ok = async (who, path, options) => (await who(path, options)).json();
const post = (who, path, json, status = 201) => ok(who, path, { method: 'POST', json, status });
const forbid = (who, path, method = 'GET', json) => who(path, { method, json, status: [403, 404] });

const redirect = await new Promise((resolve, reject) => {
  const req = httpRequest({ hostname: '127.0.0.1', port: server.http, path: '/', headers: { Host: 'localhost' } },
    (res) => { res.resume(); resolve(res); });
  req.on('error', reject);
  req.end();
});
assert.equal(redirect.statusCode, 308);
assert.equal(new URL(redirect.headers.location).protocol, 'https:');
const home = await guest('/');
assert.deepEqual(home.content, (await guest('/casos')).content);
const main = home.content.toString().match(/src="(main-[^"]+\.js)"/)?.[1];
assert.ok(main);
assert.match((await guest('/' + main)).headers['content-type'], /javascript/);
assert.equal(server.certificates.size, 1);
await guest('/api/auth/me', { status: 401 });
await guest('/api/auth/login', { method: 'POST', status: 403, json: {} });
await guest('/api/auth/csrf', { status: 204 });
await guest('/api/auth/login', { method: 'POST', status: 401,
  json: { correo: 'admin@d5.invalid', contrasena: 'sintetica-incorrecta' } });
print('TLS, SPA, CSRF', '308, CA y nombre validados, recarga, bundle, 401 invitado, 403 sin CSRF, 401 credencial inválida');

const roles = {
  admin: 'Admin', asistente: 'Asistente', asesor: 'Asesor legal', gerente: 'Gerente de sucursal',
  general: 'Gerencia general', auditoria: 'Auditoria', jefe: 'Jefe de operaciones', otra: 'Asistente',
};
const clients = {};
for (const [account, role] of Object.entries(roles)) {
  clients[account] = client(server);
  assert.equal((await login(clients[account], account, password)).usuario.rol, role);
  assert.equal((await ok(clients[account], '/api/auth/me')).usuario.rol, role);
}
const { admin, asistente, asesor, gerente, general, auditoria, jefe, otra } = clients;
const base = await ok(admin, '/api/casos');
const caseA = base.find((item) => item.noExpediente === 'D5-D5A');
const caseB = base.find((item) => item.noExpediente === 'D5-D5B');
assert.ok(caseA && caseB);
for (const [who, visible, hidden] of [[asistente, caseA, caseB], [asesor, caseA, caseB],
  [gerente, caseA, caseB], [otra, caseB, caseA]]) {
  const cases = await ok(who, '/api/casos');
  assert.ok(cases.some((item) => item.id === visible.id));
  assert.ok(!cases.some((item) => item.id === hidden.id));
  await forbid(who, '/api/casos/' + hidden.id);
}
for (const who of [general, auditoria, jefe]) {
  const cases = await ok(who, '/api/casos');
  assert.ok([caseA.id, caseB.id].every((id) => cases.some((item) => item.id === id)));
}
for (const who of [gerente, general, auditoria, jefe]) await forbid(who, '/api/casos', 'POST', {});
for (const who of [asistente, asesor]) await forbid(who, '/api/casos/' + caseB.id, 'PUT', { version: caseB.version });
print('Roles y sucursales', '7 roles y 8 cuentas; lectura global/local, exclusión de fichas ajenas y escritura denegada');

const fresh = await post(asistente, '/api/casos', { sucursalId: caseA.sucursalId, noExpediente: 'D5-' + suffix,
  demandaPresentada: false });
const { caso: created } = await post(asistente, '/api/casos/' + fresh.id + '/grupo', {
  versionCaso: fresh.version, grupo: { codigo: 'D5-' + suffix, nombre: 'Grupo sintético' },
});
assert.ok(created.grupoId);
const group = await ok(asesor, '/api/grupos/' + created.grupoId);
assert.equal(group.codigo, 'D5-' + suffix);
await forbid(otra, '/api/grupos/' + group.id);
await forbid(asistente, '/api/grupos', 'POST', { codigo: 'D5-INDEP', nombre: 'No autorizado' });
await forbid(admin, '/api/grupos/' + group.id, 'DELETE');
const defendant = await post(asesor, '/api/demandados', { casoId: created.id, nombre: 'Demandado ' + suffix, capital: 750 });
const action = await post(asesor, '/api/actuaciones',
  { casoId: created.id, descripcion: 'Actuación sintética ' + suffix, fecha: '2026-01-02' });
assert.equal((await ok(asistente, '/api/demandados/' + defendant.id)).casoId, created.id);
assert.equal((await ok(asistente, '/api/actuaciones/' + action.id)).casoId, created.id);
for (const [entity, id] of [['demandados', defendant.id], ['actuaciones', action.id]]) {
  await forbid(otra, `/api/${entity}/${id}`);
  await forbid(admin, `/api/${entity}/${id}`, 'DELETE');
}
await forbid(admin, '/api/casos/' + created.id, 'DELETE');
print('Expedientes, grupos, demandados y actuaciones', 'Altas, vínculos, lecturas, alcance por sucursal y eliminación física denegada');

const categories = await ok(asistente, '/api/categorias-documentos');
const boundary = 'D5Boundary' + suffix;
const field = (name, value) => Buffer.from(`--${boundary}\r\nContent-Disposition: form-data; name="${name}"\r\n\r\n${value}\r\n`);
const parts = [field('casoId', created.id), field('demandadoId', defendant.id), field('categoriaId', categories[0].id),
  Buffer.from(`--${boundary}\r\nContent-Disposition: form-data; name="archivo"; filename="d5.png"\r\nContent-Type: image/png\r\n\r\n`)];
const upload = (bytes, status) => asistente('/api/documentos', {
  method: 'POST', status, raw: Buffer.concat([...parts, bytes, Buffer.from(`\r\n--${boundary}--\r\n`)]),
  headers: { 'Content-Type': 'multipart/form-data; boundary=' + boundary },
});
await upload(Buffer.from('no PNG'), 400);
const document = (await upload(png, 201)).json();
const download = await asesor('/api/documentos/' + document.id + '/descargar');
assert.deepEqual(download.content, png);
assert.match(download.headers['content-type'], /image\/png/);
await forbid(otra, '/api/documentos/' + document.id + '/descargar');
await forbid(admin, '/api/documentos/' + document.id, 'DELETE');
print('Documentos', 'Multipart real, formato inválido 400, descarga exacta y bloqueo entre sucursales');

await ok(gerente, '/api/estados');
const catalog = await post(asistente, '/api/tiposJuicio', { nombre: 'Juicio D5 ' + suffix });
assert.equal((await ok(asesor, '/api/tiposJuicio/' + catalog.id)).id, catalog.id);
await forbid(asistente, '/api/tiposJuicio/' + catalog.id, 'DELETE');
await admin('/api/tiposJuicio/' + catalog.id, { method: 'DELETE', status: 204 });
const user = await post(admin, '/api/usuarios', { nombre: 'Usuario D5 ' + suffix,
  correo: suffix + '@d5.invalid', contrasena: password, rolId: (await ok(general, '/api/auth/me')).usuario.rolId, activo: true });
const visibleUser = await ok(admin, '/api/usuarios/' + user.id);
assert.ok(!('contrasena' in visibleUser) && !('contrasenaHash' in visibleUser));
await forbid(asistente, '/api/usuarios');
await forbid(auditoria, '/api/auditoria');
const audit = await ok(admin, '/api/auditoria');
assert.ok((Array.isArray(audit) ? audit : audit.content).length > 0);
print('Catálogos, usuarios, auditoría', 'Catálogo creado por editor y eliminado por Admin, cuenta sin secretos en JSON y auditoría reservada a Admin');

await ok(gerente, '/api/reportes/catalogo');
const report = { entidad: 'expedientes', columnas: ['sucursal', 'correlativo'], pagina: 0, tamano: 25 };
const preview = await post(gerente, '/api/reportes/previsualizar', report, 200);
assert.ok(preview.total >= 2);
assert.ok(preview.filas.every(([branch]) => branch === 'D5A'));
const workbook = await gerente('/api/reportes/exportar', { method: 'POST', json: { hojas: [
  { entidad: 'expedientes', columnas: ['correlativo'] },
  { entidad: 'documentos', columnas: ['nombre'] },
] }, headers: { Accept: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' } });
assert.match(workbook.headers['content-type'], /spreadsheetml/);
assert.equal(workbook.content.subarray(0, 4).toString('hex'), '504b0304');
assert.ok(workbook.content.includes(Buffer.from('xl/workbook.xml')));
await gerente('/api/reportes/previsualizar', { method: 'POST', json: { entidad: 'inexistente' }, status: 400 });
print('Reportes Excel', { previewRows: preview.total, workbookBytes: workbook.content.length });

const update = { version: created.version, sucursalId: created.sucursalId, correlativo: created.correlativo,
  demandaPresentada: false, grupoId: group.id };
const revisions = await Promise.all(['uno', 'dos'].map((value) => asistente('/api/casos/' + created.id, {
  method: 'PUT', json: { ...update, noExpediente: 'D5-' + suffix + '-' + value }, status: [200, 409],
})));
assert.deepEqual(revisions.map((response) => response.status).sort(), [200, 409]);
const winner = revisions.find((response) => response.status === 200).json();
assert.equal((await ok(admin, '/api/casos/' + created.id)).noExpediente, winner.noExpediente);
await admin('/api/casos/2147483647', { status: 404 });
print('Concurrencia y errores', 'Dos PUT simultáneos con la misma versión: 200 y 409; se conserva el ganador y se devuelve 404 cuando corresponde');

const legacyId = '00000000-0000-4000-8000-000000000055';
const legacyBefore = await lab.sql('SELECT count(*) FROM legacy_lote;');
const casesBefore = await lab.sql('SELECT count(*) FROM casos;');
await forbid(admin, '/api/legacy/previews/' + legacyId);
await forbid(admin, '/api/legacy/preparaciones/' + legacyId);
await forbid(admin, '/api/legacy/preparaciones', 'POST', {});
const historicalPath = '/api/importaciones/excel-abogado/analisis/' + legacyId + '/migracion-laboratorio';
const historical = await admin(historicalPath, { status: 404 });
assert.equal(historical.json().code, 'MIGRATION_DISABLED');
const blocked = await admin(historicalPath, { method: 'POST', status: 404,
  json: { requestId: legacyId, planId: 'fixture-d5', sha256: '0'.repeat(64), confirmed: true } });
assert.equal(blocked.json().code, 'MIGRATION_DISABLED');
assert.equal((await ok(admin, '/api/auth/me')).vistaPrevia.disponible, false);
assert.equal((await ok(asistente, '/api/auth/me')).historicalExcel, false);
assert.equal(await lab.sql('SELECT count(*) FROM legacy_lote;'), legacyBefore);
assert.equal(await lab.sql('SELECT count(*) FROM casos;'), casesBefore);
print('Legacy y H2B', { historicalStatus: historical.status, legacyWrites: 0 });

for (const path of ['/api/casos/pagina', '/api/actuaciones/pagina', '/api/reportes/catalogo']) {
  await admin(path);
  const timings = [];
  for (let index = 0; index < 20; index++) {
    const start = performance.now();
    await admin(path);
    timings.push(performance.now() - start);
  }
  timings.sort((a, b) => a - b);
  print('Latencia HTTPS', { path, n: timings.length, medianMs: Math.round(timings[9]), p95Ms: Math.round(timings[18]) });
}

await asistente('/api/auth/logout', { method: 'POST', status: 204 });
await asistente('/api/auth/me', { status: 401 });
const storage = async () => Object.fromEntries(await Promise.all(['db', 'app', 'caddy'].map(async (name) => {
  const info = await lab.inspect(name);
  return [name, { id: info.Id, mounts: info.Mounts.map((m) => [m.Source, m.Destination]).sort() }];
})));
const initial = await storage();
await lab.compose(['stop', 'app']);
try {
  await guest('/api/auth/me', { status: 502 });
  await guest('/');
} finally {
  await lab.ready();
}
admin.reconnect(await connection(lab));
await admin('/api/auth/me', { status: 401 });
const afterRestart = await storage();
assert.deepEqual(afterRestart, initial);
const restored = client(await connection(lab));
await login(restored, 'admin', password);
assert.deepEqual((await restored('/api/documentos/' + document.id + '/descargar')).content, png);
await lab.compose(['restart', 'db', 'caddy']);
await lab.ready();
assert.deepEqual(await storage(), initial);
restored.reconnect(await connection(lab));
assert.equal((await ok(restored, '/api/casos/' + created.id)).noExpediente, winner.noExpediente);
print('Interrupción y reinicio', 'API 502 con Angular accesible; recuperación 200, reinicio de los tres servicios y documento intacto');

await lab.ready(['db', 'app', 'caddy'], ['--force-recreate']);
server = await connection(lab);
const persisted = client(server);
await login(persisted, 'admin', password);
const afterRecreate = await storage();
for (const service of Object.keys(initial)) {
  assert.notEqual(afterRecreate[service].id, initial[service].id);
  assert.deepEqual(afterRecreate[service].mounts, initial[service].mounts);
}
assert.equal(server.ca, rootCA);
assert.equal((await ok(persisted, '/api/casos/' + created.id)).noExpediente, winner.noExpediente);
assert.equal((await ok(persisted, '/api/usuarios/' + user.id)).id, user.id);
assert.deepEqual((await persisted('/api/documentos/' + document.id + '/descargar')).content, png);
print('Recreación y persistencia', 'Tres IDs nuevos, mismos montajes, caso y usuario conservados, documento idéntico');
