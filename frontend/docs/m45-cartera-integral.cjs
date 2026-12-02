// Laboratorio integral: todo /api se reenvía a Spring real. No hay respuestas API simuladas.
// Lo inicia CarteraIntegralTests, que posee y destruye PostgreSQL y los datos sintéticos.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const os = require('node:os');
const { spawn } = require('node:child_process');
const { setTimeout: pause } = require('node:timers/promises');
const { hasta, conectar } = require('./browser-lab.cjs');
const backend = Number(process.argv[2]);
assert.ok(backend > 1024 && backend < 65536);
const root = path.resolve(process.argv[3]),
  evidence = path.resolve(process.argv[4]);
const angular = path.resolve(process.env.M45_ANGULAR);
const fixture = JSON.parse(fs.readFileSync(path.join(root, 'fixture.json')));
const { branch, other } = fixture;
const temporal = fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-m45-chrome-'));
const results = new Map(),
  checks = [];
const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://localhost');
  if (url.pathname.startsWith('/api/')) {
    const proxy = http.request(
      { host: '127.0.0.1', port: backend, method: req.method, path: req.url, headers: req.headers },
      (upstream) => {
        const chunks = [];
        upstream.on('data', (chunk) => chunks.push(chunk));
        upstream.on('end', () => {
          try {
            results.set(url.pathname, {
              status: upstream.statusCode,
              data: JSON.parse(Buffer.concat(chunks).toString()),
            });
          } catch {}
        });
        res.writeHead(upstream.statusCode, upstream.headers);
        upstream.pipe(res);
      },
    );
    proxy.on('error', (error) => {
      res.destroy(error);
    });
    res.on('close', () => {
      if (!res.writableEnded) proxy.destroy();
    });
    req.pipe(proxy);
    return;
  }
  const file = path.resolve(angular, '.' + url.pathname);
  if (!file.startsWith(angular + path.sep) && file !== angular) {
    res.writeHead(404);
    return res.end();
  }
  const resource =
    fs.existsSync(file) && fs.statSync(file).isFile() ? file : path.join(angular, 'index.html');
  res.setHeader(
    'Content-Type',
    {
      '.js': 'text/javascript',
      '.html': 'text/html',
      '.css': 'text/css',
      '.png': 'image/png',
      '.svg': 'image/svg+xml',
      '.woff2': 'font/woff2',
    }[path.extname(resource)] ?? 'application/octet-stream',
  );
  fs.createReadStream(resource).pipe(res);
});
async function control(action) {
  fs.writeFileSync(path.join(root, 'control.tmp'), JSON.stringify({ action }));
  fs.renameSync(path.join(root, 'control.tmp'), path.join(root, 'control.json'));
  await hasta(() => fs.existsSync(path.join(root, 'answer.json')), action);
  const answer = JSON.parse(fs.readFileSync(path.join(root, 'answer.json')));
  fs.unlinkSync(path.join(root, 'answer.json'));
  assert.ok(answer.ok);
  return answer.result;
}
async function run() {
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const origin = 'http://localhost:' + server.address().port;
  const chrome = spawn(
    process.env.CHROME_PATH,
    [
      '--headless=new',
      '--no-sandbox',
      '--disable-gpu',
      '--no-first-run',
      '--remote-debugging-port=0',
      '--user-data-dir=' + temporal,
      'about:blank',
    ],
    { stdio: 'ignore' },
  );
  let tab;
  try {
    const port = await hasta(() => {
      try {
        return Number(
          fs.readFileSync(path.join(temporal, 'DevToolsActivePort'), 'utf8').split('\n')[0],
        );
      } catch {
        return 0;
      }
    }, 'Chromium');
    tab = await conectar(port);
    const { evaluar, enviar, esperar } = tab;
    await enviar('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1000,
      deviceScaleFactor: 1,
      mobile: false,
    });
    const navigate = (route) => enviar('Page.navigate', { url: origin + route });
    const click = (text, scope = 'document') =>
      evaluar(
        `[...${scope}.querySelectorAll('button')].find(e=>e.textContent.trim()===${JSON.stringify(text)}).click()`,
      );
    const write = (selector, value, event = 'input') =>
      evaluar(
        `(()=>{const e=document.querySelector(${JSON.stringify(selector)});e.value=${JSON.stringify(value)};e.dispatchEvent(new Event(${JSON.stringify(event)},{bubbles:true}));})()`,
      );
    const api = (route, body, method = body === undefined ? 'GET' : 'POST') =>
      evaluar(`(async()=>{
      await fetch('/api/auth/csrf');
      const me=await (await fetch('/api/auth/me')).json();
      const csrf=decodeURIComponent(document.cookie.split('; ').find(s=>s.startsWith('__Host-XSRF-TOKEN='))?.split('=').slice(1).join('=')??'');
      const headers={'Content-Type':'application/json','X-XSRF-TOKEN':csrf,'X-FFDL-Context':me.vistaPrevia?.revision??'0'};
      const r=await fetch(${JSON.stringify(route)},{method:${JSON.stringify(method)},headers,${body === undefined ? '' : `body:JSON.stringify(${JSON.stringify(body)}),`}});
      const text=await r.text();let data;try{data=JSON.parse(text);}catch{data=text;}return {status:r.status,data};})()`);
    const shot = async (name) => {
      const { data } = await enviar('Page.captureScreenshot', { format: 'png' });
      fs.writeFileSync(path.join(evidence, name + '.png'), Buffer.from(data, 'base64'));
    };
    const login = async (n, target = '/legacy-financiero') => {
      await navigate('/login');
      await esperar("!!document.querySelector('input[type=email]')");
      await write('input[type=email]', typeof n === 'number' ? 'm45-' + n + '@example.test' : n);
      await write('input[type=password]', 'M45-sintetico-123!');
      await evaluar("document.querySelector('button[type=submit]').click()");
      await esperar("location.pathname!='/login'");
      await navigate(target);
    };
    const logout = async () => {
      const r = await api('/api/auth/logout', {});
      assert.equal(r.status, 204);
    };
    const uploadFile = async (name) => {
      const doc = await enviar('DOM.getDocument');
      const node = await enviar('DOM.querySelector', {
        nodeId: doc.root.nodeId,
        selector: '#legacy-file',
      });
      await enviar('DOM.setFileInputFiles', {
        nodeId: node.nodeId,
        files: [path.join(root, name)],
      });
    };
    const importUI = async (name, branchId, admin = true) => {
      await navigate('/legacy-financiero');
      await esperar("!!document.querySelector('#legacy-file')");
      if (admin) {
        await write('#legacy-source', 'CARTERA', 'change');
        await esperar(`!!document.querySelector('#legacy-branch option[value="${branchId}"]')`);
        await write('#legacy-branch', String(branchId), 'change');
      } else assert.equal(await evaluar("document.querySelector('#legacy-branch').readOnly"), true);
      await uploadFile(name);
      await click('Analizar archivo');
      await esperar(
        "[...document.querySelectorAll('button')].some(e=>e.textContent.trim()==='Guardar en preparación')",
      );
      await click('Guardar en preparación');
      await esperar("!!document.querySelector('dialog[open]')");
      await click('Confirmar guardado', "document.querySelector('dialog[open]')");
      await esperar(
        "document.body.textContent.includes('Lote guardado en preparación.')||document.body.textContent.includes('El lote ya existía y se reutilizó.')",
      );
      const receipt = results.get('/api/legacy/preparaciones');
      assert.ok(receipt.status >= 200 && receipt.status < 300, JSON.stringify(receipt));
      await click('Consultar versión vigente');
      await esperar(
        "[...document.querySelectorAll('button')].some(e=>e.textContent.trim()==='Publicar cartera')",
      );
      await click('Publicar cartera');
      await esperar("!!document.querySelector('dialog[open]')");
      await click('Confirmar publicación', "document.querySelector('dialog[open]')");
      await esperar("document.body.textContent.includes('Cartera publicada. Versión')");
      return receipt.data;
    };
    const lookup = (branchId, code) =>
      api('/api/legacy/preparaciones/cartera/buscar', { sucursalId: branchId, codOpera: code });
    const candidate = async (name, branchId) => {
      const bytes = fs.readFileSync(path.join(root, name)).toString('base64');
      const preview = await evaluar(
        `(async()=>{await fetch('/api/auth/csrf');const me=await(await fetch('/api/auth/me')).json();const token=decodeURIComponent(document.cookie.split('; ').find(x=>x.startsWith('__Host-XSRF-TOKEN='))?.split('=').slice(1).join('=')??'');const f=new FormData();f.append('fuente','CARTERA');f.append('sucursalId',${branchId});f.append('file',new File([Uint8Array.from(atob(${JSON.stringify(bytes)}),c=>c.charCodeAt(0))],${JSON.stringify(name)}));const r=await fetch('/api/legacy/previews',{method:'POST',headers:{'X-XSRF-TOKEN':token,'X-FFDL-Context':me.vistaPrevia?.revision??'0'},body:f});return {status:r.status,data:await r.json()};})()`,
      );
      assert.equal(preview.status, 201, JSON.stringify(preview));
      const saved = await api('/api/legacy/preparaciones', { vistaId: preview.data.id });
      assert.ok([200, 201].includes(saved.status), JSON.stringify(saved));
      return saved.data;
    };
    const publication = (receipt, branchId, version) => ({
      sucursalId: branchId,
      loteId: receipt.loteId,
      analisisId: receipt.analisisId,
      versionEsperada: version,
      solicitudId: crypto.randomUUID(),
    });
    const publish = (command) => api('/api/legacy/preparaciones/cartera/publicaciones', command);
    const person = (name, token) => ({
      nombre: name,
      capital: 100,
      gastosAdministrativos: 20,
      mora: 5,
      edictos: 3,
      ...(token ? { procedenciaCartera: token, referenciaOrigen: '0001' } : {}),
    });
    const payload = (people, branchId = branch) => ({
      caso: {
        sucursalId: branchId,
        fechaTrasladoJuridico: null,
        demandaPresentada: false,
        transaccion: false,
        cancelado: false,
        desistido: false,
        archivado: false,
        conLugar: false,
        oficiosEntregadosJuzgado: false,
        oficiosBancosPresentados: false,
        oficioSalarioPresentado: false,
      },
      grupo: null,
      demandados: people,
    });
    await login(0);
    const a = await importUI('a.xlsx', branch);
    const b = await importUI('b.xlsx', other);
    checks.push('Angular: importar, validar, guardar y publicar carteras de dos sucursales');
    const first = await lookup(branch, '0001'),
      second = await lookup(other, '0001');
    assert.equal(first.status, 200);
    assert.equal(second.status, 200);
    assert.notEqual(first.data.nombre, second.data.nombre);
    for (const [key, value] of Object.entries({
      capVencid: '10.001',
      gaEnmora: '20.002',
      gaVencido: '30.003',
      intMorato: '40.004',
    }))
      assert.equal(first.data[key], value);
    assert.equal((await lookup(branch, 'DUP')).status, 404);
    assert.equal((await lookup(branch, '000')).status, 404);
    assert.equal((await lookup(branch, 'B-SOLO')).status, 404);
    const bad = await candidate('bad.xlsx', branch);
    const badPub = await publish(publication(bad, branch, 1));
    assert.equal(badPub.status, 422, JSON.stringify(badPub));
    assert.equal((await lookup(branch, 'A-SOLO')).status, 200);
    checks.push(
      'Duplicados bloqueados; coincidencia exacta; cuatro importes independientes; candidato inválido conserva publicación',
    );
    // Registro definitivo mediante el formulario Angular, conservando una corrección manual.
    await navigate('/casos/nuevo');
    await esperar("!!document.querySelector('#field-demandado-0-codOpera')");
    await esperar("document.querySelector('#field-registro-sucursalId').options.length>2");
    await evaluar(
      `(()=>{const e=document.querySelector('#field-registro-sucursalId');e.value=[...e.options].find(o=>o.textContent.includes('M45-A')).value;e.dispatchEvent(new Event('change',{bubbles:true}));})()`,
    );
    await write('#field-demandado-0-codOpera', '0001');
    await click('Buscar asistencia');
    await esperar("document.querySelector('#field-demandado-0-nombre').value==='Sucursal A 0001'");
    assert.equal(
      await evaluar("document.querySelector('#field-demandado-0-capital').value"),
      '10.001',
    );
    assert.equal(
      await evaluar("document.querySelector('#field-demandado-0-gastosAdministrativos').value"),
      '50.005',
    );
    assert.equal(
      await evaluar("document.querySelector('#field-demandado-0-mora').value"),
      '40.004',
    );
    await write('#field-demandado-0-nombre', 'Corrección M45');
    for (const [key, value] of Object.entries({
      capital: '100',
      gastosAdministrativos: '20',
      mora: '5',
      edictos: '3',
    }))
      await write('#field-demandado-0-' + key, value);
    await shot('01-autocompletado-corregido');
    await click('Revisar expediente');
    await esperar("!!document.querySelector('#review-heading')");
    await click('Confirmar y guardar expediente');
    await esperar("document.body.textContent.includes('Expediente registrado con correlativo')");
    const definitive = results.get('/api/casos/registro-completo');
    assert.equal(definitive.status, 201, JSON.stringify(definitive));
    assert.equal(definitive.data.demandados[0].origenDatos, 'CARTERA');
    assert.equal(definitive.data.demandados[0].referenciaOrigen, '0001');
    assert.equal('procedenciaCartera' in definitive.data.demandados[0], false);
    const persisted = await api('/api/demandados/' + definitive.data.demandados[0].id);
    assert.equal(persisted.status, 200);
    assert.equal(persisted.data.nombre, 'Corrección M45');
    assert.equal(persisted.data.origenDatos, 'CARTERA');
    assert.equal('procedenciaCartera' in persisted.data, false);
    await shot('02-registro-definitivo');
    checks.push(
      'Angular: autocompletado, corrección manual, alta real y procedencia no expuesta en GET',
    );
    // Asistente y Asesor legal: importación/publicación propia y rechazo uniforme del destino ajeno.
    await logout();
    await login(1);
    await importUI('a.xlsx', branch, false);
    assert.equal((await lookup(branch, '0001')).status, 200);
    const deniedPresent = await lookup(other, '0001'),
      deniedAbsent = await lookup(other, 'NO-EXISTE');
    assert.equal(deniedPresent.status, 403);
    assert.equal(deniedAbsent.status, 403);
    assert.deepEqual(deniedPresent.data, deniedAbsent.data);
    await logout();
    await login(2);
    await importUI('a.xlsx', branch, false);
    assert.equal((await lookup(branch, '0001')).status, 200);
    checks.push(
      'Admin global; Asistente y Asesor legal importan/publican/buscan solo en su sucursal',
    );
    await logout();
    await login('m45-otro@example.test');
    await importUI('b.xlsx', other, false);
    assert.equal((await lookup(other, '0001')).data.nombre, 'Sucursal B 0001');
    assert.equal((await lookup(branch, '0001')).status, 403);
    for (const n of [3, 4, 5, 6]) {
      await logout();
      await login(n, '/dashboard');
      assert.equal((await lookup(branch, '0001')).status, 403);
      assert.equal((await publish(publication(a, branch, 3))).status, 403);
    }
    await logout();
    await login(0);
    // Versión actual es 3 tras republicar por ambos editores.
    const old = await lookup(branch, '0001');
    const a2 = await candidate('a2.xlsx', branch);
    const command = publication(a2, branch, 3);
    const changed = await publish(command);
    assert.equal(changed.status, 200, JSON.stringify(changed));
    const countBefore = await control('snapshot');
    const retry = await publish(command);
    assert.deepEqual(retry, changed);
    assert.deepEqual(await control('snapshot'), countBefore);
    assert.equal((await lookup(branch, 'A-SOLO')).status, 404);
    const beforeStale = await control('snapshot');
    const stale = await api(
      '/api/casos/registro-completo',
      payload([person('Obsoleto', old.data.procedenciaCartera)]),
    );
    assert.equal(stale.status, 409);
    assert.deepEqual(await control('snapshot'), beforeStale);
    checks.push(
      'Sustitución íntegra, idempotencia, referencia obsoleta rechazada y rollback sin crear expediente',
    );
    // Múltiples demandados introducidos explícitamente, uno de cartera y otro manual, mediante Angular.
    await navigate('/casos/nuevo');
    await esperar("!!document.querySelector('#field-demandado-0-codOpera')");
    await esperar("document.querySelector('#field-registro-sucursalId').options.length>2");
    await evaluar(
      "(()=>{const e=document.querySelector('#field-registro-sucursalId');e.value=[...e.options].find(o=>o.textContent.includes('M45-A')).value;e.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('input[name=\"group-choice\"][value=\"new\"]').click();})()",
    );
    await write('#field-grupo-codigo', 'M45-GRUPO');
    await click('Agregar demandado');
    await write('#field-demandado-0-codOpera', '0001');
    await click('Buscar asistencia', "document.querySelector('app-demandado-registro')");
    await esperar("document.querySelector('#field-demandado-0-nombre').value==='Sucursal A 0001'");
    await write('#field-demandado-1-nombre', 'Persona manual M45');
    for (let i = 0; i < 2; i++)
      for (const [key, value] of Object.entries({
        capital: i ? '200' : '100',
        gastosAdministrativos: '20',
        mora: '5',
        edictos: '3',
      }))
        await write('#field-demandado-' + i + '-' + key, value);
    await shot('03-dos-demandados');
    await click('Revisar expediente');
    await esperar("!!document.querySelector('#review-heading')");
    await click('Confirmar y guardar expediente');
    await esperar("document.body.textContent.includes('Expediente registrado con correlativo')");
    const multi = results.get('/api/casos/registro-completo');
    assert.equal(multi.status, 201, JSON.stringify(multi));
    assert.equal(multi.data.demandados.length, 2);
    assert.equal(multi.data.demandados[0].origenDatos, 'CARTERA');
    assert.equal(multi.data.demandados[1].origenDatos, 'MANUAL');
    assert.equal(multi.data.demandados[1].capital, 200);
    checks.push(
      'Angular: expediente con dos demandados explícitos, importes distintos y alta manual compatible',
    );
    // Expiración persistida, sin avanzar relojes de sesión ni alterar controles operativos.
    await control('expire');
    assert.equal((await lookup(other, '0001')).status, 404);
    assert.equal((await lookup(branch, '0001')).status, 200);
    // Fallo real de auditoría: se revierte expediente, demandado y evento juntos.
    const fresh = await lookup(branch, '0001');
    await control('fail-audit');
    const snap = await control('snapshot');
    const failure = await api(
      '/api/casos/registro-completo',
      payload([person('FALLAR_M45', fresh.data.procedenciaCartera)]),
    );
    assert.equal(failure.status, 409);
    assert.deepEqual(await control('snapshot'), snap);
    await control('restore-audit');
    const afterRollback = await api(
      '/api/casos/registro-completo',
      payload([person('Reintento M45', fresh.data.procedenciaCartera)]),
    );
    assert.equal(afterRollback.status, 201, JSON.stringify(afterRollback));
    checks.push(
      'Expiración persistida y aislada; error real de auditoría revierte y permite reintento',
    );
    // Dos sesiones autenticadas independientes compiten bajo una barrera SQL.
    const jar = new Map();
    async function independentRequest(route, body, headers = {}) {
      const r = await fetch(origin + route, {
        method: body === undefined ? 'GET' : 'POST',
        headers: {
          Cookie: [...jar].map(([k, v]) => k + '=' + v).join('; '),
          'Content-Type': 'application/json',
          ...headers,
        },
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      });
      for (const cookie of r.headers.getSetCookie()) {
        const pair = cookie.split(';')[0],
          i = pair.indexOf('=');
        jar.set(pair.slice(0, i), pair.slice(i + 1));
      }
      const text = await r.text();
      return { status: r.status, data: text ? JSON.parse(text) : null };
    }
    await independentRequest('/api/auth/csrf');
    assert.equal(
      (
        await independentRequest(
          '/api/auth/login',
          { correo: 'm45-0@example.test', contrasena: 'M45-sintetico-123!' },
          { 'X-XSRF-TOKEN': decodeURIComponent(jar.get('__Host-XSRF-TOKEN')) },
        )
      ).status,
      200,
    );
    await independentRequest('/api/auth/csrf');
    const independentMe = await independentRequest('/api/auth/me');
    const a3 = await candidate('a3.xlsx', branch);
    await control('block-publication');
    await evaluar(
      `window.m45Concurrent=(async()=>{const me=await(await fetch('/api/auth/me')).json();const csrf=decodeURIComponent(document.cookie.split('; ').find(s=>s.startsWith('__Host-XSRF-TOKEN='))?.split('=').slice(1).join('=')??'');const r=await fetch('/api/legacy/preparaciones/cartera/publicaciones',{method:'POST',headers:{'Content-Type':'application/json','X-XSRF-TOKEN':csrf,'X-FFDL-Context':me.vistaPrevia.revision},body:JSON.stringify(${JSON.stringify(publication(a3, branch, 4))})});return r.status;})();void 0`,
    );
    const independentPublication = independentRequest(
      '/api/legacy/preparaciones/cartera/publicaciones',
      publication(a3, branch, 4),
      {
        'X-XSRF-TOKEN': decodeURIComponent(jar.get('__Host-XSRF-TOKEN')),
        'X-FFDL-Context': independentMe.data.vistaPrevia.revision,
      },
    );
    await hasta(
      async () => (await control('waiting')) >= 2,
      'dos sesiones esperando el puntero SQL',
    );
    await control('release');
    const statuses = [await evaluar('window.m45Concurrent'), (await independentPublication).status];
    assert.deepEqual(statuses.sort(), [200, 409]);
    checks.push(
      'Concurrencia HTTP real entre sesiones independientes: dos esperas SQL, una publicación y un conflicto',
    );
    // Revocar la cuenta mientras una publicación espera el cerco AT7.
    await logout();
    await login(1);
    const revocationCandidate = await candidate('a2.xlsx', branch);
    await control('block-user');
    await evaluar(
      `window.m45Revoked=(async()=>{const me=await(await fetch('/api/auth/me')).json();const csrf=decodeURIComponent(document.cookie.split('; ').find(s=>s.startsWith('__Host-XSRF-TOKEN='))?.split('=').slice(1).join('=')??'');const r=await fetch('/api/legacy/preparaciones/cartera/publicaciones',{method:'POST',headers:{'Content-Type':'application/json','X-XSRF-TOKEN':csrf,'X-FFDL-Context':me.vistaPrevia.revision},body:JSON.stringify(${JSON.stringify(publication(revocationCandidate, branch, 5))})});return r.status;})();void 0`,
    );
    await hasta(async () => (await control('waiting')) > 0, 'cerco de cuenta HTTP');
    const beforeRevoke = await control('snapshot');
    await control('revoke-release');
    assert.ok([401, 403].includes(await evaluar('window.m45Revoked')));
    assert.deepEqual(await control('snapshot'), beforeRevoke);
    checks.push('Revocación concurrente antes del cerco: publicación denegada sin cambios');
    await control('verify');
    checks.push(
      'SQL: procedencia y corrección auditadas, importes originales intactos, alta manual y rollback acreditados',
    );
    assert.deepEqual(tab.errores, []);
    fs.writeFileSync(
      path.join(evidence, 'resultado.json'),
      JSON.stringify(
        { api: 'Spring Boot real', database: 'PostgreSQL 17 desechable', checks },
        null,
        2,
      ),
    );
    console.log(
      'M4.5 integral aprobado: ' +
        checks.length +
        ' escenarios; Angular + Spring Boot + PostgreSQL, sin API simulada.',
    );
  } catch (error) {
    if (tab) {
      fs.writeFileSync(
        path.join(evidence, 'error-pantalla.txt'),
        await tab.evaluar('document.body.innerText'),
      );
      const { data } = await tab.enviar('Page.captureScreenshot', { format: 'png' });
      fs.writeFileSync(path.join(evidence, 'error.png'), Buffer.from(data, 'base64'));
    }
    fs.writeFileSync(
      path.join(evidence, 'error-http.json'),
      JSON.stringify(
        [...results].map(([path, r]) => ({
          path,
          status: r.status,
          error: r.data?.error,
          message: r.data?.message,
        })),
        null,
        2,
      ),
    );
    throw error;
  } finally {
    tab?.socket.close();
    const exited = new Promise((resolve) => chrome.once('exit', resolve));
    chrome.kill('SIGTERM');
    await exited;
    server.closeAllConnections();
    await new Promise((resolve) => server.close(resolve));
    fs.rmSync(temporal, { recursive: true, force: true, maxRetries: 5, retryDelay: 100 });
  }
}
run().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
