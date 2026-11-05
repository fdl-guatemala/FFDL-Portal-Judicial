// Run from repository root. All API requests are intercepted; no real writes.
const fs = require('node:fs'), path = require('node:path');
const out = path.resolve('frontend/docs/3g-visual');
async function run() {
  const tab = await (await fetch('http://127.0.0.1:9230/json/new?about:blank', { method: 'PUT' })).json();
  const ws = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; });
  let n = 0, mode = 'ok'; const pending = new Map(), writes = [], reports = [], requests = [];
  const user = { id: 11, nombre: 'Usuario de prueba', correo: 'fixture@example.test', rol: 'Admin', rolId: 1, sucursalId: null };
  const caso = { id: 80, sucursalId: 1, correlativo: 126, grupoId: null, noAsistenciaFinanciera: 'AF-126', tipoGarantiaId: 1, fechaTrasladoJuridico: '2020-07-24', juzgado: 'Juzgado Primero Civil', noExpediente: 'JV-2026-014', oficialId: 1, tipoJuicioId: 1, estadoId: 1, fechaPresentacionDemanda: null, demandaPresentada: false, conLugar: false, oficiosEntregadosJuzgado: false, oficiosBancosPresentados: false, oficioSalarioPresentado: false, cancelado: false, desistido: false, archivado: false, actualizadoEn: '2026-11-04T12:00:00', version: 4 };
  const person = { id: 90, casoId: 80, nombre: 'Persona de prueba A', montoDemanda: 13200, capital: 100, gastosAdministrativos: 20, mora: 5, saldoSistema: 125, gastosCobranza: 10, costasProcesales: 13.5, edictos: 3, origenDatos: null, referenciaOrigen: null, version: 7, totalCobrar: 151.5 };
  let history = [{ id: 30, casoId: 80, demandadoId: null, fecha: '2026-11-01', descripcion: 'Presentación de memorial', usuarioId: 11, version: 4 }, { id: 31, casoId: 80, demandadoId: 90, fecha: '2026-10-30', descripcion: 'Notificación individual', usuarioId: 11, version: 2 }];
  const send = (method, params = {}) => new Promise((resolve, reject) => { const id = ++n; pending.set(id, [resolve, reject]); ws.send(JSON.stringify({ id, method, params })); });
  ws.onmessage = (event) => {
    const m = JSON.parse(event.data);
    if (m.id) { const p = pending.get(m.id); if (p) { pending.delete(m.id); m.error ? p[1](Error(JSON.stringify(m.error))) : p[0](m.result); } return; }
    if (m.method !== 'Fetch.requestPaused') return;
    const r = m.params, u = new URL(r.request.url), p = u.pathname; requests.push({ method: r.request.method, path: p, query: u.search });
    let body, status = 200;
    if (['POST', 'PUT'].includes(r.request.method) && p.startsWith('/api/actuaciones')) {
      const data = JSON.parse(r.request.postData); writes.push({ method: r.request.method, path: p, data, mode });
      if (mode === 'offline') { void send('Fetch.failRequest', { requestId: r.requestId, errorReason: 'ConnectionReset' }); return; }
      if (mode === '409') { status = 409; body = { status: 409, error: 'Conflicto de integridad' }; }
      else if (r.request.method === 'POST') { status = 201; body = { ...data, id: 40 + writes.length, usuarioId: 11, version: 0 }; history.push(body); }
      else { const id = Number(p.split('/').at(-1)); body = { ...history.find(a => a.id === id), ...data, version: data.version + 1 }; history = history.map(a => a.id === id ? body : a); }
    } else if (p === '/api/auth/login') body = { accessToken: 'fixture.' + Buffer.from(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 })).toString('base64url') + '.signature', tokenType: 'Bearer', expiresIn: 3600 };
    else if (p === '/api/auth/me') body = user;
    else if (p === '/api/casos/80') body = caso;
    else if (p === '/api/demandados/90') body = person;
    else if (p === '/api/demandados') body = [person];
    else if (p === '/api/casos') body = [caso];
    else if (/^\/api\/actuaciones\/\d+$/.test(p)) body = history.find(a => a.id === Number(p.split('/').at(-1)));
    else if (p === '/api/actuaciones') body = history.filter(a => !u.searchParams.has('demandadoId') || a.demandadoId === null || a.demandadoId === Number(u.searchParams.get('demandadoId'))).sort((a,b) => b.fecha.localeCompare(a.fecha) || b.id - a.id);
    else if (['/api/documentos', '/api/grupos'].includes(p)) body = [];
    else if (p === '/api/sucursales') body = [{ id: 1, codigo: 'C', nombre: 'Central' }];
    else if (p === '/api/estados') body = [{ id: 1, nombre: 'En proceso', esFinal: false }];
    else body = [{ id: 1, nombre: 'Catálogo autorizado' }];
    void send('Fetch.fulfillRequest', { requestId: r.requestId, responseCode: status, responseHeaders: [{ name: 'Content-Type', value: 'application/json' }], body: Buffer.from(JSON.stringify(body)).toString('base64') });
  };
  const evaluate = async (expression, awaitPromise = false) => { const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise }); if (r.exceptionDetails) throw Error(JSON.stringify(r.exceptionDetails)); return r.result.value; };
  const wait = async (exp) => { for (let i = 0; i < 150; i++) { if (await evaluate(exp)) return; await new Promise(r => setTimeout(r, 100)); } throw Error('Timeout: ' + exp); };
  const click = (label) => evaluate(`(()=>{const el=[...document.querySelectorAll('button,a')].find(e=>e.textContent.trim()===${JSON.stringify(label)});if(!el)throw Error('Missing button');el.click()})()`);
  const fill = (selector, value) => evaluate(`(()=>{const e=document.querySelector(${JSON.stringify(selector)});Object.getOwnPropertyDescriptor(e.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value').set.call(e,${JSON.stringify(value)});e.dispatchEvent(new Event('input',{bubbles:true}))})()`);
  const capture = async (name) => {
    await evaluate('document.fonts.ready.then(()=>true)', true);
    await evaluate(fs.readFileSync('frontend/.angular/review-3b/axe.min.js', 'utf8'));
    const axe = await evaluate(`axe.run(document.querySelector('dialog[open]')||document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa','best-practice']}}).then(r=>({violations:r.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),incomplete:r.incomplete.map(v=>({id:v.id,nodes:v.nodes.map(n=>n.target)}))}))`, true);
    const geometry = await evaluate(`({overflow:document.documentElement.scrollWidth>innerWidth,viewport:[innerWidth,innerHeight],font:getComputedStyle(document.body).fontFamily,focus:document.activeElement?.id,images:[...document.images].map(i=>({loaded:i.complete&&i.naturalWidth>0,rect:i.getBoundingClientRect().toJSON()})),duplicateIds:[...document.querySelectorAll('[id]')].map(e=>e.id).filter((v,i,a)=>a.indexOf(v)!==i)})`);
    const contrast = await evaluate(`(()=>{const lum=s=>{const c=s.match(/[\\d.]+/g).slice(0,3).map(Number).map(v=>v/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4);return c[0]*.2126+c[1]*.7152+c[2]*.0722};return [...document.querySelectorAll('#field-actuation-descripcion,dialog[open] p')].map(e=>{const s=getComputedStyle(e);let p=e,bg=s.backgroundColor;while(bg==='rgba(0, 0, 0, 0)'&&p.parentElement){p=p.parentElement;bg=getComputedStyle(p).backgroundColor}const f=lum(s.color),b=lum(bg);return {target:e.id||'dialog p',foreground:s.color,background:bg,ratio:(Math.max(f,b)+.05)/(Math.min(f,b)+.05)}})})()`);
    const shot = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true }); fs.writeFileSync(path.join(out, name + '.png'), Buffer.from(shot.data, 'base64')); reports.push({ name, axe, geometry, contrast });
  };
  const viewport = (width) => send('Emulation.setDeviceMetricsOverride', { width, height: 1100, deviceScaleFactor: 1, mobile: width < 600 });
  await send('Page.enable'); await send('Runtime.enable'); await send('Fetch.enable', { patterns: [{ urlPattern: '*/api/*' }] }); await viewport(1440);
  await send('Page.navigate', { url: 'http://127.0.0.1:4302/casos/registrados/80?tab=actuaciones' });
  await wait(`!!document.querySelector('input[type=email]')`); await fill('input[type=email]', 'fixture@example.test'); await fill('input[type=password]', 'solo-fixture'); await click('Iniciar sesión');
  await wait(`!!document.querySelector('.chronology article')`); await click('Registrar actuación'); await wait(`!!document.querySelector('#field-actuation-fecha')`);
  await capture('crear-general-1440'); await viewport(390); await capture('crear-general-390'); await viewport(768); await capture('crear-general-768'); await viewport(1440);
  await fill('#field-actuation-fecha', '2026-11-04'); await fill('#field-actuation-descripcion', 'Seguimiento general de prueba');
  await click('Guardar actuación'); await wait(`!!document.querySelector('dialog[open]')`); await capture('confirmar-creacion'); await click('Confirmar');
  await wait(`!document.querySelector('app-actuacion-editor')`); await capture('general-guardada');
  await evaluate(`document.querySelector('a.open')?.click()`); // Case tab is actuaciones, so navigate using client router link below.
  await evaluate(`(()=>{const a=document.createElement('a');a.href='/demandados/90?casoId=80';document.body.append(a);a.click()})()`);
  // Full navigation intentionally requires a new login, preserving 3B policy.
  await wait(`!!document.querySelector('input[type=email]')`); await fill('input[type=email]', 'fixture@example.test'); await fill('input[type=password]', 'solo-fixture'); await click('Iniciar sesión');
  await wait(`document.querySelector('h1')?.textContent.includes('Ficha individual')`);
  await wait(`!!document.querySelector('[aria-label="Editar actuación 30"]')`);
  await evaluate(`document.querySelector('[aria-label="Editar actuación 30"]').click()`); await wait(`!!document.querySelector('#field-actuation-fecha')`);
  await capture('editar-general-desde-individual'); await fill('#field-actuation-descripcion', 'Cambio general de prueba');
  mode = '409'; await click('Guardar actuación'); await wait(`!!document.querySelector('dialog[open]')`); await capture('confirmar-edicion-general'); await click('Confirmar');
  await wait(`document.querySelector('.actuation-editor')?.textContent.includes('Conflicto de versión')`); await capture('conflicto');
  await click('Consultar datos actuales'); await wait(`!!document.querySelector('.server-snapshot')`); await capture('consulta-sin-reemplazo');
  await click('Descartar borrador y cargar estos datos'); await wait(`!!document.querySelector('dialog[open]')`); await click('Confirmar');
  mode = 'ok'; await fill('#field-actuation-descripcion', 'Edición general confirmada'); await click('Guardar actuación'); await wait(`!!document.querySelector('dialog[open]')`); await click('Confirmar');
  await wait(`!document.querySelector('app-actuacion-editor')`); await capture('edicion-guardada');
  await click('Registrar actuación'); await wait(`!!document.querySelector('#field-actuation-fecha')`); await capture('crear-individual');
  await fill('#field-actuation-fecha', '2026-11-04'); await fill('#field-actuation-descripcion', 'Individual de prueba'); await click('Guardar actuación'); await wait(`!!document.querySelector('dialog[open]')`); await click('Confirmar'); await wait(`!document.querySelector('app-actuacion-editor')`);
  await click('Registrar actuación'); await wait(`!!document.querySelector('#field-actuation-fecha')`); await fill('#field-actuation-fecha', '2026-11-04'); await fill('#field-actuation-descripcion', 'Resultado incierto de prueba'); mode = 'offline';
  await click('Guardar actuación'); await wait(`!!document.querySelector('dialog[open]')`); await click('Confirmar'); await wait(`document.querySelector('.actuation-editor')?.textContent.includes('Resultado incierto')`); await capture('post-incierto');
  await click('Revisar historial'); await wait(`!!document.querySelector('.chronology article')`); await capture('revision-con-borrador');
  await viewport(390); await capture('post-incierto-390');
  fs.writeFileSync(path.join(out, 'review.json'), JSON.stringify({ simulated: true, reports, requests, writes }, null, 2));
  console.log(JSON.stringify({ screens: reports.length, writes: writes.length, violations: reports.filter(r => r.axe.violations.length), incomplete: reports.filter(r => r.axe.incomplete.length), overflow: reports.filter(r => r.geometry.overflow), duplicateIds: reports.filter(r => r.geometry.duplicateIds.length) }));
  ws.close();
}
run().catch(e => { console.error(e); process.exit(1); });
