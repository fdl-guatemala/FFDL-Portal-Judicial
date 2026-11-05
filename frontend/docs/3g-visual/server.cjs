const http = require('node:http'), fs = require('node:fs'), path = require('node:path');
const root = path.resolve('frontend/dist/frontend/browser');
http.createServer((req, res) => {
  const url = new URL(req.url, 'http://127.0.0.1:4302');
  let file = path.resolve(root, '.' + decodeURIComponent(url.pathname));
  if (file !== root && !file.startsWith(root + path.sep)) { res.writeHead(400).end(); return; }
  if (!fs.existsSync(file) || !fs.statSync(file).isFile()) file = path.join(root, 'index.html');
  res.setHeader('Content-Type', ({ '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.png': 'image/png' })[path.extname(file)] || 'application/octet-stream');
  res.setHeader('Cache-Control', 'no-store'); fs.createReadStream(file).pipe(res);
}).listen(4302, '127.0.0.1', () => console.log('3G review: 4302'));
