// API sintética y Chromium local; no conecta a PostgreSQL ni a la base habitual.
// CHROME_PATH=... node frontend/docs/m44-cartera-e2e.cjs <build/browser> <evidencia> <axe.min.js>
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { hasta, conectar } = require('./browser-lab.cjs');
const angular = path.resolve(process.argv[2]);
const evidencia = path.resolve(process.argv[3]);
const axe = fs.readFileSync(process.argv[4], 'utf8');
fs.mkdirSync(evidencia, { recursive: true });
const temporal = fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-m44-'));
let role = 'Admin';
let saveCount = 0;
const requests = [];
const servidor = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  const send = (value, status = 200) => {
    if (res.destroyed) return;
    res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
    res.end(JSON.stringify(value));
  };
  if (url.pathname.startsWith('/api/')) {
    if (url.pathname === '/api/auth/me')
      return send({
        usuario: {
          id: 1,
          nombre: 'Usuario sintético',
          correo: 's@example.test',
          rolId: 1,
          rol: role,
          sucursalId: role === 'Admin' ? null : 1,
        },
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
        vistaPrevia: {
          activa: false,
          disponible: role === 'Admin',
          revision: '0',
          rol: null,
          sucursalId: null,
        },
        historicalExcel: false,
      });
    if (url.pathname === '/api/auth/csrf') return send(null);
    if (/\/correlativo\/siguiente$/.test(url.pathname)) return send({ siguiente: 35 });
    const branches = [
      { id: 1, codigo: 'S1', nombre: 'Sucursal sintética A' },
      { id: 2, codigo: 'S2', nombre: 'Sucursal sintética B' },
    ];
    if (url.pathname === '/api/sucursales') return send(branches);
    if (url.pathname === '/api/sucursales/1') return send(branches[0]);
    if (
      ['estados', 'tiposGarantia', 'tiposJuicio', 'oficiales', 'juzgados'].some(
        (k) => url.pathname === '/api/' + k,
      )
    )
      return send([]);
    if (url.pathname === '/api/legacy/preparaciones/cartera/buscar') {
      let body = '';
      for await (const chunk of req) body += chunk;
      const command = JSON.parse(body);
      requests.push(command);
      if (command.codOpera === 'NO' || command.codOpera === 'DUP' || command.codOpera === 'EXP')
        return send({ message: 'Asistencia no disponible' }, 404);
      if (command.codOpera === 'FAIL') return send({}, 503);
      const result = {
        procedenciaCartera: '00000000-0000-4000-8000-000000000001',
        expiresAt: new Date(
          Date.now() + (command.codOpera === 'SHORT' ? 1200 : 1800000),
        ).toISOString(),
        codOpera: command.codOpera.toUpperCase(),
        nombre: 'Persona sintética ' + command.codOpera,
        capVencid: '999.001',
        gaEnmora: '888.002',
        gaVencido: '777.003',
        intMorato: '666.004',
        importesSugeridos: { versionAsignacion: 'CARTERA-1', capital: '999.001', gastosAdministrativos: '1665.005', mora: '666.004' },
      };
      if (command.codOpera === 'SLOW') return setTimeout(() => send(result), 800);
      return send(result);
    }
    if (url.pathname === '/api/casos/registro-completo') {
      let body = '';
      for await (const chunk of req) body += chunk;
      requests.push(JSON.parse(body));
      saveCount++;
      return send(
        { message: 'La procedencia ya no es válida; realice una nueva consulta de cartera' },
        409,
      );
    }
    return send({ message: 'Ruta no simulada: ' + url.pathname }, 404);
  }
  const file = path.resolve(angular, '.' + url.pathname);
  if (!file.startsWith(angular + path.sep) && file !== angular) {
    res.writeHead(404);
    return res.end();
  }
  const recurso =
    fs.existsSync(file) && fs.statSync(file).isFile() ? file : path.join(angular, 'index.html');
  res.setHeader(
    'Content-Type',
    {
      '.js': 'text/javascript',
      '.css': 'text/css',
      '.html': 'text/html',
      '.svg': 'image/svg+xml',
      '.png': 'image/png',
      '.woff2': 'font/woff2',
    }[path.extname(recurso)] ?? 'application/octet-stream',
  );
  fs.createReadStream(recurso).pipe(res);
});
async function run() {
  await new Promise((resolve) => servidor.listen(0, '127.0.0.1', resolve));
  const origen = 'http://localhost:' + servidor.address().port;
  assert.ok(process.env.CHROME_PATH);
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
    const click = (text, scope = 'document') =>
      evaluar(
        `[...${scope}.querySelectorAll('button')].find(e=>e.textContent.trim()===${JSON.stringify(text)}).click()`,
      );
    const write = (selector, value) =>
      evaluar(
        `(()=>{const e=document.querySelector(${JSON.stringify(selector)});e.value=${JSON.stringify(value)};e.dispatchEvent(new Event(e.tagName==='SELECT'?'change':'input',{bubbles:true}));})()`,
      );
    const name = '#field-demandado-0-nombre';
    const code = '#field-demandado-0-codOpera';
    const card = "document.querySelector('app-demandado-registro')";
    const check = async (label) => {
      await evaluar(axe);
      const violations = await evaluar(
        "axe.run('.registration-page',{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21a','wcag21aa']}}).then(x=>x.violations.map(v=>({id:v.id,targets:v.nodes.map(n=>n.target)})))",
      );
      assert.deepEqual(violations, [], label);
      assert.equal(
        await evaluar('document.documentElement.scrollWidth <= innerWidth'),
        true,
        'sin desborde ' + label,
      );
      await evaluar(`${card}.scrollIntoView({block:'start'})`);
      const { data } = await enviar('Page.captureScreenshot', { format: 'png' });
      fs.writeFileSync(path.join(evidencia, label + '.png'), Buffer.from(data, 'base64'));
    };
    for (const width of [1440, 768, 390]) {
      await enviar('Emulation.setDeviceMetricsOverride', {
        width,
        height: 930,
        deviceScaleFactor: 1,
        mobile: width === 390,
      });
      await enviar('Page.navigate', { url: origen + '/casos/nuevo' });
      await esperar(`!!document.querySelector(${JSON.stringify(code)})`);
      await esperar("document.querySelector('#field-registro-sucursalId').options.length===3");
      await evaluar(
        "(()=>{const e=document.querySelector('#field-registro-sucursalId');e.selectedIndex=1;e.dispatchEvent(new Event('change',{bubbles:true}));})()",
      );
      await write(code, 'SLOW');
      await click('Buscar asistencia', card);
      await esperar(`document.querySelector('.cartera-search').getAttribute('aria-busy')==='true'`);
      await check(width + '-carga');
      await write(code, '0001');
      await click('Buscar asistencia', card);
      await esperar(
        `document.querySelector(${JSON.stringify(name)}).value==='Persona sintética 0001'`,
      );
      await check(width + '-encontrada');
      await write(name, 'Corrección manual');
      await write(code, '0002');
      await click('Buscar asistencia', card);
      await esperar("!!document.querySelector('dialog[open]')");
      await check(width + '-confirmacion');
      await click('Cancelar', "document.querySelector('dialog[open]')");
      assert.equal(
        await evaluar(`document.querySelector(${JSON.stringify(name)}).value`),
        'Corrección manual',
      );
      await write(code, 'DUP');
      await click('Buscar asistencia', card);
      await esperar(`${card}.textContent.includes('duplicada')`);
      await check(width + '-no-disponible');
      for (const unavailable of ['NO', 'EXP', 'FAIL']) {
        await write(code, unavailable);
        await click('Buscar asistencia', card);
        await esperar(
          "document.querySelector('.cartera-search').getAttribute('aria-busy')==='false'",
        );
        assert.equal(
          await evaluar(`document.querySelector(${JSON.stringify(name)}).value`),
          'Corrección manual',
        );
      }
      await click('Continuar con registro manual', card);
      await write(name, '');
      await write(code, 'SHORT');
      await click('Buscar asistencia', card);
      await esperar("!!document.querySelector('dialog[open]')");
      await click('Reemplazar datos', "document.querySelector('dialog[open]')");
      await esperar(`${card}.textContent.includes('ha vencido')`);
      await check(width + '-expirada');
      await click('Continuar con registro manual', card);
      await write(name, '');
      await write(code, '0003');
      await click('Buscar asistencia', card);
      await esperar("!!document.querySelector('dialog[open]')");
      await click('Reemplazar datos', "document.querySelector('dialog[open]')");
      await esperar(
        `document.querySelector(${JSON.stringify(name)}).value==='Persona sintética 0003'`,
      );
      for (const [key, value] of [
        ['capital', '100'],
        ['gastosAdministrativos', '20'],
        ['mora', '5'],
        ['edictos', '3'],
      ])
        await write('#field-demandado-0-' + key, value);
      await click('Revisar expediente');
      await esperar("!!document.querySelector('#review-heading')");
      await click('Confirmar y guardar expediente');
      await esperar(
        "document.querySelector('.registration-page').textContent.includes('La publicación pudo cambiar')",
      );
      assert.equal(requests.at(-1).demandados[0].capital, 100);
      assert.ok(requests.at(-1).demandados[0].procedenciaCartera);
      assert.equal('capVencid' in requests.at(-1).demandados[0], false);
      await check(width + '-publicacion-sustituida');
      await click('Revisar expediente');
      assert.equal(await evaluar("!!document.querySelector('#review-heading')"), false);
      await click('Continuar con registro manual', card);
      await evaluar('document.querySelector(\'input[name="group-choice"][value="new"]\').click()');
      await click('Agregar demandado');
      await esperar("document.querySelectorAll('app-demandado-registro').length===2");
      assert.equal(await evaluar("document.querySelector('#field-demandado-1-nombre').value"), '');
      const ids = await evaluar("[...document.querySelectorAll('[id]')].map(e=>e.id)");
      assert.equal(new Set(ids).size, ids.length);
      await check(width + '-dos-demandados');
      // Native keyboard focus is visible and traversal does not submit unexpectedly.
      await write(code, 'TECLADO');
      await evaluar(`document.querySelector(${JSON.stringify(code)}).focus()`);
      await enviar('Input.dispatchKeyEvent', {
        type: 'keyDown',
        key: 'Tab',
        code: 'Tab',
        windowsVirtualKeyCode: 9,
      });
      await enviar('Input.dispatchKeyEvent', {
        type: 'keyUp',
        key: 'Tab',
        code: 'Tab',
        windowsVirtualKeyCode: 9,
      });
      assert.equal(await evaluar('document.activeElement.textContent.trim()'), 'Buscar asistencia');
      const logo = await evaluar(
        "(()=>{const e=document.querySelector('img[alt*=\"FFDL\"]');if(!e)return null;const r=e.getBoundingClientRect();return {loaded:e.complete&&e.naturalWidth>0,width:r.width,height:r.height,src:e.getAttribute('src')};})()",
      );
      assert.ok(logo?.loaded);
      assert.ok(logo.width > 0 && logo.height > 0);
      assert.ok(!logo.src.startsWith('https://www.figma.com'));
    }
    for (const editor of ['Asistente', 'Asesor legal']) {
      role = editor;
      await enviar('Page.navigate', { url: origen + '/casos/nuevo' });
      await esperar(`!!document.querySelector(${JSON.stringify(code)})`);
      assert.equal(
        await evaluar("document.querySelector('#field-registro-sucursalId').disabled"),
        true,
      );
      await write(code, '0001');
      await click('Buscar asistencia', card);
      await esperar(
        `document.querySelector(${JSON.stringify(name)}).value==='Persona sintética 0001'`,
      );
      assert.equal(requests.at(-1).sucursalId, 1);
    }
    assert.equal(saveCount, 3);
    assert.deepEqual(tab.errores, []);
    fs.writeFileSync(
      path.join(evidencia, 'resultado.json'),
      JSON.stringify(
        {
          widths: [1440, 768, 390],
          roles: ['Admin', 'Asistente', 'Asesor legal'],
          saveCount,
          axeViolations: 0,
          api: 'simulada; sin PostgreSQL',
        },
        null,
        2,
      ),
    );
    console.log(
      'M4.4: 1440/768/390, 3 roles, estados y correcciones, 3 conflictos de publicación, importes conservados, teclado, logo y axe WCAG AA sin violaciones. API sintética.',
    );
  } finally {
    tab?.socket.close();
    const exited = new Promise((resolve) => chrome.once('exit', resolve));
    chrome.kill('SIGTERM');
    await exited;
    servidor.closeAllConnections();
    await new Promise((resolve) => servidor.close(resolve));
    fs.rmSync(temporal, { recursive: true, force: true, maxRetries: 5, retryDelay: 100 });
  }
}
run().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
