// Verificacion del build Angular con API SINTETICA local. No conecta a PostgreSQL.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
const backend=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const root=path.resolve(backend,'../frontend/dist/frontend/browser');
const output=path.join(backend,'target/h2a9-browser');fs.mkdirSync(output,{recursive:true});
const profile=fs.mkdtempSync(path.join(output,'profile-'));
const caso={id:80,sucursalId:1,correlativo:7,grupoId:null,noAsistenciaFinanciera:null,tipoGarantiaId:null,fechaTrasladoJuridico:null,juzgado:null,juzgadoId:null,noProceso:null,noExpediente:'SINTETICO',oficialId:null,tipoJuicioId:null,estadoId:null,fechaPresentacionDemanda:'2020-11-19',demandaPresentada:true,conLugar:false,oficiosEntregadosJuzgado:false,oficiosBancosPresentados:false,oficioSalarioPresentado:false,cancelado:null,desistido:false,archivado:false,transaccion:null,actualizadoEn:null,version:4};
let writes=0;
const server=http.createServer((req,res)=>{
  const url=new URL(req.url,'http://127.0.0.1');
  if(url.pathname.startsWith('/api/')){
    if(req.method!=='GET'){writes++;res.writeHead(405);res.end();return;}
    let result=[];
    if(url.pathname==='/api/auth/me')result={expiresAt:new Date(Date.now()+3600000).toISOString(),persistente:false,usuario:{id:1,nombre:'Prueba sintetica',correo:'browser@example.test',rolId:1,rol:'Admin',sucursalId:null},vistaPrevia:{disponible:true,activa:false,rolId:null,rol:null,sucursalId:null,revision:'synthetic'}};
    else if(url.pathname==='/api/casos/80')result=caso;
    else if(url.pathname==='/api/sucursales')result=[{id:1,codigo:'TEST',nombre:'Sucursal sintetica'}];
    else if(url.pathname==='/api/estados')result=[{id:1,nombre:'En proceso',esFinal:false}];
    res.writeHead(200,{'Content-Type':'application/json'});res.end(JSON.stringify(result));return;
  }
  const requested=path.resolve(root,'.'+decodeURIComponent(url.pathname));
  if(!requested.startsWith(root+path.sep)){res.writeHead(403);res.end();return;}
  const file=fs.existsSync(requested)&&fs.statSync(requested).isFile()?requested:path.join(root,'index.html');
  const mime={'.js':'text/javascript','.css':'text/css','.html':'text/html','.svg':'image/svg+xml','.png':'image/png','.woff2':'font/woff2','.ico':'image/x-icon'}[path.extname(file)]??'application/octet-stream';
  res.writeHead(200,{'Content-Type':mime});fs.createReadStream(file).pipe(res);
});
await new Promise(r=>server.listen(0,'127.0.0.1',r));
const browser=spawn('C:/Program Files/Google/Chrome/Application/chrome.exe',['--headless=new','--no-first-run','--no-default-browser-check','--remote-debugging-port=0','--user-data-dir='+profile,'about:blank'],{windowsHide:true,stdio:'ignore'});
let ws;
const pause=ms=>new Promise(r=>setTimeout(r,ms));
try {
  const active=path.join(profile,'DevToolsActivePort');for(let i=0;!fs.existsSync(active)&&i<100;i++)await pause(100);
  const port=fs.readFileSync(active,'utf8').split('\n')[0];
  const target=await(await fetch('http://127.0.0.1:'+port+'/json/new?about:blank',{method:'PUT'})).json();
  ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
  let seq=0;const pending=new Map();
  ws.onmessage=event=>{const data=JSON.parse(event.data);if(data.id){const p=pending.get(data.id);pending.delete(data.id);data.error?p.reject(new Error(data.error.message)):p.resolve(data.result);}};
  const call=(method,params={})=>new Promise((resolve,reject)=>{const id=++seq;pending.set(id,{resolve,reject});ws.send(JSON.stringify({id,method,params}));});
  const evaluate=async expression=>(await call('Runtime.evaluate',{expression,returnByValue:true})).result.value;
  await call('Page.enable');await call('Network.enable');
  await call('Network.setBlockedURLs',{urls:['https://*','http://localhost:8080/*','http://127.0.0.1:5433/*']});
  await call('Emulation.setDeviceMetricsOverride',{width:1440,height:1000,deviceScaleFactor:1,mobile:false});
  await call('Page.navigate',{url:'http://127.0.0.1:'+server.address().port+'/casos/registrados/80/editar'});
  for(let i=0;!(await evaluate("!!document.querySelector('#edit-cancelado')"))&&i<100;i++)await pause(100);
  const before=await evaluate("JSON.stringify(['cancelado','transaccion'].map(k=>{const s=document.querySelector('#edit-'+k);return {key:k,text:s?.selectedOptions[0]?.text,labels:s?.labels.length,options:s?.options.length}}))");
  const marks=JSON.parse(before);if(marks.some(m=>m.text!=='Sin información'||m.labels!==1||m.options!==3))throw new Error('Controles ternarios incorrectos');
  await evaluate("document.querySelector('#edit-cancelado').focus()");
  for(const key of ['ArrowDown','ArrowUp']){const code=key==='ArrowDown'?40:38;await call('Input.dispatchKeyEvent',{type:'keyDown',key,code:key,windowsVirtualKeyCode:code});await call('Input.dispatchKeyEvent',{type:'keyUp',key,code:key,windowsVirtualKeyCode:code});}
  const selected=await evaluate("document.querySelector('#edit-cancelado').selectedOptions[0].text");if(selected!=='Sin información')throw new Error('Teclado no conserva NULL');
  const checks=[];
  for(const [width,height,mobile] of [[1440,1000,false],[390,844,true]]){
    await call('Emulation.setDeviceMetricsOverride',{width,height,deviceScaleFactor:1,mobile});await pause(150);
    const horizontalOverflow=await evaluate('document.documentElement.scrollWidth>window.innerWidth');
    if(horizontalOverflow)throw new Error('Desbordamiento horizontal en '+width);
    const image=await call('Page.captureScreenshot',{format:'png',captureBeyondViewport:true});fs.writeFileSync(path.join(output,'editor-'+width+'.png'),Buffer.from(image.data,'base64'));
    checks.push({width,horizontalOverflow,marks,keyboardNullPreserved:true});
  }
  if(writes!==0)throw new Error('La verificacion intento escribir');
  fs.writeFileSync(path.join(output,'verification.json'),JSON.stringify({syntheticApi:true,postgresqlAccess:false,writes,checks},null,2));
  console.log('BROWSER_NULL_CHECKS_PASSED=true;WIDTHS=1440,390;WRITES=0');
} finally {ws?.close();browser.kill();await new Promise(r=>server.close(r));}
