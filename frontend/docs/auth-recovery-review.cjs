// Run from the repository root: node frontend/docs/auth-recovery-review.cjs
// Requires the frontend on localhost:4200 and Chrome. Uses an isolated temporary profile.
// All authenticated checks intercept /api/*; the final anonymous check uses Spring Boot.
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const assert = require('node:assert/strict');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function run() {
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-auth-review-'));
  const chrome = spawn(
    process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe',
    [
      '--headless=new',
      '--disable-gpu',
      '--no-first-run',
      '--no-default-browser-check',
      '--remote-debugging-port=9335',
      '--user-data-dir=' + profile,
      'about:blank',
    ],
    { windowsHide: true, stdio: 'ignore' },
  );
  let ws, send;
  try {
    let tab;
    for (let i = 0; i < 80; i++) {
      try {
        tab = await (
          await fetch('http://127.0.0.1:9335/json/new?about:blank', { method: 'PUT' })
        ).json();
        break;
      } catch {
        await pause(150);
      }
    }
    assert.ok(tab, 'Chrome CDP unavailable');
    ws = new WebSocket(tab.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => {
      ws.onopen = resolve;
      ws.onerror = reject;
    });
    let id = 0,
      mode = '200',
      role = 'Admin',
      meRequests = 0;
    const pending = new Map();
    send = (method, params = {}) =>
      new Promise((resolve, reject) => {
        const n = ++id;
        pending.set(n, [resolve, reject]);
        ws.send(JSON.stringify({ id: n, method, params }));
      });
    const caso = {
      id: 80,
      sucursalId: 7,
      correlativo: 126,
      grupoId: null,
      noAsistenciaFinanciera: 'AF-126',
      tipoGarantiaId: 1,
      fechaTrasladoJuridico: '2020-07-24',
      juzgado: 'Juzgado de prueba',
      noExpediente: 'JV-2026-014',
      oficialId: 1,
      tipoJuicioId: 1,
      estadoId: 1,
      fechaPresentacionDemanda: null,
      demandaPresentada: false,
      conLugar: false,
      oficiosEntregadosJuzgado: false,
      oficiosBancosPresentados: false,
      oficioSalarioPresentado: false,
      cancelado: false,
      desistido: false,
      archivado: false,
      actualizadoEn: '2026-11-04T12:00:00',
      version: 4,
    };
    const apiErrors = [];
    ws.onmessage = (event) => {
      const m = JSON.parse(event.data);
      if (m.id) {
        const p = pending.get(m.id);
        if (p) {
          pending.delete(m.id);
          m.error ? p[1](Error(JSON.stringify(m.error))) : p[0](m.result);
        }
        return;
      }
      if (m.method !== 'Fetch.requestPaused') return;
      const r = m.params,
        p = new URL(r.request.url).pathname;
      let status = 200,
        body = [];
      if (p === '/api/auth/me') {
        meRequests++;
        if (mode === 'network') {
          void send('Fetch.failRequest', {
            requestId: r.requestId,
            errorReason: 'InternetDisconnected',
          });
          return;
        }
        status = Number(mode);
        body =
          status === 200
            ? {
                usuario: {
                  id: 999,
                  nombre: 'Diagnostico aislado',
                  correo: 'fixture@example.test',
                  rol: role,
                  rolId: role === 'Admin' ? 1 : 2,
                  sucursalId: role === 'Admin' ? null : 7,
                },
                expiresAt: new Date(Date.now() + 3600000).toISOString(),
                persistente: false,
              }
            : {};
      } else if (p === '/api/casos') body = [caso];
      else if (p === '/api/casos/80') body = caso;
      else if (p === '/api/sucursales')
        body = [{ id: 7, codigo: 'P', nombre: 'Sucursal de prueba' }];
      else if (p === '/api/sucursales/7')
        body = { id: 7, codigo: 'P', nombre: 'Sucursal de prueba' };
      else if (
        ['/api/estados', '/api/tiposJuicio', '/api/tiposGarantia', '/api/oficiales'].includes(p)
      )
        body = [{ id: 1, nombre: 'Catálogo de prueba', esFinal: false }];
      else if (
        !['/api/demandados', '/api/actuaciones', '/api/documentos', '/api/grupos'].includes(p)
      ) {
        status = 404;
        apiErrors.push(p);
      }
      const fulfill = () =>
        send('Fetch.fulfillRequest', {
          requestId: r.requestId,
          responseCode: status,
          responseHeaders: [{ name: 'Content-Type', value: 'application/json' }],
          body: Buffer.from(JSON.stringify(body)).toString('base64'),
        });
      if (p === '/api/auth/me') setTimeout(() => void fulfill(), 500);
      else void fulfill();
    };
    await send('Page.enable');
    await send('Runtime.enable');
    await send('Fetch.enable', { patterns: [{ urlPattern: '*://localhost:4200/api/*' }] });
    const evaluate = async (expression) => {
      const r = await send('Runtime.evaluate', {
        expression,
        returnByValue: true,
        awaitPromise: true,
      });
      if (r.exceptionDetails) throw Error(JSON.stringify(r.exceptionDetails));
      return r.result?.value;
    };
    async function waitFor(expression) {
      for (let i = 0; i < 200; i++) {
        if (await evaluate(expression)) return;
        await pause(100);
      }
      throw Error('Timed out: ' + expression);
    }
    async function check(label, url, expected = url, reload = false) {
      meRequests = 0;
      if (reload) await send('Page.reload', { ignoreCache: true });
      else await send('Page.navigate', { url: 'http://localhost:4200' + url });
      await waitFor(
        `location.pathname + location.search + location.hash === ${JSON.stringify(expected)} && !!document.querySelector('h1')`,
      );
      await pause(700);
      assert.equal(await evaluate('location.pathname + location.search + location.hash'), expected);
      assert.equal(meRequests, 1, label + ': single me');
      console.log(
        JSON.stringify({
          label,
          url: expected,
          meRequests,
          h1: await evaluate("document.querySelector('h1')?.textContent"),
        }),
      );
    }
    await check('Admin cold dashboard, delayed 200', '/dashboard');
    for (let i = 1; i <= 3; i++)
      await check('Admin dashboard reload ' + i, '/dashboard', '/dashboard', true);
    const panel = '/panel-control?origen=recarga#panel';
    await check('Admin panel', panel);
    await check('Admin panel reload', panel, panel, true);
    const ficha = '/casos/registrados/80?origen=recarga#general';
    await check('Admin ficha', ficha);
    await check('Admin ficha reload', ficha, ficha, true);
    role = 'Asistente';
    await check('Branch dashboard', '/dashboard');
    await check('Branch ficha', ficha);
    await check('Branch ficha reload', ficha, ficha, true);
    await check('Branch forbidden users', '/usuarios', '/acceso-denegado');
    mode = '401';
    const login = '/login?returnUrl=' + encodeURIComponent(panel);
    await check('Expired session', panel, login);
    mode = 'network';
    await check('Network error, no duplicate me', panel, login);
    assert.ok(await evaluate("document.body.innerText.includes('Reintentar recuperación')"));
    assert.equal(await evaluate("document.body.innerText.includes('La sesión finalizó')"), false);
    mode = '200';
    meRequests = 0;
    await evaluate(
      "[...document.querySelectorAll('button')].find(b=>b.textContent.includes('Reintentar recuperación')).click()",
    );
    await waitFor(
      `location.pathname + location.search + location.hash === ${JSON.stringify(panel)}`,
    );
    assert.equal(meRequests, 1);
    console.log(
      JSON.stringify({ label: 'Retry restores query and fragment', url: panel, meRequests }),
    );
    assert.deepEqual(apiErrors, [], 'No unexpected fixture requests');

    // Anonymous requests only; no credentials, login, writes, or database changes.
    await send('Fetch.disable');
    await send('Page.navigate', { url: 'http://localhost:4200/dashboard' });
    await waitFor("location.pathname === '/login' && !!document.querySelector('h1')");
    const status = await evaluate(
      "fetch('/api/auth/me', {credentials:'include'}).then(r=>r.status)",
    );
    assert.equal(status, 401);
    const direct = await fetch('http://localhost:8080/api/auth/me');
    assert.equal(direct.status, 401);
    console.log(
      JSON.stringify({
        label: 'Real Spring Boot anonymous me and protected navigation',
        status,
        directStatus: direct.status,
      }),
    );
  } finally {
    if (send)
      try {
        await send('Browser.close');
      } catch {}
    ws?.close();
    chrome.kill();
  }
}
run().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
