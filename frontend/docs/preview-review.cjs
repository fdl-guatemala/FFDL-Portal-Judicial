// Presentacion solamente: intercepta TODAS las peticiones /api/* en Chrome aislado.
// Nunca conecta el navegador a registros reales. La autorizacion se prueba con Testcontainers.
// Requiere ng serve en localhost:4200 y Chrome. Salidas en .angular/preview-visual (ignoradas).
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const assert = require('node:assert/strict');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
async function run() {
  const output = path.resolve(__dirname, '../.angular/preview-visual');
  fs.mkdirSync(output, { recursive: true });
  const chrome = spawn(
    process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe',
    [
      '--headless=new',
      '--disable-gpu',
      '--no-first-run',
      '--no-default-browser-check',
      '--remote-debugging-port=9336',
      '--user-data-dir=' + fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-preview-')),
      'about:blank',
    ],
    { windowsHide: true, stdio: 'ignore' },
  );
  let ws, send;
  try {
    let tab;
    for (let i = 0; i < 100; i++) {
      try {
        tab = await (
          await fetch('http://127.0.0.1:9336/json/new?about:blank', { method: 'PUT' })
        ).json();
        break;
      } catch {
        await pause(150);
      }
    }
    assert.ok(tab, 'Chrome CDP');
    ws = new WebSocket(tab.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => {
      ws.onopen = resolve;
      ws.onerror = reject;
    });
    let id = 0,
      revision = '0',
      active = false,
      selectedRole = 1,
      branch = null,
      meCount = 0;
    const pending = new Map(),
      runtimeErrors = [];
    const roles = [
      'Admin',
      'Asistente',
      'Asesor legal',
      'Gerente de sucursal',
      'Gerencia general',
      'Auditoria',
      'Jefe de operaciones',
    ].map((nombre, i) => ({ id: i + 1, nombre }));
    const branches = [1, 160].map((id) => ({ id, codigo: 'S' + id, nombre: 'Sucursal ' + id }));
    send = (method, params = {}) =>
      new Promise((resolve, reject) => {
        const n = ++id;
        pending.set(n, [resolve, reject]);
        ws.send(JSON.stringify({ id: n, method, params }));
      });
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
      if (m.method === 'Runtime.exceptionThrown') runtimeErrors.push(m.params.exceptionDetails);
      if (m.method !== 'Fetch.requestPaused') return;
      const r = m.params,
        pathname = new URL(r.request.url).pathname;
      let status = 200,
        body = [];
      if (pathname === '/api/auth/me') {
        meCount++;
        body = {
          usuario: {
            id: 7,
            nombre: 'Administrador de revisión',
            correo: 'review@example.test',
            rolId: 1,
            rol: 'Admin',
            sucursalId: null,
          },
          expiresAt: new Date(Date.now() + 3600000).toISOString(),
          persistente: false,
          vistaPrevia: {
            disponible: true,
            activa: active,
            rolId: active ? selectedRole : null,
            rol: active ? roles[selectedRole - 1].nombre : null,
            sucursalId: branch,
            revision,
          },
        };
      } else if (pathname === '/api/auth/preview/roles') body = roles;
      else if (pathname === '/api/sucursales') body = branches;
      else if (pathname.startsWith('/api/sucursales/'))
        body = branches.find((b) => b.id === Number(pathname.split('/').pop()));
      else if (pathname === '/api/auth/preview/switch') {
        const cambio = JSON.parse(r.request.postData);
        selectedRole = cambio.rolId;
        branch = cambio.sucursalId;
        active = true;
        revision = String(Date.now());
        status = 204;
      } else if (pathname === '/api/auth/preview/exit') {
        active = false;
        branch = null;
        revision = String(Date.now());
        status = 204;
      } else if (pathname === '/api/auth/csrf') status = 204;
      void send('Fetch.fulfillRequest', {
        requestId: r.requestId,
        responseCode: status,
        responseHeaders: [{ name: 'Content-Type', value: 'application/json' }],
        body: Buffer.from(status === 204 ? '' : JSON.stringify(body ?? [])).toString('base64'),
      });
    };
    await send('Page.enable');
    await send('Runtime.enable');
    await send('Fetch.enable', { patterns: [{ urlPattern: '*://*/api/*' }] });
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
      for (let i = 0; i < 150; i++) {
        if (await evaluate(expression)) return;
        await pause(100);
      }
      throw Error('Timed out: ' + expression);
    }
    async function capture(name) {
      const r = await send('Page.captureScreenshot', {
        format: 'png',
        captureBeyondViewport: false,
      });
      fs.writeFileSync(path.join(output, name + '.png'), Buffer.from(r.data, 'base64'));
    }
    await send('Page.navigate', { url: 'http://localhost:4200/dashboard' });
    await waitFor("!!document.querySelector('.change-role') && !!document.querySelector('h1')");
    const axePath = path.resolve(__dirname, '../.angular/axe.min.js');
    const axeChecks = [];
    for (const width of [1440, 768, 390]) {
      await send('Emulation.setDeviceMetricsOverride', {
        width,
        height: 930,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await evaluate(
        "document.querySelector('.change-role').focus(); document.querySelector('.change-role').click()",
      );
      await waitFor("document.querySelectorAll('#preview-role option').length === 7");
      assert.equal(await evaluate("!!document.querySelector('dialog[open]')"), true);
      assert.equal(
        await evaluate('document.documentElement.scrollWidth <= innerWidth'),
        true,
        'No horizontal overflow ' + width,
      );
      if (fs.existsSync(axePath)) {
        await evaluate(fs.readFileSync(axePath, 'utf8'));
        const result = await evaluate(
          "axe.run(document.querySelector('dialog'), {runOnly:{type:'tag', values:['wcag2a','wcag2aa','wcag21aa']}}).then(r=>r.violations)",
        );
        axeChecks.push({ width, violations: result });
        assert.deepEqual(result, []);
      }
      await capture('selector-' + width);
      await send('Input.dispatchKeyEvent', {
        type: 'keyDown',
        key: 'Escape',
        code: 'Escape',
        windowsVirtualKeyCode: 27,
      });
      await send('Input.dispatchKeyEvent', {
        type: 'keyUp',
        key: 'Escape',
        code: 'Escape',
        windowsVirtualKeyCode: 27,
      });
      await waitFor("!document.querySelector('dialog[open]')");
      assert.equal(
        await evaluate("document.activeElement.classList.contains('change-role')"),
        true,
        'Escape restores focus',
      );
    }
    await send('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 930,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await evaluate("document.querySelector('.change-role').click()");
    await waitFor("document.querySelectorAll('#preview-role option').length===7");
    await evaluate(
      "document.querySelector('#preview-role').value='2'; document.querySelector('#preview-role').dispatchEvent(new Event('change',{bubbles:true}))",
    );
    await waitFor("!!document.querySelector('#preview-branch')");
    await evaluate(
      "document.querySelector('#preview-branch').value='160'; document.querySelector('#preview-branch').dispatchEvent(new Event('change',{bubbles:true}))",
    );
    await pause(100);
    await evaluate("document.querySelector('dialog form').requestSubmit()");
    await waitFor(
      "!!document.querySelector('.preview-badge') && document.querySelector('.branch').textContent.includes('160')",
    );
    assert.equal(
      await evaluate(
        "[...document.querySelectorAll('a')].some(a=>a.getAttribute('href')==='/casos/nuevo')",
      ),
      false,
    );
    await capture('vista-asistente-160');
    await send('Page.reload', { ignoreCache: true });
    await waitFor("!!document.querySelector('.preview-badge')");
    await evaluate(
      "[...document.querySelectorAll('button')].find(b=>b.textContent.includes('Volver a Admin')).click()",
    );
    await waitFor(
      "!document.querySelector('.preview-badge') && !!document.querySelector('.change-role')",
    );
    assert.equal(
      await evaluate("document.querySelector('.identity').textContent.includes('Admin')"),
      true,
    );
    assert.deepEqual(runtimeErrors, []);
    console.log(
      JSON.stringify(
        {
          presentationOnly: true,
          widths: [1440, 768, 390],
          keyboard: 'Escape restores focus',
          changeReloadReturn: 'passed',
          meCount,
          axe: axeChecks.length ? axeChecks : 'not available',
          output,
        },
        null,
        2,
      ),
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
