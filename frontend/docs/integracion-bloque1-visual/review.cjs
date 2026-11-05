// Run from repository root with local Chrome CDP on 9231 and server.cjs on 4303.
// Every API request is intercepted. No request reaches Spring Boot or PostgreSQL.
const fs = require('node:fs'), path = require('node:path');
const out = path.resolve('frontend/docs/integracion-bloque1-visual');
async function run() {
  const tab = await (await fetch('http://127.0.0.1:9231/json/new?about:blank', { method: 'PUT' })).json();
  const ws = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; });
  let n = 0; const pending = new Map(), requests = [], reports = [];
  let user = { id: 11, nombre: 'Cuenta de prueba', correo: 'fixture@example.test', rol: 'Admin', rolId: 1, sucursalId: null };
  const caso = { id: 80, sucursalId: 1, correlativo: 126, grupoId: null, noAsistenciaFinanciera: 'AF-126', tipoGarantiaId: 1, fechaTrasladoJuridico: '2020-07-24', juzgado: 'Juzgado Primero Civil', noExpediente: 'JV-2026-014', oficialId: 1, tipoJuicioId: 1, estadoId: 1, fechaPresentacionDemanda: null, demandaPresentada: false, conLugar: false, oficiosEntregadosJuzgado: false, oficiosBancosPresentados: false, oficioSalarioPresentado: false, cancelado: false, desistido: false, archivado: false, actualizadoEn: '2026-11-04T12:00:00', version: 4 };
  const person = { id: 90, casoId: 80, nombre: 'Persona de prueba A', montoDemanda: 13200, capital: 100, gastosAdministrativos: 20, mora: 5, saldoSistema: 125, gastosCobranza: 10, costasProcesales: 13.5, edictos: 3, origenDatos: null, referenciaOrigen: null, version: 7, totalCobrar: 151.5 };
  const send = (method, params = {}) => new Promise((resolve, reject) => { const id = ++n; pending.set(id, [resolve, reject]); ws.send(JSON.stringify({ id, method, params })); });
  ws.onmessage = event => {
    const m = JSON.parse(event.data);
    if (m.id) { const p = pending.get(m.id); if (p) { pending.delete(m.id); m.error ? p[1](Error(JSON.stringify(m.error))) : p[0](m.result); } return; }
    if (m.method !== 'Fetch.requestPaused') return;
    const r = m.params, p = new URL(r.request.url).pathname; requests.push({ method: r.request.method, path: p });
    let body, status = 200;
    if (p === '/api/auth/login') body = { accessToken: 'fixture.' + Buffer.from(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 })).toString('base64url') + '.signature', tokenType: 'Bearer', expiresIn: 3600 };
    else if (r.request.method !== 'GET') { status = 403; body = {}; }
    else if (p === '/api/auth/me') body = user;
    else if (p === '/api/casos') body = [caso];
    else if (p === '/api/casos/80') body = caso;
    else if (p === '/api/demandados') body = [person];
    else if (p === '/api/demandados/90') body = person;
    else if (p === '/api/sucursales') body = [{ id: 1, codigo: 'C', nombre: 'Central' }];
    else if (p === '/api/sucursales/1') body = { id: 1, codigo: 'C', nombre: 'Central' };
    else if (p === '/api/estados') body = [{ id: 1, nombre: 'En proceso', esFinal: false }];
    else if (['/api/tiposJuicio', '/api/tiposGarantia', '/api/oficiales'].includes(p)) body = [{ id: 1, nombre: 'Catálogo de prueba' }];
    else if (p === '/api/actuaciones') body = [{ id: 30, casoId: 80, demandadoId: null, fecha: '2026-11-01', descripcion: 'Memorial de prueba', usuarioId: 11, version: 4 }];
    else if (['/api/documentos', '/api/grupos'].includes(p)) body = [];
    else { status = 404; body = {}; }
    void send('Fetch.fulfillRequest', { requestId: r.requestId, responseCode: status, responseHeaders: [{ name: 'Content-Type', value: 'application/json' }], body: Buffer.from(JSON.stringify(body)).toString('base64') });
  };
  const evaluate = async (expression, awaitPromise = false) => { const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise }); if (r.exceptionDetails) throw Error(JSON.stringify(r.exceptionDetails)); return r.result.value; };
  const wait = async exp => { for (let i = 0; i < 200; i++) { if (await evaluate(exp)) return; await new Promise(r => setTimeout(r, 100)); } throw Error('Timeout: ' + exp); };
  const click = label => evaluate(`(()=>{const el=[...document.querySelectorAll('button,a')].find(e=>e.textContent.trim()===${JSON.stringify(label)});if(!el)throw Error('Missing action '+${JSON.stringify(label)});el.click()})()`);
  const fill = (selector, value) => evaluate(`(()=>{const e=document.querySelector(${JSON.stringify(selector)});Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(e,${JSON.stringify(value)});e.dispatchEvent(new Event('input',{bubbles:true}))})()`);
  const viewport = width => send('Emulation.setDeviceMetricsOverride', { width, height: 1000, deviceScaleFactor: 1, mobile: width < 600 });
  const navigate = async (url, ready = `!!document.querySelector('#integration-title')`) => {
    await send('Page.navigate', { url: 'http://127.0.0.1:4303' + url });
    await wait(`!!document.querySelector('input[type=email]')`);
    await fill('input[type=email]', 'fixture@example.test'); await fill('input[type=password]', 'solo-fixture'); await click('Iniciar sesión');
    await wait(ready);
  };
  const capture = async name => {
    await evaluate('document.fonts.ready.then(()=>true)', true);
    await evaluate(fs.readFileSync('frontend/.angular/review-3b/axe.min.js', 'utf8'));
    const axe = await evaluate(`axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa','best-practice']}}).then(r=>({violations:r.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),incomplete:r.incomplete.map(v=>({id:v.id,nodes:v.nodes.map(n=>n.target)}))}))`, true);
    const geometry = await evaluate(`({url:location.pathname+location.search,overflow:document.documentElement.scrollWidth>innerWidth,viewport:[innerWidth,innerHeight],font:getComputedStyle(document.body).fontFamily,images:[...document.images].map(i=>({loaded:i.complete&&i.naturalWidth>0,rect:i.getBoundingClientRect().toJSON()})),duplicateIds:[...document.querySelectorAll('[id]')].map(e=>e.id).filter((v,i,a)=>a.indexOf(v)!==i),sidebar:[...document.querySelectorAll('app-sidebar a')].map(a=>({label:a.textContent.trim(),href:a.getAttribute('href')})),pendingLinks:[...document.querySelectorAll('.integration-card a')].map(a=>a.getAttribute('href')),hasMetrics:!!document.querySelector('.metrics')})`);
    const shot = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true }); fs.writeFileSync(path.join(out, name + '.png'), Buffer.from(shot.data, 'base64')); reports.push({ name, axe, geometry });
  };
  await send('Page.enable'); await send('Runtime.enable'); await send('Fetch.enable', { patterns: [{ urlPattern: '*/api/*' }] }); await viewport(1440);
  await navigate('/panel-control'); await capture('panel-1440');
  for (const width of [768, 390]) { await viewport(width); await capture('panel-' + width); }
  await viewport(1440);
  for (const [name, url] of [['actuaciones-nuevo', '/actuaciones/nuevo?casoId=999&demandadoId=999'], ['actuaciones-editar', '/actuaciones/999/editar'], ['documento', '/documentos/999'], ['demandados-nuevo', '/demandados/nuevo'], ['usuarios', '/usuarios'], ['auditoria', '/auditoria/999']]) {
    const start = requests.length; await navigate(url); await capture(name);
    const domain = requests.slice(start).filter(r => !r.path.startsWith('/api/auth/') && !r.path.startsWith('/api/sucursales/'));
    if (domain.length) throw Error('Pending screen consulted domain data: ' + JSON.stringify(domain));
  }
  // Exercise the actual sidebar link and real summary transport.
  await click('Actuaciones por expediente'); await wait(`!!document.querySelector('app-case-summary table')`); await capture('menu-resumen-real');
  await evaluate(`document.querySelector('a[href="/casos/registrados/80"]').click()`); await wait(`!!document.querySelector('a.open')`); await capture('ficha-real');
  await evaluate(`document.querySelector('a.open').click()`); await wait(`!!document.querySelector('.chronology article')`); await capture('demandado-cronologia-real');
  user = { ...user, rol: 'Asistente', rolId: 2, sucursalId: 1 };
  await navigate('/panel-control'); await capture('panel-asistente');
  // Login keeps 3B's safe fallback when the requested return URL is not permitted.
  await navigate('/usuarios', `!!document.querySelector('app-case-summary table')`); await capture('usuarios-destino-seguro');
  if (await evaluate('location.pathname') !== '/dashboard') throw Error('Unsafe login destination');
  user = { ...user, rol: 'Gerencia general', rolId: 5, sucursalId: null };
  await navigate('/panel-control'); await capture('panel-lectura-global');
  await evaluate(`document.querySelector('.integration-card a').focus()`);
  await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Tab', code: 'Tab', windowsVirtualKeyCode: 9 });
  await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Tab', code: 'Tab', windowsVirtualKeyCode: 9 });
  const focus = await evaluate(`(()=>{const a=document.activeElement;return {href:a.getAttribute('href'),outline:getComputedStyle(a).outlineStyle,width:getComputedStyle(a).outlineWidth}})()`);
  if (focus.outline !== 'solid') throw Error('Keyboard focus is not visible');
  await capture('foco-teclado');
  const result = { simulatedTransport: true, reports, requests, focus, domainWrites: requests.filter(r => r.method !== 'GET' && r.path !== '/api/auth/login') };
  fs.writeFileSync(path.join(out, 'review.json'), JSON.stringify(result, null, 2));
  console.log(JSON.stringify({ screens: reports.length, violations: reports.filter(r => r.axe.violations.length), incomplete: reports.filter(r => r.axe.incomplete.length), overflow: reports.filter(r => r.geometry.overflow), duplicateIds: reports.filter(r => r.geometry.duplicateIds.length), domainWrites: result.domainWrites, focus }));
  ws.close();
}
run().catch(e => { console.error(e); process.exit(1); });
