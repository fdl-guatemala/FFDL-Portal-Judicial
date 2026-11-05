const fs=require('node:fs'), path=require('node:path');
const out=path.resolve('frontend/.angular/review-3f');
async function run(){
const t=await(await fetch('http://127.0.0.1:9229/json/new?about:blank',{method:'PUT'})).json();
const ws=new WebSocket(t.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
let n=0,mode='ok';const pending=new Map(),requests=[],writes=[],reports=[];
let user={id:11,nombre:'Usuario de prueba',correo:'fixture@example.test',rol:'Admin',rolId:1,sucursalId:null};
let caso={id:80,sucursalId:1,correlativo:126,grupoId:null,noAsistenciaFinanciera:'AF-126',tipoGarantiaId:1,fechaTrasladoJuridico:'2020-07-24',juzgado:'Juzgado Primero Civil',noExpediente:'JV-2026-014',oficialId:1,tipoJuicioId:1,estadoId:1,fechaPresentacionDemanda:null,demandaPresentada:false,conLugar:false,oficiosEntregadosJuzgado:false,oficiosBancosPresentados:false,oficioSalarioPresentado:false,cancelado:false,desistido:false,archivado:false,actualizadoEn:'2026-11-04T12:00:00',version:4};
let person={id:90,casoId:80,nombre:'Persona histórica de prueba',montoDemanda:null,capital:100,gastosAdministrativos:20,mora:5,saldoSistema:null,gastosCobranza:10,costasProcesales:33,edictos:3,origenDatos:'LEGACY',referenciaOrigen:'REF-90',version:7,totalCobrar:null};
const send=(method,params={})=>new Promise((resolve,reject)=>{const id=++n;pending.set(id,[resolve,reject]);ws.send(JSON.stringify({id,method,params}));});
ws.onmessage=e=>{const m=JSON.parse(e.data);if(m.id){const p=pending.get(m.id);if(p){pending.delete(m.id);m.error?p[1](Error(JSON.stringify(m.error))):p[0](m.result);}}else if(m.method==='Fetch.requestPaused'){
const r=m.params,u=new URL(r.request.url),p=u.pathname;requests.push({method:r.request.method,path:p});
let body,status=200;
if(r.request.method==='PUT'){
const data=JSON.parse(r.request.postData);writes.push({path:p,data});
if(mode==='offline'){send('Fetch.failRequest',{requestId:r.requestId,errorReason:'ConnectionReset'});return;}
if(mode==='409'){status=409;body={status:409,error:'Conflicto'};}
else if(p==='/api/casos/80'){caso={...caso,...data,version:caso.version+1};body=caso;}
else if(p==='/api/demandados/90'){
const recalc=data.capital!==person.capital;
person={...person,...data,version:person.version+1};
if(recalc)Object.assign(person,{saldoSistema:225.05,costasProcesales:23.51,totalCobrar:261.56});
body=person;
}else{status=400;body={};}
}else if(p==='/api/auth/login')body={accessToken:'fixture.'+Buffer.from(JSON.stringify({exp:Math.floor(Date.now()/1000)+3600})).toString('base64url')+'.signature',tokenType:'Bearer',expiresIn:3600,usuario:user};
else if(p==='/api/auth/me')body=user;
else if(p==='/api/casos/80')body=caso;
else if(p==='/api/demandados/90')body=person;
else if(p==='/api/demandados')body=[person];
else if(p==='/api/casos')body=[caso];
else if(p==='/api/sucursales')body=[{id:1,codigo:'C',nombre:'Central'}];
else if(p==='/api/actuaciones'||p==='/api/documentos'||p==='/api/grupos')body=[];
else if(p==='/api/estados')body=[{id:1,nombre:'En proceso',esFinal:false}];
else body=[{id:1,nombre:'Catálogo autorizado'}];
send('Fetch.fulfillRequest',{requestId:r.requestId,responseCode:status,responseHeaders:[{name:'Content-Type',value:'application/json'},{name:'Cache-Control',value:'no-store'}],body:Buffer.from(JSON.stringify(body)).toString('base64')}).catch(console.error);
}};
const evaluate=async(expression,awaitPromise=false)=>{const r=await send('Runtime.evaluate',{expression,returnByValue:true,awaitPromise});if(r.exceptionDetails)throw Error(JSON.stringify(r.exceptionDetails));return r.result.value;};
const wait=async(exp)=>{for(let i=0;i<200;i++){if(await evaluate(exp))return;await new Promise(r=>setTimeout(r,100));}throw Error('Timeout '+exp);};
const click=async(label)=>evaluate("(()=>{const b=[...document.querySelectorAll('button,a')].find(e=>e.textContent.trim()==="+JSON.stringify(label)+");if(!b)throw Error('Missing '+ "+JSON.stringify(label)+");b.click();return true;})()");
const fill=async(selector,value)=>evaluate("(()=>{const i=document.querySelector("+JSON.stringify(selector)+");Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(i,"+JSON.stringify(value)+");i.dispatchEvent(new Event('input',{bubbles:true}));return true;})()");
const assert=(v,m)=>{if(!v)throw Error(m);};
async function capture(name){
await evaluate('document.fonts.ready.then(()=>true)',true);await new Promise(r=>setTimeout(r,150));
await evaluate(fs.readFileSync('frontend/.angular/review-3b/axe.min.js','utf8'));
const axe=await evaluate("axe.run(document.querySelector('dialog[open]')||document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa','best-practice']}}).then(r=>({violations:r.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),incomplete:r.incomplete.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),passes:r.passes.length}))",true);
let modalContrast=null;
if(await evaluate("!!document.querySelector('dialog[open]')")){
const styles=await evaluate("(()=>{const p=document.querySelector('dialog[open] p'),s=getComputedStyle(p);return {foreground:s.color,background:s.backgroundColor,fontSize:s.fontSize,rect:p.getBoundingClientRect().toJSON()};})()");
const luminance=rgb=>rgb.slice(0,3).map(v=>v/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4).reduce((v,c,i)=>v+c*[.2126,.7152,.0722][i],0);
const fg=luminance(styles.foreground.match(/[\d.]+/g).map(Number)),bg=luminance(styles.background.match(/[\d.]+/g).map(Number));
const ratio=(Math.max(fg,bg)+.05)/(Math.min(fg,bg)+.05);
modalContrast={...styles,ratio,passesAA:ratio>=4.5};
assert(modalContrast.passesAA,'Dialog contrast below AA');
}
const geometry=await evaluate("({url:location.pathname,overflow:document.documentElement.scrollWidth>innerWidth,viewport:[innerWidth,innerHeight],font:getComputedStyle(document.body).fontFamily,images:[...document.images].map(i=>({loaded:i.complete&&i.naturalWidth>0,rect:i.getBoundingClientRect().toJSON(),fit:getComputedStyle(i).objectFit})),duplicateIds:[...document.querySelectorAll('[id]')].map(n=>n.id).filter((v,i,a)=>a.indexOf(v)!==i)})");
const shot=await send('Page.captureScreenshot',{format:'png',captureBeyondViewport:true});fs.writeFileSync(path.join(out,name+'.png'),Buffer.from(shot.data,'base64'));reports.push({name,axe,geometry,modalContrast});
}
async function login(){await wait("!!document.querySelector('input[type=email]')");await fill('input[type=email]','fixture@example.test');await fill('input[type=password]','solo-fixture');await click('Iniciar sesión');}
await send('Page.enable');await send('Runtime.enable');await send('Fetch.enable',{patterns:[{urlPattern:'*/api/*'}]});
await send('Emulation.setDeviceMetricsOverride',{width:1440,height:1100,deviceScaleFactor:1,mobile:false});
await send('Page.navigate',{url:'http://127.0.0.1:4301/casos/registrados/80/editar'});await login();
await wait("!!document.querySelector('#field-edit-juzgado')");
await capture('caso-1440');
for(const width of [768,390]){await send('Emulation.setDeviceMetricsOverride',{width,height:1000,deviceScaleFactor:1,mobile:width<600});await capture('caso-'+width);assert(!reports.at(-1).geometry.overflow,'Case overflow');}
await send('Emulation.setDeviceMetricsOverride',{width:1440,height:1100,deviceScaleFactor:1,mobile:false});
await fill('#field-edit-juzgado','Juzgado actualizado');
await click('Cancelar');await wait("!!document.querySelector('dialog[open]')");await capture('descarte-caso');
await evaluate("document.querySelector('dialog[open] button').click()");
assert(await evaluate("document.querySelector('#field-edit-juzgado').value==='Juzgado actualizado'"),'Cancel lost edits');
await click('Guardar cambios');await wait("document.querySelector('h1')?.textContent.includes('Expediente judicial')");
assert(writes.length===1,'Case duplicate PUT');assert(writes[0].data.version===4,'Original case version lost');assert(writes[0].data.sucursalId===1&&writes[0].data.grupoId===null,'Relationships changed');
await capture('caso-guardado');
await evaluate("document.querySelector('.open').click()");await wait("document.querySelector('h1')?.textContent.includes('Ficha individual')");
await click('Editar demandado');await wait("!!document.querySelector('#field-edit-nombre')");
assert(await evaluate("document.querySelector('#field-edit-capital').disabled"),'Bases not locked');
await capture('demandado-1440');
await fill('#field-edit-nombre','Nombre corregido');
await click('Guardar cambios');await wait("document.querySelector('h1')?.textContent.includes('Ficha individual')");
assert(writes.length===2&&writes[1].data.capital===100,'Name changed capital');assert(!('saldoSistema'in writes[1].data)&&!('costasProcesales'in writes[1].data)&&!('totalCobrar'in writes[1].data),'Derived sent');
assert(person.saldoSistema===null&&person.costasProcesales===33,'Historical values changed');
await capture('nombre-guardado-historico');
await click('Editar demandado');await wait("!!document.querySelector('#field-edit-nombre')");
await evaluate("document.querySelector('#edit-financial').click()");await fill('#field-edit-capital','200.05');
await click('Guardar cambios');await wait("!!document.querySelector('dialog[open]')");await capture('confirmacion-financiera');
assert(writes.length===2,'PUT before confirmation');
await evaluate("document.querySelector('dialog[open] button:last-child').click()");
await wait("document.querySelector('h1')?.textContent.includes('Ficha individual')");assert(writes.length===3,'Financial duplicate PUT');
await capture('finanzas-guardadas');
await click('Editar demandado');await wait("!!document.querySelector('#field-edit-nombre')");
mode='409';await fill('#field-edit-nombre','Borrador local');await click('Guardar cambios');await wait("document.body.innerText.includes('conflicto de versión o de integridad')");await capture('conflicto-409');
person={...person,nombre:'Cambio de otro usuario',version:person.version+1};mode='ok';
await click('Consultar datos actuales del servidor');await wait("!!document.querySelector('.current')");
assert(await evaluate("document.querySelector('#field-edit-nombre').value==='Borrador local'"),'Server query overwrote draft');
await capture('consulta-sin-reemplazo');
await click('Descartar cambios y cargar estos datos');await wait("!!document.querySelector('dialog[open]')");await capture('confirmacion-carga');
await evaluate("document.querySelector('dialog[open] button:last-child').click()");
await wait("document.querySelector('#field-edit-nombre')?.value==='Cambio de otro usuario'");
mode='offline';await fill('#field-edit-nombre','Borrador incierto');await click('Guardar cambios');
await wait("document.body.innerText.includes('No se pudo confirmar el resultado')");await capture('conexion-incierta');
const count=writes.length;await click('Guardar cambios');assert(writes.length===count,'Uncertain PUT retried');
mode='ok';await click('Consultar datos actuales del servidor');await wait("!!document.querySelector('.current')");
await click('Descartar cambios y cargar estos datos');await evaluate("document.querySelector('dialog[open] button:last-child').click()");
await wait("document.querySelector('#field-edit-nombre')?.value==='Cambio de otro usuario'");
for(const width of [768,390]){await send('Emulation.setDeviceMetricsOverride',{width,height:1000,deviceScaleFactor:1,mobile:width<600});await capture('demandado-'+width);assert(!reports.at(-1).geometry.overflow,'Person overflow');}
await send('Input.dispatchKeyEvent',{type:'keyDown',key:'Tab',code:'Tab',windowsVirtualKeyCode:9});
await send('Input.dispatchKeyEvent',{type:'keyUp',key:'Tab',code:'Tab',windowsVirtualKeyCode:9});
await evaluate("document.querySelector('#field-edit-nombre').focus()");
assert(await evaluate("getComputedStyle(document.activeElement).outlineStyle==='solid'"),'No keyboard focus');await capture('foco-movil');
await send('Page.reload');await login();await wait("!!document.querySelector('#field-edit-nombre')");await capture('recarga');
assert(await evaluate("location.pathname==='/casos/registrados/80/demandados/90/editar'"),'Reload wrong route');
await click('Cancelar');await wait("document.querySelector('h1')?.textContent.includes('Ficha individual')");
person={...person,capital:null};
await click('Editar demandado');await wait("!!document.querySelector('fieldset[disabled]')");
await capture('base-desconocida');
const before=writes.length;await click('Guardar cambios');assert(writes.length===before,'Unknown base PUT');
const result={simulated:true,reports,requests,writes,modalAudit:'Open native dialogs audited in isolation; document audited when closed.'};
fs.writeFileSync(out+'/review.json',JSON.stringify(result,null,2));
console.log(JSON.stringify({screens:reports.length,puts:writes.length,violations:reports.filter(r=>r.axe.violations.length).map(r=>({name:r.name,items:r.axe.violations})),incomplete:reports.filter(r=>r.axe.incomplete.length).map(r=>({name:r.name,items:r.axe.incomplete})),overflow:reports.filter(r=>r.geometry.overflow).map(r=>r.name)}));ws.close();
}
run().catch(e=>{console.error(e);process.exit(1);});
