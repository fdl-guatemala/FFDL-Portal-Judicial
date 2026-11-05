const http=require('http'),fs=require('fs'),path=require('path');
const root=path.resolve('frontend/dist/frontend/browser');
http.createServer((req,res)=>{
const url=new URL(req.url,'http://127.0.0.1:4301');
let target=path.resolve(root,'.'+decodeURIComponent(url.pathname));
if(!target.startsWith(root+path.sep)&&target!==root){res.writeHead(400).end();return;}
if(!fs.existsSync(target)||!fs.statSync(target).isFile())target=path.join(root,'index.html');
const types={'.html':'text/html','.js':'text/javascript','.css':'text/css','.woff2':'font/woff2','.png':'image/png','.svg':'image/svg+xml'};
res.setHeader('Content-Type',types[path.extname(target)]||'application/octet-stream');
res.setHeader('Cache-Control','no-store');fs.createReadStream(target).pipe(res);
}).listen(4301,'127.0.0.1',()=>console.log('Local review server 4301'));
