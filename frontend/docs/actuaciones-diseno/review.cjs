// Presentación y accesibilidad: todas las solicitudes API se interceptan en Chrome aislado.
// Requiere la compilación local servida en 127.0.0.1:4303; nunca usa una base real.
const fs = require('node:fs'), path = require('node:path'), os = require('node:os');
const { spawn } = require('node:child_process');
const assert = require('node:assert/strict');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const output = path.resolve(__dirname);
async function run() {
  const axe = fs.readFileSync(path.resolve('frontend/.angular/axe.min.js'), 'utf8');
  assert.ok(fs.statSync('frontend/public/brand/ffdl-logo-header.png').size > 0);
  const chrome = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--headless=new', '--disable-gpu', '--no-first-run', '--no-default-browser-check',
    '--remote-debugging-port=9341', '--user-data-dir=' + fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-actuaciones-e1-')), 'about:blank',
  ], { windowsHide: true, stdio: 'ignore' });
  let ws;
  try {
    let tab;
    for (let i = 0; i < 80; i++) {
      try { tab = await (await fetch('http://127.0.0.1:9341/json/new?about:blank', { method: 'PUT' })).json(); break; }
      catch { await pause(150); }
    }
    assert.ok(tab, 'Chrome no disponible'); ws = new WebSocket(tab.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => { ws.onopen = resolve; ws.onerror = reject; });
    let serial = 0, mode = 'ok', role = 'Admin', preview = false;
    const pending = new Map(), requests = [], writes = [], reports = [], runtimeErrors = [];
    const send = (method, params = {}) => new Promise((resolve, reject) => {
      const id = ++serial; pending.set(id, [resolve, reject]); ws.send(JSON.stringify({ id, method, params }));
    });
    const caso = { id: 80, sucursalId: 1, correlativo: 126, grupoId: null, noExpediente: 'JV-2026-014',
      fechaTrasladoJuridico: '2026-01-01', demandaPresentada: false, version: 0 };
    const person = { id: 90, casoId: 80, nombre: 'Demandado de prueba visual', version: 0 };
    let row = { id: 30, casoId: 80, demandadoId: null, fecha: '2026-11-01',
      descripcion: 'Presentación de memorial de prueba visual', usuarioId: 11, version: 4 };
    ws.onmessage = (event) => {
      const m = JSON.parse(event.data);
      if (m.id) { const p = pending.get(m.id); if (p) { pending.delete(m.id); m.error ? p[1](Error(JSON.stringify(m.error))) : p[0](m.result); } return; }
      if (m.method === 'Runtime.exceptionThrown') runtimeErrors.push(m.params.exceptionDetails.text);
      if (m.method === 'Page.javascriptDialogOpening') { void send('Page.handleJavaScriptDialog', { accept: true }); return; }
      if (m.method !== 'Fetch.requestPaused') return;
      const r = m.params, u = new URL(r.request.url), p = u.pathname;
      requests.push({ path: p, query: u.search, method: r.request.method });
      let body, status = 200, delay = 0;
      const global = ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(role);
      if (p === '/api/auth/me') { body = {
        usuario: { id: 11, nombre: 'Cuenta de prueba visual', correo: 'visual@example.test', rolId: 1,
          rol: preview ? 'Admin' : role, sucursalId: preview || global ? null : 1 },
        expiresAt: new Date(Date.now() + 3600000).toISOString(), persistente: false,
        vistaPrevia: { disponible: preview, activa: preview, rolId: 2, rol: role, sucursalId: global ? null : 1, revision: preview ? 'r1' : '0' },
      }; delay = 200; }
      else if (p === '/api/sucursales/1') body = { id: 1, codigo: 'C', nombre: 'Central' };
      else if (p === '/api/casos') { body = mode === 'empty' ? [] : [caso]; if (mode === 'error') status = 403; if (mode === 'loading') delay = 2200; }
      else if (p === '/api/casos/80') body = caso;
      else if (p === '/api/demandados') body = [person];
      else if (p === '/api/demandados/90') body = person;
      else if (p.startsWith('/api/actuaciones') && ['POST', 'PUT'].includes(r.request.method)) {
        const data = JSON.parse(r.request.postData); writes.push({ path: p, method: r.request.method, data, mode });
        assert.equal(data.usuarioId, undefined);
        if (mode === 'offline') { void send('Fetch.failRequest', { requestId: r.requestId, errorReason: 'ConnectionReset' }); return; }
        if (mode === 'conflict') { status = 409; body = {}; }
        else { row = { ...row, ...data, id: 30, usuarioId: 11, version: r.request.method === 'POST' ? 0 : row.version + 1 }; body = row; status = r.request.method === 'POST' ? 201 : 200; }
      }
      else if (p === '/api/actuaciones/30') body = row;
      else if (p === '/api/actuaciones') body = mode === 'empty' ? [] : [row, {...row,id:31,demandadoId:90,fecha:'2026-10-25'}];
      if (body === undefined) { body = {}; status = 404; }
      const fulfill = () => send('Fetch.fulfillRequest', { requestId: r.requestId, responseCode: status,
        responseHeaders: [{ name: 'Content-Type', value: 'application/json' }], body: Buffer.from(JSON.stringify(body)).toString('base64') });
      if (delay) setTimeout(() => void fulfill().catch(() => {}), delay); else void fulfill();
    };
    await send('Page.enable'); await send('Runtime.enable');
    await send('Fetch.enable', { patterns: [{ urlPattern: '*://127.0.0.1:4303/api/*' }] });
    const evaluate = async (expression) => {
      const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
      if (r.exceptionDetails) throw Error(JSON.stringify(r.exceptionDetails)); return r.result.value;
    };
    const wait = async (expression) => {
      for (let i = 0; i < 150; i++) { if (await evaluate(expression)) return; await pause(100); }
      throw Error('No se cumplió: ' + expression);
    };
    const viewport = (width) => send('Emulation.setDeviceMetricsOverride', { width, height: 1000, deviceScaleFactor: 1, mobile: false });
    const navigate = async (url) => { await send('Page.navigate', { url: 'http://127.0.0.1:4303' + url }); await wait("document.querySelector('app-page-header h1')"); };
    const select = async (selector, value) => { await evaluate(`(() => { const e = document.querySelector(${JSON.stringify(selector)}); e.value = ${JSON.stringify(value)}; e.dispatchEvent(new Event('change', {bubbles:true})); })()`); };
    const fill = async () => evaluate(`(() => {
      for(const [selector,value] of [['#field-actuation-fecha','2026-11-05'],['#field-actuation-descripcion','Gestión de prueba visual en el expediente']]) {
        const e=document.querySelector(selector); e.value=value; e.dispatchEvent(new Event('input',{bubbles:true}));
      }
    })()`);
    const click = async (selector) => evaluate(`document.querySelector(${JSON.stringify(selector)}).click()`);
    const capture = async (name) => {
      await pause(100); await evaluate('document.fonts.ready'); await evaluate(axe);
      const geometry = await evaluate(`(() => {
        const ids=[...document.querySelectorAll('[id]')].map(e=>e.id);
        const img=document.querySelector('.brand-logo img'), rect=img?.getBoundingClientRect();
        return { width:innerWidth, overflow:document.documentElement.scrollWidth>innerWidth,
          duplicateIds:ids.filter((id,i)=>ids.indexOf(id)!==i), logo:{loaded:!!img?.naturalWidth,width:rect?.width,height:rect?.height} };
      })()`);
      const accessibility = await evaluate(`axe.run(document.querySelector('main') || document.body, {runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}}).then(r=>({violations:r.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>n.target)})),incomplete:r.incomplete.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary,checks:n.any.map(c=>({message:c.message,data:c.data}))}))}))}))`);
      const contrastChecks = [];
      for (const item of accessibility.incomplete) for (const node of item.nodes) {
        const colors = await evaluate(`(() => { const e=document.querySelector(${JSON.stringify(node.target[0])});const s=getComputedStyle(e);let node=e,background='rgb(255, 255, 255)';while(node){const bg=getComputedStyle(node).backgroundColor;if(bg!=='rgba(0, 0, 0, 0)'&&bg!=='transparent'){background=bg;break;}node=node.parentElement;}return {color:s.color,background};})()`);
        const luminance = (color) => {
          const rgb = color.match(/[\d.]+/g).slice(0,3).map(Number).map(v=>v/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4);
          return rgb[0]*.2126+rgb[1]*.7152+rgb[2]*.0722;
        };
        const a=luminance(colors.color), b=luminance(colors.background);
        const ratio=(Math.max(a,b)+.05)/(Math.min(a,b)+.05);
        contrastChecks.push({target:node.target,...colors,ratio});
        assert.ok(ratio>=4.5, name+': contraste de texto '+JSON.stringify({target:node.target,colors,ratio}));
      }
      const screenshot = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true });
      fs.writeFileSync(path.join(output, name + '.png'), Buffer.from(screenshot.data, 'base64'));
      reports.push({ name, geometry, accessibility, contrastChecks });
      assert.equal(geometry.overflow, false, name + ': desbordamiento');
      assert.deepEqual(geometry.duplicateIds, [], name + ': IDs duplicados');
      assert.ok(geometry.logo.loaded, 'Logotipo local no cargado');
      assert.deepEqual(accessibility.violations, [], name + ': accesibilidad');
    };

    const physicalClick = async (selector) => {
      const rect = await evaluate(`(() => {const e=document.querySelector(${JSON.stringify(selector)});e.scrollIntoView({block:'center',inline:'center'});const r=e.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2};})()`);
      await send('Input.dispatchMouseEvent',{type:'mousePressed',button:'left',clickCount:1,...rect});
      await send('Input.dispatchMouseEvent',{type:'mouseReleased',button:'left',clickCount:1,...rect});
    };
    for(const width of [1440,768,390]) {
      await viewport(width); await navigate('/actuaciones');
      await wait("document.querySelector('.case-link')"); await capture('listado-'+width);
    }
    await viewport(1440); await navigate('/actuaciones?q=memorial&size=25'); await wait("document.querySelector('.case-link')");
    const count=requests.length;
    await click('.more-toggle'); await wait("document.querySelector('.more-toggle').getAttribute('aria-expanded')==='true'");
    await capture('filtros-1440'); assert.equal(requests.length,count,'M?s filtros no consulta HTTP');
    await physicalClick('tbody .description'); await wait("location.pathname==='/casos/registrados/80'");
    await navigate('/actuaciones?q=memorial&size=25'); await wait("document.querySelector('.case-link')");
    await physicalClick('.row-actions a'); await wait("location.pathname==='/actuaciones/30'");
    await wait("document.querySelector('.full-description')");
    assert.ok(await evaluate("location.search.includes('q=memorial')"));
    for(const width of [1440,768,390]) { await viewport(width); await capture('detalle-'+width); }
    await viewport(1440); await navigate('/actuaciones'); await wait("document.querySelector('.case-link')");
    await physicalClick('.row-actions a:last-child'); await wait("location.pathname==='/actuaciones/30/editar'");
    await wait("document.querySelector('#field-actuation-descripcion')");
    await navigate('/actuaciones'); await wait("document.querySelector('.case-link')");
    await evaluate("document.querySelector('.case-link').focus()");
    await send('Input.dispatchKeyEvent',{type:'keyDown',key:'Enter',code:'Enter',windowsVirtualKeyCode:13});
    await send('Input.dispatchKeyEvent',{type:'keyUp',key:'Enter',code:'Enter',windowsVirtualKeyCode:13});
    await wait("location.pathname==='/casos/registrados/80'");
    for(const nextRole of ['Gerente de sucursal','Gerencia general','Auditoria','Jefe de operaciones']) {
      role=nextRole; await navigate('/actuaciones'); await wait("document.querySelector('.case-link')");
      assert.equal(await evaluate("!!document.querySelector('a[href*=editar],a[href*=nuevo]')"),false,nextRole);
    }
    preview=true; role='Admin'; await navigate('/actuaciones'); await wait("document.querySelector('.case-link')");
    assert.equal(await evaluate("!!document.querySelector('a[href*=editar],a[href*=nuevo]')"),false,'Vista previa Admin');
    preview=false; role='Admin';
    await viewport(1440); await navigate('/actuaciones/nuevo?q=regreso&page=2');
    await wait("document.querySelector('#actuation-case option[value=\"80\"]')");
    await select('#actuation-case', '80'); await wait("document.querySelector('#field-actuation-fecha')");
    await fill();
    for (const width of [1440, 768, 390]) { await viewport(width); await capture('crear-general-' + width); }
    await viewport(1440); await evaluate("document.querySelectorAll('input[name=actuation-mode]')[1].click()");
    await wait("document.querySelector('#actuation-scope')");
    await evaluate("(() => {const e=document.querySelector('#actuation-scope');e.value=e.options[1].value;e.dispatchEvent(new Event('change',{bubbles:true}));})()");
    await capture('crear-individual-1440');
    await evaluate("document.querySelector('#actuation-case').focus()");
    await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Tab', code: 'Tab', windowsVirtualKeyCode: 9 });
    await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Tab', code: 'Tab', windowsVirtualKeyCode: 9 });
    assert.equal(await evaluate("document.activeElement.id"), 'field-actuation-fecha');
    await click('.save-page'); await wait("document.querySelector('dialog[open]')");
    await capture('confirmacion-1440');
    await evaluate("[...document.querySelectorAll('dialog[open] button')].find(b=>b.textContent.includes('Confirmar')).click()");
    await wait("document.body.textContent.includes('Datos actuales consultados')"); await capture('guardada-1440');
    assert.equal(writes.length, 1); assert.equal(writes[0].data.demandadoId, 90);
    for (const width of [1440, 768, 390]) {
      await viewport(width); await navigate('/actuaciones/30/editar?q=regreso&page=2');
      await wait("document.querySelector('#field-actuation-descripcion')"); await capture('editar-' + width);
    }
    mode = 'conflict'; await fill();
    await evaluate("(() => {const e=document.querySelector('#field-actuation-descripcion');e.value='Edición de prueba visual';e.dispatchEvent(new Event('input',{bubbles:true}));})()");
    await click('.save-page'); await wait("document.querySelector('dialog[open]')");
    await evaluate("[...document.querySelectorAll('dialog[open] button')].find(b=>b.textContent.includes('Confirmar')).click()");
    await wait("document.body.textContent.includes('borrador se conserva')"); await capture('conflicto-390');
    assert.equal(await evaluate("document.querySelector('#field-actuation-descripcion').value"), 'Edición de prueba visual');
    mode = 'offline'; await navigate('/actuaciones/nuevo'); await wait("document.querySelector('#actuation-case option[value=\"80\"]')");
    await select('#actuation-case', '80'); await wait("document.querySelector('#field-actuation-fecha')"); await fill(); await click('.save-page');
    await wait("document.querySelector('dialog[open]')");
    await evaluate("[...document.querySelectorAll('dialog[open] button')].find(b=>b.textContent.includes('Confirmar')).click()");
    await wait("document.body.textContent.includes('Resultado incierto')"); await capture('incierto-390');
    for(const state of ['empty','error','loading']) {
      mode=state; await viewport(1440); await navigate('/actuaciones');
      await wait(state==='empty'?"document.querySelector('.empty-state')":state==='error'?"document.body.textContent.includes('Reintentar consulta')":"document.querySelector('app-loading')");
      await capture('listado-'+state+'-1440');
    }
    for (const state of ['empty', 'error', 'loading']) {
      mode = state; await viewport(1440); await navigate('/actuaciones/nuevo');
      await wait(state === 'empty' ? "document.body.textContent.includes('No hay expedientes')" : state === 'error' ? "document.querySelector('button') && document.body.textContent.includes('Reintentar consulta')" : "document.querySelector('app-loading')");
      await capture(state + '-1440');
    }
    mode = 'ok'; preview = true; role = 'Asistente'; await navigate('/actuaciones/nuevo');
    await wait("location.pathname === '/acceso-denegado'");
    assert.equal(writes.length, 3);
    assert.deepEqual(runtimeErrors, []);
    fs.writeFileSync(path.join(output, 'review.json'), JSON.stringify({ simulatedTransport: true, reports, requests, writes, runtimeErrors }, null, 2));
    console.log(JSON.stringify({ screens: reports.length, violations: reports.flatMap(r=>r.accessibility.violations).length,
      overflow: reports.some(r=>r.geometry.overflow), writes: writes.length, previewDenied: true, keyboard: true }));
  } finally { ws?.close(); chrome.kill(); }
}
run().catch((error) => { console.error(error); process.exitCode = 1; });
