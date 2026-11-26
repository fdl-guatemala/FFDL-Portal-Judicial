// HTTPS local to the real Spring process, using a private Chrome profile and synthetic data.
import assert from 'node:assert/strict';
import { spawn, execFileSync } from 'node:child_process';
import { createHash, X509Certificate } from 'node:crypto';
import { once } from 'node:events';
import { createServer } from 'node:https';
import { request } from 'node:http';
import { mkdtemp, readFile, rm, stat, writeFile } from 'node:fs/promises';
import { resolve, sep } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';

const [modo, destino] = process.argv.slice(2);
const lab = process.env.LEGACY_3D3_ROOT;
const root = resolve(lab, 'angular/browser');
const db = new URL(process.env.LEGACY_3D3_URL.replace(/^jdbc:/, ''));
const puerto = Number(destino);
assert.ok(['preparacion', 'dev', 'judicial'].includes(modo) && puerto > 1024 && db.hostname === '127.0.0.1');
assert.match(db.pathname, /^\/legacy3d1_[a-f0-9]{12}$/);
const base = '/api/legacy/preparaciones';
const preview = '/api/legacy/previews';
const vistaCuenta = '/legacy-financiero';
const rutaLotes = vistaCuenta + '/lotes';
const mime = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css',
  '.png': 'image/png', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
const key = await readFile(resolve(lab, 'tls.key'));
const cert = await readFile(resolve(lab, 'tls.crt'));
const pin = createHash('sha256').update(new X509Certificate(cert).publicKey
  .export({ type: 'spki', format: 'der' })).digest('base64');
let retener = null, held = null;
const server = createServer({ key, cert }, async (req, res) => {
  try {
    const path = new URL(req.url, 'https://127.0.0.1').pathname;
    if (path.startsWith('/api/')) {
      const proxy = request({ hostname: '127.0.0.1', port: puerto, path: req.url,
        method: req.method, headers: req.headers }, (reply) => {
        const forward = () => { if (!res.destroyed) {
          res.writeHead(reply.statusCode, reply.headers);
          reply.pipe(res);
        } else reply.resume(); };
        if (retener === path && req.method === 'GET') {
          retener = null;
          held = forward;
        } else forward();
      });
      proxy.on('error', () => res.destroy());
      req.pipe(proxy);
      return;
    }
    let file = resolve(root, '.' + path);
    if (!(file + sep).startsWith(root + sep)) return res.writeHead(403).end();
    try { if (!(await stat(file)).isFile()) file = resolve(root, 'index.html'); }
    catch { file = resolve(root, 'index.html'); }
    res.writeHead(200, { 'Content-Type': mime[file.slice(file.lastIndexOf('.'))] ?? 'application/octet-stream',
      'Cache-Control': 'no-store' });
    res.end(await readFile(file));
  } catch { res.writeHead(500).end(); }
});
await new Promise((ok, error) => { server.once('error', error); server.listen(0, '127.0.0.1', ok); });
const origin = 'https://127.0.0.1:' + server.address().port;
const profile = await mkdtemp(resolve(lab, 'chrome-'));
const chrome = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
  '--headless=new', '--no-first-run', '--disable-background-networking', '--disable-extensions',
  '--remote-debugging-port=0', '--ignore-certificate-errors-spki-list=' + pin,
  '--user-data-dir=' + profile, 'about:blank',
], { stdio: 'ignore', windowsHide: true });
let socket, paso = 'inicio';

async function until(fn, name = paso) {
  for (let i = 0; i < 180; i++) {
    try { const value = await fn(); if (value) return value; } catch {}
    await delay(100);
  }
  throw Error('Tiempo agotado: ' + name);
}

function sql(statement) {
  return execFileSync(process.env.LEGACY_3D3_PSQL, ['-h', '127.0.0.1', '-p', db.port,
    '-d', db.pathname.slice(1), '-U', 'legacy_fixture', '-w', '-XqAt', '-v', 'ON_ERROR_STOP=1',
    '-c', statement], { encoding: 'utf8', windowsHide: true, env: {
    ...process.env, PGPASSWORD: process.env.LEGACY_3D3_FIXTURE_PASSWORD,
  } }).trim();
}

try {
  const port = await until(async () => (await readFile(resolve(profile, 'DevToolsActivePort'), 'utf8')).split('\n')[0].trim());
  const connection = await (await fetch('http://127.0.0.1:' + port + '/json/version')).json();
  socket = new WebSocket(connection.webSocketDebuggerUrl);
  await new Promise((ok, error) => { socket.onopen = ok; socket.onerror = error; });
  const pending = new Map(), red = new Map();
  let seq = 0;
  socket.onmessage = ({ data }) => {
    const msg = JSON.parse(data);
    if (pending.has(msg.id)) { pending.get(msg.id)(msg); pending.delete(msg.id); }
    if (msg.method === 'Network.responseReceived') red.get(msg.sessionId)?.push(msg.params);
  };
  function cdp(method, params = {}, sessionId) {
    const id = ++seq;
    return new Promise((ok, error) => {
      pending.set(id, msg => msg.error ? error(Error(method + ': ' + msg.error.message)) : ok(msg.result));
      socket.send(JSON.stringify({ id, method, params, sessionId }));
    });
  }
  async function browser() {
    const { browserContextId } = await cdp('Target.createBrowserContext');
    const { targetId } = await cdp('Target.createTarget', { url: 'about:blank', browserContextId });
    const { sessionId } = await cdp('Target.attachToTarget', { targetId, flatten: true });
    const call = (m, p = {}) => cdp(m, p, sessionId);
    red.set(sessionId, []);
    await call('Network.enable');
    const evaluate = async (expression, returnByValue = true) => {
      const result = await call('Runtime.evaluate', { expression, awaitPromise: true, returnByValue });
      if (result.exceptionDetails) throw Error('Error en evaluación de navegador');
      return returnByValue ? result.result.value : result.result.objectId;
    };
    return {
      call, evaluate, events: red.get(sessionId),
      nav: path => call('Page.navigate', { url: origin + path }),
      has: text => until(() => evaluate(`document.body.innerText.includes(${JSON.stringify(text)})`), text),
      click: selector => evaluate(`(() => { const e=document.querySelector(${JSON.stringify(selector)}); e.focus(); e.click(); })()`),
      async api(path, options = {}) {
        return evaluate(`(async()=>{const p=${JSON.stringify(path)},o=${JSON.stringify(options)};
          if(o.csrf) { await fetch('/api/auth/csrf'); o.headers={ ...o.headers,
            'X-XSRF-TOKEN':o.token ?? decodeURIComponent(document.cookie.match(/(?:^|; )__Host-XSRF-TOKEN=([^;]+)/)?.[1] ?? '') }; }
          if(o.body) {o.headers={...o.headers,'Content-Type':'application/json'}; o.body=JSON.stringify(o.body);}
          const r=await fetch(p,o); const body=await r.text();
          return { status:r.status, cache:r.headers.get('Cache-Control'), body:body?JSON.parse(body):null };})()`);
      },
    };
  }
  async function login(b, alias) {
    paso = 'autenticación ' + alias;
    await b.nav(vistaCuenta);
    await b.has('Bienvenido');
    await b.evaluate(`(() => { for (const [s,v] of [['input[type=email]',${JSON.stringify(alias + '@example.test')}],
      ['input[type=password]',${JSON.stringify(process.env.LEGACY_3D3_USER_PASSWORD)}]]) {
      const e=document.querySelector(s); e.value=v; e.dispatchEvent(new Event('input',{bubbles:true})); } })()`);
    await b.click('button[type=submit]');
    if (alias === 'tres') {
      await until(() => b.evaluate('location.pathname !== "/login"'));
      await b.nav(vistaCuenta);
      await b.has('Acceso denegado');
      return;
    }
    await b.has('Archivo financiero');
    const me = await b.api('/api/auth/me');
    assert.equal(me.status, 200);
    assert.equal(me.body.usuario.rol, 'Admin');
    assert.equal(await b.evaluate('document.cookie.includes("__Host-FFDL-SESSION")'), false);
  }
  async function subir(b, file) {
    paso = 'carga ' + file;
    const first = b.events.length;
    const input = await b.evaluate('document.querySelector("input[type=file]")', false);
    await b.call('DOM.setFileInputFiles', { files: [resolve(lab, file + '.xlsx')], objectId: input });
    await b.click('.upload button.primary');
    const event = await until(() => b.events.slice(first).find(x => x.response.url === origin+preview), paso);
    assert.equal(event.response.status, 201);
    let raw;
    await until(async () => { raw = await b.call('Network.getResponseBody', { requestId: event.requestId }); return raw; }, paso);
    return JSON.parse(raw.body);
  }
  async function guardar(b, esperado) {
    const first = b.events.length;
    await b.has('Guardar en preparación');
    await b.click('.preparation-actions button');
    await b.click('app-confirm-dialog dialog button:last-child');
    const event = await until(() => b.events.slice(first).find(x => x.response.url === origin+base), 'respuesta de guardado');
    assert.equal(event.response.status, esperado);
    let response;
    await until(async () => { response = await b.call('Network.getResponseBody', { requestId: event.requestId }); return response; });
    return JSON.parse(response.body);
  }
  const filtrar = (b, value) => b.evaluate(`(() => {
    const el=document.querySelector('.filters select');el.value=${JSON.stringify(value)};
    el.dispatchEvent(new Event('change',{bubbles:true})); })()`);
  const a = await browser();
  await login(a, 'uno');
  for (const recurso of ['casos', 'usuarios', 'roles', 'sucursales']) {
    assert.equal((await a.api('/api/' + recurso)).status, 200, 'lectura judicial: ' + recurso);
  }
  if (modo === 'judicial') {
    async function cambiar(path, method, body, esperado) {
      const r = await a.api(path, { method, csrf: true, body });
      assert.equal(r.status, esperado, method + ' ' + path.replace(/\/\d+$/, '/{id}'));
      return r.body;
    }
    const roles = (await a.api('/api/roles')).body;
    const asistente = roles.find(r => r.nombre === 'Asistente');
    const rol = await cambiar('/api/roles', 'POST', { nombre: 'Rol sintético temporal' }, 201);
    await cambiar('/api/roles/' + rol.id, 'PUT', { nombre: 'Rol sintético revisado' }, 200);
    const propia = await cambiar('/api/sucursales', 'POST', { codigo: 'E2E35A', nombre: 'Agencia sintética A' }, 201);
    const otra = await cambiar('/api/sucursales', 'POST', { codigo: 'E2E35B', nombre: 'Agencia sintética B' }, 201);
    await cambiar('/api/sucursales/' + propia.id, 'PUT', { codigo: propia.codigo, nombre: 'Agencia revisada' }, 200);
    const nuevo = await cambiar('/api/usuarios', 'POST', {
      nombre: 'Usuario sintético de prueba', correo: 'fixture-nuevo@example.test',
      contrasena: process.env.LEGACY_3D3_USER_PASSWORD, rolId: rol.id, activo: true,
    }, 201);
    await cambiar('/api/usuarios/' + nuevo.id, 'PUT', {
      nombre: 'Usuario sintético revisado', correo: nuevo.correo,
      rolId: asistente.id, sucursalId: propia.id, activo: true, version: nuevo.version,
    }, 200);
    const tercero = (await a.api('/api/usuarios')).body.find(u => u.correo === 'tres@example.test');
    await cambiar('/api/usuarios/' + tercero.id, 'PUT', {
      nombre: tercero.nombre, correo: tercero.correo, rolId: asistente.id,
      sucursalId: propia.id, activo: true, version: tercero.version,
    }, 200);
    const visible = await cambiar('/api/casos', 'POST', { sucursalId: propia.id, noExpediente: 'SINT-35-A' }, 201);
    const ajeno = await cambiar('/api/casos', 'POST', { sucursalId: otra.id, noExpediente: 'SINT-35-B' }, 201);
    await cambiar('/api/casos/' + visible.id, 'PUT', {
      ...visible, noExpediente: 'SINT-35-EDITADO',
    }, 200);
    const c = await browser();
    await login(c, 'tres');
    const alcance = await c.api('/api/casos');
    assert.equal(alcance.status, 200);
    assert.deepEqual(alcance.body.map(caso => caso.id), [visible.id]);
    assert.equal((await c.api('/api/casos/' + ajeno.id)).status, 404);
    assert.equal((await c.api(base)).status, 403);
    paso = 'indicadores del panel para la sucursal propia';
    await c.nav('/panel-control');
    await c.has('Panel de control');
    await until(() => c.evaluate(`document.querySelector('.metrics[aria-busy="false"]') !== null`), paso);
    assert.equal(await c.evaluate(`document.querySelector('.metrics .metric-count').textContent.trim()`), '1');
    assert.deepEqual(await c.evaluate(`Array.from(document.querySelectorAll('.branches .branch-name'), e => e.textContent.trim())`),
      ['Agencia revisada']);
    console.log('JPA real: alta y edición de roles, usuarios, sucursales y expedientes; consultas y panel limitados a la sucursal propia.');
  } else if (modo === 'dev') {
    assert.equal((await a.api(base)).status, 404);
    const resultado = await subir(a, 'compartido');
    assert.equal(resultado.totalRows, 3);
    await a.has('SINT-A1');
    retener = preview + '/' + resultado.id + '/operations';
    await filtrar(a, 'EXCLUDED');
    await until(() => held, 'operaciones pendientes');
    const options = (await a.api('/api/auth/preview/roles')).body;
    const admin = options.find(r => r.nombre === 'Admin');
    assert.equal((await a.api('/api/auth/preview/switch', { method: 'POST', csrf: true,
      body: { rolId: admin.id, sucursalId: null } })).status, 204);
    const revision = (await a.api('/api/auth/me')).body.vistaPrevia.revision;
    assert.equal((await a.api(base)).status, 409);
    const headers = { 'X-FFDL-Context': revision };
    assert.equal((await a.api(base, { headers })).status, 403);
    assert.equal((await a.api(preview + '/' + resultado.id, { headers })).status, 403);
    // El servidor ya cambió el contexto. Notifica a la página por el canal de la aplicación.
    await a.evaluate(`(() => { const canal = new BroadcastChannel('ffdl-auth');
      canal.postMessage('preview-changed'); canal.close(); })()`);
    await until(() => a.evaluate('!document.body.innerText.includes("Resultado del análisis")'),
      'limpieza Angular tras el cambio de contexto');
    held();
    held = null;
    await delay(150);
    assert.equal(await a.evaluate('document.body.innerText.includes("SINT-A1")'), false);
    assert.equal((await a.api('/api/auth/preview/exit', { method: 'POST', csrf: true, headers })).status, 204);
    await a.nav(vistaCuenta);
    await a.has('Archivo financiero');
    console.log('Perfil dev: 2C real, API ausente, revisión obsoleta 409, Admin simulado 403 y respuesta antigua descartada.');
  } else {
    if (process.env.LEGACY_3E1_ARRANQUE_INSEGURO === 'true') {
      paso = 'arranque con permiso de bloqueo revocado';
      const previo = await subir(a, 'compartido');
      const rechazado = await a.api(base, { method: 'POST', csrf: true, body: { vistaId: previo.id } });
      assert.equal(rechazado.status, 503);
      assert.match(rechazado.cache, /no-store/);
      assert.equal((await a.api(base)).status, 503);
      assert.equal((await a.api('/api/auth/me')).status, 200);
      assert.equal((await a.api('/api/casos')).status, 200);
      assert.equal(sql('SELECT count(*) FROM legacy_lote'), '0');
      sql('GRANT EXECUTE ON FUNCTION legacy_privado.bloquear_lote_excel(integer,bytea) TO legacy_writer');
      await a.nav(vistaCuenta);
      await a.has('Archivo financiero');
      console.log('Arranque con 012 insegura: login, consulta judicial y DRY-RUN disponibles; guardado 503 y cero lotes.');
    }
    const r = await subir(a, 'compartido');
    assert.deepEqual([r.totalRows, r.eligible, r.excluded, r.invalid], [3, 2, 1, 0]);
    await a.has('SINT-A1');
    await filtrar(a, 'EXCLUDED');
    await a.has('SINT-A2');
    assert.equal(await a.evaluate('document.body.innerText.includes("SINT-A1")'), false);
    const pag = await a.api(preview + '/' + r.id + '/operations?validation=ELIGIBLE&page=1&size=1');
    assert.equal(pag.body.operations.length, 1);
    assert.equal(pag.body.total, 2);
    await a.click('.preparation-actions button');
    const ax = await a.call('Accessibility.getFullAXTree');
    assert.ok(ax.nodes.some(n => n.role?.value === 'dialog' && n.name?.value === 'Guardar en preparación'));
    await a.click('app-confirm-dialog dialog button:first-of-type');
    assert.equal(sql('SELECT count(*) FROM legacy_lote'), '0');
    assert.equal((await a.api(base, { method: 'POST', body: { vistaId: r.id } })).status, 403);
    assert.equal((await a.api(base, { method: 'POST', csrf: true, token: 'incorrecto', body: { vistaId: r.id } })).status, 403);

    const { loteId: id } = await guardar(a, 201);
    assert.match(id, /^[a-f0-9-]{36}$/);
    await a.has('Lote guardado');
    await a.click('a[href$="' + id + '"]');
    await a.has('Datos del lote');
    const inicial = await a.api(base + '/' + id);
    assert.equal(inicial.body.estado, 'VIGENTE');
    assert.equal(inicial.body.analisis.conteos.totalFilas, 3);
    assert.equal(Date.parse(inicial.body.retenerHasta) - Date.parse(inicial.body.creadoEn), 90 * 86400_000);
    assert.match(inicial.cache, /no-store/);
    assert.ok(!JSON.stringify(inicial.body).match(/SINT-A|sha256|total_mora|operaciones/));
    await a.click('a.return');
    await a.has('Mis lotes financieros');
    await a.has('Ver resumen');
    await a.click('a.return');
    await a.has('Archivo financiero');
    const repetido = await subir(a, 'compartido');
    assert.equal((await guardar(a, 200)).loteId, id);
    assert.equal((await a.api(base + '/' + id)).body.retenerHasta, inicial.body.retenerHasta);
    assert.equal(sql('SELECT count(*) FROM legacy_lote'), '1');

    const b = await browser();
    await login(b, 'dos');
    assert.equal((await b.api(base)).body.total, 0);
    const ajeno = await b.api(base + '/' + id);
    const inexistente = await b.api(base + '/ffffffff-ffff-ffff-ffff-ffffffffffff');
    assert.equal(ajeno.status, 404);
    assert.deepEqual(ajeno.body, inexistente.body);
    const distinto = await subir(b, 'distinto');
    assert.equal(distinto.totalRows, 1);
    await guardar(b, 201);
    await subir(b, 'compartido');
    const copia = await guardar(b, 201);
    assert.notEqual(copia.loteId, id);
    assert.equal((await b.api(base + '/' + copia.loteId)).body.analisis.conteos.totalFilas, 3);
    assert.equal((await a.api(base + '/' + copia.loteId)).status, 404);
    assert.equal((await a.api(base)).body.total, 1);
    assert.equal((await b.api(base)).body.total, 2);
    assert.equal(sql('SELECT count(*) FROM (SELECT sha256 FROM legacy_lote GROUP BY sha256 HAVING count(DISTINCT propietario_id)=2) s'), '1');
    const c = await browser();
    await login(c, 'tres');
    assert.equal((await c.api(base)).status, 403);
    console.log('Angular real: login, V/F, filtro y página, cancelación, 201/200, retención y aislamiento entre propietarios.');

    sql(`UPDATE legacy_lote SET retener_hasta=creado_en WHERE id='${id}'`);
    const exp = await a.api(base + '/' + id);
    assert.equal(exp.body.estado, 'EXPIRADO');
    assert.ok(!('analisis' in exp.body));
    assert.equal((await a.api(base, { method: 'POST', csrf: true, body: { vistaId: repetido.id } })).status, 409);
    await a.nav(rutaLotes + '/' + id);
    await a.has('El lote venció');
    assert.equal(await a.evaluate('document.body.innerText.includes("Versión del lector")'), false);
    sql(`UPDATE legacy_lote SET retener_hasta=NULL WHERE id='${id}'`);
    const sinPlazo = await a.api(base + '/' + id);
    assert.equal(sinPlazo.body.estado, 'SIN_PLAZO');
    assert.ok(!('analisis' in sinPlazo.body));
    await a.nav(rutaLotes + '/' + id);
    await a.has('regularización autorizada');
    await a.nav(vistaCuenta);
    await a.has('Archivo financiero');
    const mal = await subir(a, 'estructura');
    assert.equal(mal.fileValid, false);
    assert.equal((await a.api(base, { method: 'POST', csrf: true, body: { vistaId: mal.id } })).status, 422);
    const fallo = await subir(a, 'fallo');
    assert.equal((await a.api(base, { method: 'POST', csrf: true, body: { vistaId: fallo.id } })).status, 503);
    assert.equal(sql('SELECT count(*) FROM legacy_lote'), '3');

    paso = 'guardado concurrente del mismo archivo';
    const concurrente = await subir(a, 'distinto');
    const desde = Number(sql('SELECT coalesce(max(id),0) FROM legacy_test.escrituras'));
    assert.ok(Number.isSafeInteger(desde));
    const guardarConcurrente = () => a.api(base, {
      method: 'POST', csrf: true, body: { vistaId: concurrente.id },
    });
    const resultados = await Promise.all([guardarConcurrente(), guardarConcurrente()]);
    assert.deepEqual(resultados.map(r => r.status).sort(), [200, 201]);
    const loteConcurrente = resultados[0].body.loteId;
    assert.match(loteConcurrente, /^[a-f0-9-]{36}$/);
    assert.equal(resultados[1].body.loteId, loteConcurrente);
    assert.equal(sql(`SELECT count(*) FROM legacy_evento WHERE lote_id='${loteConcurrente}'`), '1');
    assert.equal(sql(`SELECT extract(epoch FROM retener_hasta-creado_en)::integer FROM legacy_lote
      WHERE id='${loteConcurrente}'`), '7776000');
    assert.equal(sql(`SELECT count(DISTINCT objeto),count(DISTINCT pid),count(DISTINCT transaccion),
      bool_and(identidad='legacy_writer') FROM legacy_test.escrituras WHERE id>${desde}`), '6|1|1|t');
    console.log('Guardado concurrente: un lote, un evento y seis tablas escritas en una sola conexión y transacción.');

    retener = base + '/' + copia.loteId;
    await b.nav(rutaLotes + '/' + copia.loteId);
    await until(() => held, 'respuesta pendiente');
    await b.has('Cerrar sesión');
    await b.evaluate(`[...document.querySelectorAll('button')].find(el=>el.textContent.trim()==='Cerrar sesión').click()`);
    await b.has('Bienvenido');
    held();
    held = null;
    assert.equal(await b.evaluate('document.body.innerText.includes("Datos del lote")'), false);
    assert.equal((await b.api(base)).status, 401);
    const keys = await b.evaluate('Object.keys(localStorage).concat(Object.keys(sessionStorage))');
    assert.ok(keys.every(k => !/legacy|lote|financ/i.test(k)));
    assert.deepEqual(await b.evaluate('indexedDB.databases()'), []);
    sql("UPDATE usuarios SET activo=false WHERE correo='uno@example.test'");
    try { assert.equal((await a.api(base)).status, 401); }
    finally { sql("UPDATE usuarios SET activo=true WHERE correo='uno@example.test'"); }
    await writeFile(resolve(lab, 'avanzar-reloj'), '');
    try { assert.equal((await c.api('/api/auth/me')).status, 401); }
    finally { await rm(resolve(lab, 'avanzar-reloj')); }
    console.log('HTTP real: CSRF válido e inválido, 200/201/401/403/404/409/422/503; vencimiento, revocación y respuesta retenida durante logout.');
  }
  await Promise.race([cdp('Browser.close').catch(() => {}), delay(500)]);
} catch (error) {
  console.error('Escenario de laboratorio incompleto:', paso, error.message);
  process.exitCode = 1;
} finally {
  held?.();
  socket?.close();
  if (chrome.exitCode === null && chrome.signalCode === null) {
    await Promise.race([once(chrome, 'exit').catch(() => {}), delay(3000)]);
    if (chrome.exitCode === null && chrome.signalCode === null) chrome.kill();
  }
  server.closeAllConnections();
  await new Promise(done => server.close(done));
  if (profile.startsWith(resolve(lab, 'chrome-'))) {
    for (let i = 0; i < 20; i++) {
      try { await rm(profile, { recursive: true, force: true }); break; }
      catch { if (i === 19) throw Error('Perfil temporal pendiente'); await delay(500); }
    }
  }
}
