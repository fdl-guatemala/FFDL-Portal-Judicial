// Laboratorio visual M4.2: API simulada con datos sintéticos, sin conexión a PostgreSQL.
// node frontend/docs/m42-cartera-e2e.cjs <build legacy-lab/browser> <directorio evidencia> <axe.min.js>
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { hasta, conectar } = require('./browser-lab.cjs');
const angular = path.resolve(process.argv[2]);
const evidencia = path.resolve(process.argv[3]);
const axeRuta = path.resolve(process.argv[4]);
assert.ok(fs.existsSync(path.join(angular, 'index.html')));
assert.ok(fs.existsSync(axeRuta));
fs.mkdirSync(evidencia, { recursive: true });
const temporal = fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-m42-'));
let rol = 'Admin';
let fallarPublicacion = true;
const comandos = [];
const vista = '00000000-0000-0000-0000-000000000001';
const lote = '00000000-0000-0000-0000-000000000002';
const summary = () => ({
  id: vista,
  fuente: 'CARTERA',
  sucursalId: 7,
  expiresAt: new Date(Date.now() + 1800000).toISOString(),
  fileValid: true,
  totalRows: 1,
  eligible: 1,
  excluded: 0,
  invalid: 0,
  warnings: 0,
  fileIssues: [],
});
const fields = Object.fromEntries(
  ['cod_opera', 'des_client', 'cap_vencid', 'ga_enmora', 'ga_vencido', 'int_morato'].map((k, n) => [
    k,
    {
      presence: 'PRESENT',
      original: n === 0 ? '0001' : n === 1 ? 'Persona sintética' : String(n),
      value: n === 0 ? '0001' : n === 1 ? 'Persona sintética' : String(n),
    },
  ]),
);
const servidor = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  const send = (data, status = 200) => {
    res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
    res.end(JSON.stringify(data));
  };
  if (url.pathname.startsWith('/api/')) {
    if (url.pathname === '/api/auth/me')
      return send({
        usuario: {
          id: 1,
          nombre: 'Usuario sintético',
          correo: 's@example.test',
          rolId: 1,
          rol,
          sucursalId: rol === 'Admin' ? null : 7,
        },
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
        vistaPrevia: {
          activa: false,
          disponible: rol === 'Admin',
          revision: '0',
          rol: null,
          sucursalId: null,
        },
        historicalExcel: false,
      });
    if (url.pathname === '/api/auth/csrf') return send(null);
    if (url.pathname === '/api/sucursales')
      return send([{ id: 7, codigo: 'S7', nombre: 'Sucursal sintética' }]);
    if (url.pathname === '/api/sucursales/7')
      return send({ id: 7, codigo: 'S7', nombre: 'Sucursal sintética' });
    if (url.pathname === '/api/legacy/previews') {
      req.resume();
      return send(summary(), 201);
    }
    if (url.pathname.endsWith('/operations')) {
      const review = url.searchParams.get('review');
      return send({
        operations:
          review === 'BLOCKED'
            ? []
            : [
                {
                  previewId: vista,
                  rowNumber: 2,
                  fields,
                  normalizedCodOpera: '0001',
                  validation: 'ELIGIBLE',
                  review: 'PENDING_REVIEW',
                  modality: 'UNKNOWN',
                  issues: [],
                  blockingReasons: [],
                  reconciliation: { status: 'NOT_EVALUABLE', difference: null },
                },
              ],
        page: 0,
        size: Number(url.searchParams.get('size')),
        total: review === 'BLOCKED' ? 0 : 1,
      });
    }
    if (url.pathname === '/api/legacy/preparaciones') {
      req.resume();
      return send({ loteId: lote, analisisId: 11, nuevo: true }, 201);
    }
    if (url.pathname === '/api/legacy/preparaciones/cartera/publicaciones/7')
      return send({ sucursalId: 7, version: 2, loteId: null });
    if (url.pathname === '/api/legacy/preparaciones/cartera/publicaciones') {
      let body = '';
      for await (const chunk of req) body += chunk;
      comandos.push(JSON.parse(body));
      if (fallarPublicacion) {
        fallarPublicacion = false;
        return send({ error: 'Fallo sintético' }, 503);
      }
      return send({ version: 3, solicitudId: comandos.at(-1).solicitudId });
    }
    return send({ error: 'Ruta no simulada' }, 404);
  }
  const archivo = path.resolve(angular, '.' + url.pathname);
  if (!archivo.startsWith(angular + path.sep) && archivo !== angular) {
    res.writeHead(404);
    return res.end();
  }
  const recurso =
    fs.existsSync(archivo) && fs.statSync(archivo).isFile()
      ? archivo
      : path.join(angular, 'index.html');
  const tipos = {
    '.js': 'text/javascript',
    '.css': 'text/css',
    '.html': 'text/html',
    '.svg': 'image/svg+xml',
    '.png': 'image/png',
    '.woff2': 'font/woff2',
  };
  res.setHeader('Content-Type', tipos[path.extname(recurso)] ?? 'application/octet-stream');
  fs.createReadStream(recurso).pipe(res);
});

async function run() {
  await new Promise((resolve) => servidor.listen(0, '127.0.0.1', resolve));
  const origen = 'http://localhost:' + servidor.address().port;
  assert.ok(process.env.CHROME_PATH, 'Defina CHROME_PATH con el navegador local de laboratorio');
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
    const puerto = await hasta(() => {
      try {
        return Number(
          fs.readFileSync(path.join(temporal, 'DevToolsActivePort'), 'utf8').split('\n')[0],
        );
      } catch {
        return 0;
      }
    }, 'Chrome');
    tab = await conectar(puerto);
    const { enviar, evaluar, esperar } = tab;
    const boton = (texto) =>
      evaluar(
        `[...document.querySelectorAll('button')].find(e=>e.textContent.trim()===${JSON.stringify(texto)}).click()`,
      );
    const change = (selector, value) =>
      evaluar(
        `(()=>{const e=document.querySelector(${JSON.stringify(selector)});e.value=${JSON.stringify(value)};e.dispatchEvent(new Event('change',{bubbles:true}));})()`,
      );
    const check = async (nombre) => {
      await evaluar(fs.readFileSync(axeRuta, 'utf8'));
      const errores = await evaluar(
        "axe.run('app-legacy-financiero',{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21a','wcag21aa']}}).then(x=>x.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>n.target)})))",
      );
      assert.deepEqual(errores, [], nombre);
      await evaluar(
        "document.querySelector('dialog[open]') ? true : (document.querySelector('app-legacy-financiero').scrollIntoView({block:'start'}), true)",
      );
      const { data } = await enviar('Page.captureScreenshot', { format: 'png' });
      fs.writeFileSync(path.join(evidencia, nombre + '.png'), Buffer.from(data, 'base64'));
    };
    for (const ancho of [1440, 768, 390]) {
      await enviar('Emulation.setDeviceMetricsOverride', {
        width: ancho,
        height: 930,
        deviceScaleFactor: 1,
        mobile: ancho === 390,
      });
      await enviar('Page.navigate', { url: origen + '/legacy-financiero' });
      await esperar("!!document.querySelector('#legacy-source')");
      await change('#legacy-source', 'CARTERA');
      await esperar("document.querySelectorAll('#legacy-branch option').length===2");
      await change('#legacy-branch', '7');
      await evaluar(
        "(()=>{const input=document.querySelector('#legacy-file');const d=new DataTransfer();d.items.add(new File(['sintético'],'sintetico.xlsx'));input.files=d.files;input.dispatchEvent(new Event('change',{bubbles:true}));})()",
      );
      await boton('Analizar archivo');
      await esperar("!!document.querySelector('tbody tr')");
      assert.equal(
        await evaluar('document.documentElement.scrollWidth<=innerWidth'),
        true,
        'Sin desbordamiento global',
      );
      await evaluar("document.querySelector('#legacy-source').focus()");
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
      assert.equal(
        await evaluar('document.activeElement.id'),
        'legacy-branch',
        'Navegación por teclado',
      );
      await check('cartera-' + ancho);
      if (ancho === 1440) {
        await boton('Guardar en preparación');
        await esperar("!!document.querySelector('dialog[open]')");
        await boton('Confirmar guardado');
        await esperar("document.body.textContent.includes('Publicación de cartera')");
        await boton('Consultar versión vigente');
        await esperar("document.body.textContent.includes('Versión esperada: 2')");
        await boton('Publicar cartera');
        await esperar("!!document.querySelector('dialog[open]')");
        await check('confirmacion-publicacion');
        await boton('Confirmar publicación');
        await esperar("document.body.textContent.includes('no está disponible temporalmente')");
        await boton('Publicar cartera');
        await esperar("!!document.querySelector('dialog[open]')");
        await boton('Confirmar publicación');
        await esperar("document.body.textContent.includes('Cartera publicada. Versión 3')");
        assert.equal(comandos.length, 2);
        assert.deepEqual(comandos[0], comandos[1]);
        await check('publicada');
      }
    }
    for (const editor of ['Asistente', 'Asesor legal']) {
      rol = editor;
      await enviar('Page.navigate', { url: origen + '/legacy-financiero' });
      await esperar("!!document.querySelector('#legacy-branch')");
      assert.equal(await evaluar("document.querySelector('#legacy-branch').readOnly"), true);
      assert.equal(await evaluar("!!document.querySelector('#legacy-source')"), false);
      await check(editor.replaceAll(' ', '-'));
    }
    assert.deepEqual(tab.errores, []);
    console.log(
      'M4.2 navegador: Admin, Asistente, Asesor legal; 1440/768/390; sustitución confirmada, reintento estable, WCAG AA axe sin violaciones en el módulo. API simulada; no es prueba E2E PostgreSQL.',
    );
  } finally {
    tab?.socket.close();
    chrome.kill();
    servidor.close();
  }
}
run().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
