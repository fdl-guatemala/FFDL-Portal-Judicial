const fs=require('node:fs'),path=require('node:path');const out=path.resolve('frontend/.angular/review-3e');
async function run(){
const target=await(await fetch('http://127.0.0.1:9228/json/new?about:blank',{method:'PUT'})).json();const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
let id=0,posts=0,fail=false; const requests=[];const pending=new Map(),reports=[];const user={id:11,nombre:'Usuario de prueba',correo:'fixture@example.test',rol:'Admin',rolId:1,sucursalId:null};
const sampleCase={id:80,sucursalId:1,correlativo:10,grupoId:null,noAsistenciaFinanciera:null,tipoGarantiaId:null,fechaTrasladoJuridico:'2026-11-04',juzgado:null,noExpediente:'REAL-10',oficialId:null,tipoJuicioId:null,estadoId:null,fechaPresentacionDemanda:null,demandaPresentada:false,conLugar:false,oficiosEntregadosJuzgado:false,oficiosBancosPresentados:false,oficioSalarioPresentado:false,cancelado:false,desistido:false,archivado:false,actualizadoEn:'2026-11-04T10:00:00',version:0};
sampleCase.correlativo=126; sampleCase.juzgado='Juzgado Primero Civil';sampleCase.noExpediente='JV-2026-014';sampleCase.fechaTrasladoJuridico='2020-07-24';sampleCase.estadoId=1; sampleCase.tipoJuicioId=1; sampleCase.noAsistenciaFinanciera='AF-001'; let response={caso:sampleCase,grupo:null,demandados:[{id:90,casoId:80,nombre:'Persona de prueba A',montoDemanda:13200,capital:12000,gastosAdministrativos:100,mora:50,saldoSistema:12450,gastosCobranza:20,costasProcesales:1125,edictos:0,totalCobrar:null,origenDatos:null,referenciaOrigen:null,version:0},{id:91,casoId:80,nombre:'Persona de prueba B',montoDemanda:null,capital:0,gastosAdministrativos:20,mora:5,saldoSistema:8320,gastosCobranza:10,costasProcesales:null,edictos:3,totalCobrar:151.5,version:0}]};
const send=(method,params={})=>new Promise((resolve,reject)=>{const n=++id;pending.set(n,[resolve,reject]);ws.send(JSON.stringify({id:n,method,params}));});
ws.onmessage=event=>{const m=JSON.parse(event.data);if(m.id){const p=pending.get(m.id);if(p){pending.delete(m.id);m.error?p[1](new Error(JSON.stringify(m.error))):p[0](m.result);}}
if(m.method==='Fetch.requestPaused'){const r=m.params;const u=new URL(r.request.url),pathname=u.pathname;let body,status=200; requests.push(pathname);
if(pathname==='/api/auth/login')body={accessToken:'fixture.'+Buffer.from(JSON.stringify({exp:Math.floor(Date.now()/1000)+3600})).toString('base64url')+'.signature',tokenType:'Bearer',expiresIn:3600,usuario:user};
else if(pathname==='/api/auth/me')body=user;
else if(pathname==='/api/sucursales')body=[{id:1,codigo:'A',nombre:'Central'},{id:2,codigo:'B',nombre:'Sucursal Norte'}];
else if(pathname==='/api/casos/registro-completo'){posts++;const request=JSON.parse(r.request.postData);status=201;response={caso:{...sampleCase,...request.caso,grupoId:request.grupo?20:null},grupo:request.grupo?{...request.grupo,id:20,version:0}:null,demandados:request.demandados.map((p,i)=>({...p,id:90+i,casoId:80,version:0,saldoSistema:i?10.05:125,costasProcesales:i?1.01:13.5,totalCobrar:i?11.06:151.5}))};body=response;}
else if(pathname==='/api/estados')body=[{id:1,nombre:'En proceso',esFinal:false},{id:2,nombre:'Presentada',esFinal:false},{id:3,nombre:'Cancelado',esFinal:true}]; else if(pathname==='/api/casos'){body=Array.from({length:28},(_,i)=>({...sampleCase,id:80+i,correlativo:126+i,sucursalId:i%2+1,estadoId:i%3+1,noAsistenciaFinanciera:'1-6019-1-2019',noExpediente:'JV-2026-'+String(i+14).padStart(3,'0')}));if(fail){status=500;body={};}} else if(pathname==='/api/casos/80')body=response.caso;
else if(pathname==='/api/demandados/90')body=response.demandados[0];
else if(pathname==='/api/actuaciones'){body=[
{id:3,casoId:80,demandadoId:null,fecha:'2026-10-20',descripcion:'Presentación de memorial',usuarioId:11,version:0},
{id:2,casoId:80,demandadoId:90,fecha:'2026-10-14',descripcion:'Notificación al demandado',usuarioId:11,version:0},
{id:1,casoId:80,demandadoId:null,fecha:'2026-10-09',descripcion:'Actualización del expediente',usuarioId:11,version:0}];if(fail){status=500;body={};}}
else if(pathname==='/api/documentos')body=['Escrito de demanda.pdf','Constancia de aviso.pdf','Oficio de juzgado.pdf'].map((nombre,i)=>({id:i+1,casoId:80,demandadoId:i===1?90:null,nombre,tipo:'application/pdf',tamanoBytes:1024,subidoPor:11,subidoEn:'2026-10-20T10:00:00',version:0,ruta:'/servidor/interno/secreto.pdf'}));
else if(pathname==='/api/demandados')body=response.demandados;
else if(pathname==='/api/grupos/20')body=response.grupo;
else body=[{id:1,nombre:'Catálogo autorizado',esFinal:false}];
send('Fetch.fulfillRequest',{requestId:r.requestId,responseCode:status,responseHeaders:[{name:'Content-Type',value:'application/json'},{name:'Cache-Control',value:'no-store'}],body:Buffer.from(JSON.stringify(body)).toString('base64')}).catch(e=>console.error(e.message));}};
const evaluate=async(expression,awaitPromise=false)=>{const r=await send('Runtime.evaluate',{expression,returnByValue:true,awaitPromise});if(r.exceptionDetails)throw new Error(JSON.stringify(r.exceptionDetails));return r.result.value;};
const wait=async(exp)=>{for(let n=0;n<150;n++){if(await evaluate(exp))return;await new Promise(r=>setTimeout(r,100));}throw new Error('Timeout: '+exp);};
async function click(text){await evaluate("(()=>{const b=[...document.querySelectorAll('button,a')].find(e=>e.textContent.trim()==="+JSON.stringify(text)+");if(!b)throw new Error('Missing action');b.click();return true;})()");}
async function fill(values){await evaluate("(()=>{for(const [id,value] of Object.entries("+JSON.stringify(values)+")){const i=document.getElementById(id);if(!i)throw new Error('Missing '+id);Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(i,value);i.dispatchEvent(new Event('input',{bubbles:true}));}return true;})()");}
async function capture(name){await evaluate('document.fonts.ready.then(()=>true)',true);await new Promise(r=>setTimeout(r,250));await evaluate(fs.readFileSync('frontend/.angular/review-3b/axe.min.js','utf8'));
const axe=await evaluate("axe.run(document.querySelector('app-column-selector details[open] .options') || document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa','best-practice']}}).then(r=>({violations:r.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),incomplete:r.incomplete.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),passes:r.passes.length}))",true);
const geometry=await evaluate("({overflow:document.documentElement.scrollWidth>innerWidth,viewport:[innerWidth,innerHeight],font:getComputedStyle(document.body).fontFamily,images:[...document.images].map(i=>({loaded:i.complete&&i.naturalWidth>0,src:new URL(i.src).pathname,rect:i.getBoundingClientRect().toJSON(),fit:getComputedStyle(i).objectFit})),tableScroll:document.querySelector('.table-wrap')?document.querySelector('.table-wrap').scrollWidth-document.querySelector('.table-wrap').clientWidth:0,headings:[...document.querySelectorAll('thead th')].map(e=>e.textContent.trim()),filterTops:[...document.querySelectorAll('.main-filters input,.main-filters select,.more-toggle')].map(e=>Math.round(e.getBoundingClientRect().top)),dataFont:document.querySelector('td')?getComputedStyle(document.querySelector('td')).fontSize:null,headerFont:document.querySelector('th')?getComputedStyle(document.querySelector('th')).fontSize:null,notice:!!document.querySelector('.mock-notice'),duplicateIds:[...document.querySelectorAll('[id]')].map(n=>n.id).filter((v,i,a)=>a.indexOf(v)!==i)})");
const shot=await send('Page.captureScreenshot',{format:'png',captureBeyondViewport:true});fs.writeFileSync(path.join(out,name+'.png'),Buffer.from(shot.data,'base64'));reports.push({name,axe,geometry});}



function assert(v,m){if(!v)throw new Error(m);}
await send('Page.enable');await send('Runtime.enable');await send('Fetch.enable',{patterns:[{urlPattern:'*/api/*'}]});
await send('Emulation.setDeviceMetricsOverride',{width:1440,height:1000,deviceScaleFactor:1,mobile:false});
await send('Page.navigate',{url:'http://127.0.0.1:4200/casos/registrados/80'});
await wait("document.querySelector('input[type=email]')");
await evaluate("(()=>{const s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;for(const [selector,value]of[['input[type=email]','fixture@example.test'],['input[type=password]','solo-fixture']]){const i=document.querySelector(selector);s.call(i,value);i.dispatchEvent(new Event('input',{bubbles:true}));}document.querySelector('button[type=submit]').click();return true;})()");
await wait("document.querySelectorAll('.person-card').length===2");
await capture('caso-1440');
await send('Input.dispatchKeyEvent',{type:'keyDown',key:'Tab',code:'Tab',windowsVirtualKeyCode:9});
await send('Input.dispatchKeyEvent',{type:'keyUp',key:'Tab',code:'Tab',windowsVirtualKeyCode:9});
await evaluate("document.querySelector('.open').focus()");
assert(await evaluate("getComputedStyle(document.activeElement).outlineStyle==='solid'"),'No visible keyboard focus');
await capture('foco-teclado');
await send('Input.dispatchKeyEvent',{type:'keyDown',key:'Enter',code:'Enter',windowsVirtualKeyCode:13});
await send('Input.dispatchKeyEvent',{type:'keyUp',key:'Enter',code:'Enter',windowsVirtualKeyCode:13});
await wait("document.querySelectorAll('.chronology article').length===3");
await evaluate("document.querySelector('.back').click()");
await wait("document.querySelectorAll('.person-card').length===2");

await evaluate("document.querySelector('.open').click()");
await wait("document.querySelectorAll('.chronology article').length===3");
await capture('demandado-1440');
assert(!await evaluate("document.body.innerHTML.includes('/servidor/')"),'Internal path exposed');
assert(!await evaluate("!!document.querySelector('.document-card a')"),'Download link exists');
for(const tab of ['general','finanzas','documentos','actuaciones']){
await evaluate("[...document.querySelectorAll('.tabs a')].find(a=>a.href.includes('tab="+tab+"')).click()");
await wait("document.querySelector('.tabs [aria-current=page]').getAttribute('href').includes('tab="+tab+"')");
await capture('demandado-'+tab);
}
await send('Page.reload');await wait("document.querySelector('input[type=email]')");await evaluate("(()=>{const s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;for(const [selector,value]of[['input[type=email]','fixture@example.test'],['input[type=password]','solo-fixture']]){const i=document.querySelector(selector);s.call(i,value);i.dispatchEvent(new Event('input',{bubbles:true}));}document.querySelector('button[type=submit]').click();return true;})()");
await wait("document.querySelectorAll('.chronology article').length===3");await capture('demandado-recarga');
for(const width of [768,390]){
await send('Emulation.setDeviceMetricsOverride',{width,height:1000,deviceScaleFactor:1,mobile:width<600});
await capture('demandado-'+width);
assert(!reports.at(-1).geometry.overflow,'Overflow demandado '+width);
await evaluate("document.querySelector('.back').click()");
await wait("document.querySelectorAll('.person-card').length===2");await capture('caso-'+width);
assert(!reports.at(-1).geometry.overflow,'Overflow caso '+width);
await evaluate("document.querySelector('.open').click()");await wait("document.querySelectorAll('.chronology article').length===3");
}
await evaluate("document.querySelector('.back').click()");await wait("document.querySelectorAll('.person-card').length===2");
await send('Emulation.setDeviceMetricsOverride',{width:1440,height:1000,deviceScaleFactor:1,mobile:false});
for(const tab of ['general','actuaciones','documentos']){
await evaluate("[...document.querySelectorAll('.tabs a')].find(a=>a.href.includes('tab="+tab+"')).click()");
await wait("document.querySelector('.tabs [aria-current=page]').getAttribute('href').includes('tab="+tab+"')");
await capture('caso-'+tab);
}
fail=true;
await evaluate("[...document.querySelectorAll('.tabs a')].find(a=>a.href.includes('tab=demandados')).click()");
await evaluate("document.querySelector('.open').click()");
await wait("!!document.querySelector('[role=alert]')");await capture('error-actuaciones');
assert(await evaluate("document.querySelectorAll('.documents li').length===3"),'Documents lost with history failure');
const errors=reports.flatMap(r=>r.axe.violations.map(v=>({screen:r.name,...v})));
fs.writeFileSync(out+'/review.json',JSON.stringify({reports,requests,posts,errors,simulated:true},null,2));
console.log(JSON.stringify({screens:reports.length,errors,incomplete:reports.filter(r=>r.axe.incomplete.length).map(r=>({name:r.name,items:r.axe.incomplete})),geometry:reports.map(r=>({name:r.name,...r.geometry}))}));
ws.close();
}
run().catch(e=>{console.error(e);process.exit(1);});
