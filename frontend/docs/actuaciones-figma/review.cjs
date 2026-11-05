// From repository root: node frontend/docs/actuaciones-figma/review.cjs
// Local frontend required on :4200. Every API request is intercepted; no database writes.
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const assert = require('node:assert/strict');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const out = path.resolve('frontend/docs/actuaciones-figma');

async function run() {
  const axeSource = process.env.AXE_SCRIPT ? fs.readFileSync(process.env.AXE_SCRIPT, 'utf8') : null;
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-actuaciones-'));
  const browser = spawn(
    process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe',
    [
      '--headless=new',
      '--disable-gpu',
      '--no-first-run',
      '--no-default-browser-check',
      '--remote-debugging-port=9336',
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
          await fetch('http://127.0.0.1:9336/json/new?about:blank', { method: 'PUT' })
        ).json();
        break;
      } catch {
        await pause(150);
      }
    }
    assert.ok(tab, 'Chrome unavailable');
    ws = new WebSocket(tab.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => {
      ws.onopen = resolve;
      ws.onerror = reject;
    });
    let id = 0,
      role = 'Admin',
      failure = 0,
      delay = 0;
    const pending = new Map(),
      requests = [],
      reports = [],
      runtimeErrors = [];
    send = (method, params = {}) =>
      new Promise((resolve, reject) => {
        const key = ++id;
        pending.set(key, [resolve, reject]);
        ws.send(JSON.stringify({ id: key, method, params }));
      });
    const cases = [1, 2].map((branch, i) => ({
      id: 80 + i,
      sucursalId: branch,
      correlativo: 126,
      grupoId: null,
      noAsistenciaFinanciera: 'AF-126',
      tipoGarantiaId: null,
      fechaTrasladoJuridico: '2026-01-01',
      juzgado: 'Juzgado de prueba',
      noExpediente: 'JUD-126-' + branch,
      oficialId: null,
      tipoJuicioId: null,
      estadoId: null,
      fechaPresentacionDemanda: null,
      demandaPresentada: false,
      conLugar: false,
      oficiosEntregadosJuzgado: false,
      oficiosBancosPresentados: false,
      oficioSalarioPresentado: false,
      cancelado: false,
      desistido: false,
      archivado: false,
      actualizadoEn: null,
      version: 0,
    }));
    const people = [
      { id: 90, casoId: 80, nombre: 'María López' },
      { id: 91, casoId: 81, nombre: 'Carlos Méndez' },
    ];
    const rows = Array.from({ length: 27 }, (_, i) => ({
      id: i + 1,
      casoId: i % 3 === 0 ? 81 : 80,
      demandadoId: i % 2 === 0 ? null : i % 3 === 0 ? 91 : 90,
      fecha: '2026-11-' + String(1 + (i % 5)).padStart(2, '0'),
      descripcion: [
        'Presentación de memorial ante el juzgado.',
        'Seguimiento de notificación al demandado.',
        'Consulta del estado procesal del expediente.',
      ][i % 3],
      usuarioId: 11,
      version: 2,
    }));
    ws.onmessage = (event) => {
      const message = JSON.parse(event.data);
      if (message.id) {
        const p = pending.get(message.id);
        if (p) {
          pending.delete(message.id);
          message.error ? p[1](Error(JSON.stringify(message.error))) : p[0](message.result);
        }
        return;
      }
      if (message.method === 'Runtime.exceptionThrown')
        runtimeErrors.push(message.params.exceptionDetails.text);
      if (message.method !== 'Fetch.requestPaused') return;
      const r = message.params,
        p = new URL(r.request.url).pathname;
      requests.push({ path: p, method: r.request.method });
      let body,
        status = 200;
      const global = ['Admin', 'Gerencia general', 'Auditoria'].includes(role);
      const visibleCases = global ? cases : cases.filter((c) => c.sucursalId === 1);
      const visiblePeople = people.filter((d) => visibleCases.some((c) => c.id === d.casoId));
      const visibleRows = rows.filter((a) => visibleCases.some((c) => c.id === a.casoId));
      if (p === '/api/auth/me')
        body = {
          usuario: {
            id: 11,
            nombre: 'Cuenta de prueba visual',
            correo: 'fixture@example.test',
            rolId: role === 'Admin' ? 1 : 2,
            rol: role,
            sucursalId: role === 'Admin' ? null : 1,
          },
          expiresAt: new Date(Date.now() + 3600000).toISOString(),
          persistente: false,
        };
      else if (p === '/api/actuaciones') {
        status = failure || 200;
        body = status === 200 ? visibleRows : {};
      } else if (p === '/api/casos') body = visibleCases;
      else if (p === '/api/demandados') body = visiblePeople;
      else if (p.startsWith('/api/actuaciones/'))
        body = visibleRows.find((a) => a.id === Number(p.split('/').pop()));
      else if (p.startsWith('/api/casos/'))
        body = visibleCases.find((c) => c.id === Number(p.split('/').pop()));
      else if (p.startsWith('/api/demandados/'))
        body = visiblePeople.find((d) => d.id === Number(p.split('/').pop()));
      else if (p === '/api/sucursales/1') body = { id: 1, codigo: 'C', nombre: 'Central' };
      if (body === undefined) {
        status = 404;
        body = {};
      }
      const fulfill = () =>
        send('Fetch.fulfillRequest', {
          requestId: r.requestId,
          responseCode: status,
          responseHeaders: [{ name: 'Content-Type', value: 'application/json' }],
          body: Buffer.from(JSON.stringify(body)).toString('base64'),
        });
      if (p === '/api/auth/me') setTimeout(() => void fulfill(), 500);
      else if (p === '/api/actuaciones' && delay) setTimeout(() => void fulfill(), delay);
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
      return r.result.value;
    };
    const waitFor = async (expression) => {
      for (let i = 0; i < 150; i++) {
        if (await evaluate(expression)) return;
        await pause(100);
      }
      throw Error('Timeout: ' + expression);
    };
    async function navigate(url, ready, reload = false) {
      requests.length = 0;
      if (reload) await send('Page.reload', { ignoreCache: true });
      else await send('Page.navigate', { url: 'http://localhost:4200' + url });
      await pause(650);
      await waitFor(ready);
      assert.equal(await evaluate('location.pathname+location.search+location.hash'), url);
      assert.equal(requests.filter((r) => r.path === '/api/auth/me').length, 1);
      assert.equal(
        requests.some((r) => r.method !== 'GET'),
        false,
      );
    }
    async function capture(name, width, height) {
      await send('Emulation.setDeviceMetricsOverride', {
        width,
        height,
        deviceScaleFactor: 1,
        mobile: width < 700,
      });
      await pause(250);
      const overflow = await evaluate('document.documentElement.scrollWidth > innerWidth');
      assert.equal(overflow, false, name + ': page overflow');
      const metrics = await send('Page.getLayoutMetrics');
      const shot = await send('Page.captureScreenshot', {
        format: 'png',
        captureBeyondViewport: true,
        clip: { x: 0, y: 0, width, height: Math.ceil(metrics.cssContentSize.height), scale: 1 },
      });
      fs.writeFileSync(path.join(out, name + '.png'), Buffer.from(shot.data, 'base64'));
      let accessibility;
      if (axeSource) {
        await evaluate(axeSource);
        accessibility = await evaluate(
          "axe.run(document, {runOnly: {type:'tag', values:['wcag2a','wcag2aa','wcag21a','wcag21aa']}}).then(r => ({violations:r.violations.map(v=>({id:v.id,impact:v.impact,nodes:v.nodes.map(n=>n.target)})),incomplete:r.incomplete.map(v=>v.id)}))",
        );
        assert.deepEqual(accessibility.violations, [], name + ': axe violations');
      }
      reports.push({ capture: name, width, overflow, accessibility });
    }
    const listReady =
      "!!document.querySelector('table tbody a') && !document.querySelector('app-loading')";
    const detailReady = "!!document.querySelector('.detail .full-description')";
    await send('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1000,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await navigate('/actuaciones', listReady);
    assert.deepEqual(
      requests
        .filter((r) => r.path !== '/api/auth/me')
        .map((r) => r.path)
        .sort(),
      ['/api/actuaciones', '/api/casos', '/api/demandados'],
    );
    reports.push({
      check: 'Figma geometry',
      geometry: await evaluate(
        "({titleFont:getComputedStyle(document.querySelector('h1')).fontSize,filterX:document.querySelector('.filter-card').getBoundingClientRect().x,filterWidth:document.querySelector('.filter-card').getBoundingClientRect().width,tableHeaderHeight:document.querySelector('thead').getBoundingClientRect().height})",
      ),
    });
    await capture('listado-escritorio', 1440, 1000);
    await capture('listado-tableta', 768, 1024);
    await capture('listado-movil', 390, 844);
    const requestCount = requests.length;
    await evaluate("document.querySelector('input[type=search]').focus()");
    await send('Input.insertText', { text: 'maria' });
    await waitFor("location.search.includes('q=maria')");
    await send('Input.dispatchKeyEvent', {
      type: 'keyDown',
      key: 'Tab',
      code: 'Tab',
      windowsVirtualKeyCode: 9,
    });
    await send('Input.dispatchKeyEvent', {
      type: 'keyUp',
      key: 'Tab',
      code: 'Tab',
      windowsVirtualKeyCode: 9,
    });
    assert.equal(await evaluate('document.activeElement.tagName'), 'SELECT');
    assert.notEqual(
      await evaluate('getComputedStyle(document.activeElement).outlineStyle'),
      'none',
    );
    assert.equal(requests.length, requestCount, 'Search stays local');
    reports.push({
      check: 'Keyboard navigation, visible focus and immediate search preserve URL without HTTP',
    });
    await navigate('/actuaciones', listReady);
    await navigate('/actuaciones', listReady, true);
    reports.push({ check: 'List reload with delayed me', url: '/actuaciones', me: 1 });
    await navigate(
      '/actuaciones?alcance=individual&casoId=80&q=notificacion&orden=fecha-asc',
      listReady,
    );
    assert.ok(
      await evaluate(
        "[...document.querySelectorAll('tbody tr')].every(r=>r.textContent.includes('Individual') && r.textContent.includes('Sucursal 1'))",
      ),
    );
    const target = await evaluate(
      "document.querySelector('tbody a[aria-label^=\"Ver actuación\"]').getAttribute('href')",
    );
    await evaluate('document.querySelector(\'tbody a[aria-label^="Ver actuación"]\').click()');
    await waitFor(detailReady);
    assert.equal(await evaluate('location.pathname+location.search'), target);

    await navigate(target, detailReady, true);
    reports.push({ check: 'Detail reload retains filters', url: target, me: 1 });
    await evaluate('document.querySelector(\'a[href^="/actuaciones?"]\').click()');
    await waitFor(listReady);
    assert.equal(
      await evaluate('location.search'),
      '?alcance=individual&casoId=80&q=notificacion&orden=fecha-asc',
    );
    role = 'Asistente';
    await navigate('/actuaciones', listReady);
    assert.equal(
      await evaluate("document.querySelector('main').innerText.includes('Sucursal 2')"),
      false,
    );
    reports.push({ check: 'Branch reader only sees authorized cases' });
    await navigate(
      '/actuaciones/1',
      "document.querySelector('[role=alert]')?.innerText.includes('no existe')",
    );
    reports.push({ check: 'Foreign branch record returns unavailable error' });
    for (const reader of ['Gerencia general', 'Auditoria']) {
      role = reader;
      await navigate('/actuaciones', listReady);
      assert.equal(
        await evaluate(
          '!!document.querySelector(\'main a[href$="/editar"],main a[href="/actuaciones/nuevo"]\')',
        ),
        false,
      );
      reports.push({ check: 'Global read only', role: reader });
    }
    delay = 5000;
    await navigate(
      '/actuaciones',
      '!!document.querySelector(\'section[aria-label="Cargando actuaciones"]\')',
    );
    await capture('cargando-escritorio', 1440, 1000);
    await waitFor(listReady);
    delay = 0;
    failure = 500;
    await navigate('/actuaciones', "!!document.querySelector('main [role=alert]')");
    assert.equal(await evaluate("!!document.querySelector('main table')"), false);
    await capture('error-escritorio', 1440, 1000);
    failure = 0;
    await evaluate(
      "[...document.querySelectorAll('main button')].find(b=>b.textContent.includes('Reintentar')).click()",
    );
    await waitFor(listReady);
    await navigate('/actuaciones?q=sin-coincidencias', "!!document.querySelector('.empty-state')");
    await capture('vacio-escritorio', 1440, 1000);
    role = 'Admin';
    for (const url of ['/actuaciones/nuevo', '/actuaciones/30/editar'])
      await navigate(url, "!!document.querySelector('#integration-title')");
    assert.deepEqual(runtimeErrors, []);
    fs.writeFileSync(
      path.join(out, 'review.json'),
      JSON.stringify(
        { api: 'Intercepted fixtures only, me delayed 500ms', reports, runtimeErrors },
        null,
        2,
      ),
    );
    console.log(JSON.stringify({ reports, runtimeErrors }));
  } finally {
    if (send)
      try {
        await send('Browser.close');
      } catch {}
    ws?.close();
    browser.kill();
  }
}
run().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
