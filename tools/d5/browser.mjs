import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtemp, readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { setTimeout as pause } from 'node:timers/promises';
import { DeploymentLab, password } from './lab.mjs';
import { connection } from './https.mjs';

const lab = await DeploymentLab.open(process.argv[2]);
const server = await connection(lab);
await server.send('/'); // Obtiene el SPKI solo después de validar CA y nombre por HTTPS.
assert.equal(server.certificates.size, 1);
const executable = process.env.D5_CHROME ?? (process.platform === 'win32'
  ? join(process.env.ProgramFiles, 'Google/Chrome/Application/chrome.exe') : 'chromium');
const profile = await mkdtemp(join(lab.root, 'chrome-d5-'));
const chrome = spawn(executable, ['--headless=new', '--no-first-run', '--disable-background-networking',
  '--disable-component-update', '--disable-sync', '--no-proxy-server',
  '--remote-debugging-address=127.0.0.1', '--remote-debugging-port=0',
  '--ignore-certificate-errors-spki-list=' + [...server.certificates][0],
  '--user-data-dir=' + profile, 'about:blank'], { stdio: 'ignore', windowsHide: true });
let launchError;
chrome.on('error', (error) => { launchError = error; });

async function until(action, label) {
  const deadline = Date.now() + 30000;
  while (Date.now() < deadline) {
    if (launchError) throw launchError;
    const result = await action();
    if (result) return result;
    await pause(120);
  }
  throw new Error('Tiempo de espera: ' + label);
}

let socket;
try {
  const port = await until(async () => {
    try { return (await readFile(join(profile, 'DevToolsActivePort'), 'utf8')).split('\n')[0].trim(); }
    catch (error) { if (error.code !== 'ENOENT') throw error; }
  }, 'Chrome CDP');
  assert.match(port, /^\d+$/);
  const newTab = await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: 'PUT' })).json();
  socket = new WebSocket(newTab.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => {
    socket.onopen = resolve;
    socket.onerror = reject;
  });
  const requests = new Map();
  const api = [];
  const errors = [];
  let sequence = 0;
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (message.method === 'Runtime.exceptionThrown') errors.push(message.params.exceptionDetails.text);
    if (message.method === 'Network.responseReceived') {
      const { url, status } = message.params.response;
      if (url.startsWith(server.origin + '/api/')) api.push({ path: new URL(url).pathname, status });
    }
    requests.get(message.id)?.(message);
  };
  async function cdp(method, params = {}) {
    const id = ++sequence;
    let timeout;
    try {
      const message = await new Promise((resolve, reject) => {
        requests.set(id, resolve);
        timeout = setTimeout(() => reject(new Error('Sin respuesta CDP: ' + method)), 5000);
        socket.send(JSON.stringify({ id, method, params }));
      });
      if (message.error) throw new Error(message.error.message);
      return message.result;
    } finally {
      clearTimeout(timeout);
      requests.delete(id);
    }
  }
  async function evaluate(expression) {
    const result = await cdp('Runtime.evaluate', { expression, returnByValue: true });
    if (result.exceptionDetails) throw new Error('Fallo en evaluación del navegador');
    return result.result.value;
  }
  const expectHttp = (path, status, start = 0) =>
    until(() => api.slice(start).some((request) => request.path.startsWith(path) && request.status === status),
      path + ' ' + status);
  await cdp('Network.enable');
  await cdp('Page.enable');
  await cdp('Runtime.enable');
  await cdp('Page.navigate', { url: server.origin + '/casos' });
  await expectHttp('/api/auth/me', 401);
  await until(() => evaluate("location.pathname === '/login' && !!document.querySelector('input[type=email]')"), 'redirigir sin sesión');
  await evaluate(`
    for (const [selector, value] of [
      ['input[type=email]', 'admin@d5.invalid'],
      ['input[type=password]', ${JSON.stringify(password)}]
    ]) {
      const input = document.querySelector(selector);
      input.value = value;
      input.dispatchEvent(new Event('input', { bubbles: true }));
    }
    document.querySelector('button[type=submit]').click();
  `);
  await expectHttp('/api/auth/login', 200);
  for (const [path, endpoint] of [['/casos', '/api/casos'], ['/reportes', '/api/reportes/catalogo'],
    ['/usuarios', '/api/usuarios'], ['/actuaciones', '/api/actuaciones']]) {
    const start = api.length;
    await cdp('Page.navigate', { url: server.origin + path });
    await expectHttp(endpoint, 200, start);
    await until(() => evaluate(`location.pathname === ${JSON.stringify(path)} && document.body.innerText.length > 100`), path);
  }
  const start = api.length;
  await cdp('Page.reload', { ignoreCache: true });
  await expectHttp('/api/auth/me', 200, start);
  await expectHttp('/api/actuaciones', 200, start);
  assert.deepEqual(errors, []);
  assert.deepEqual(api.filter(({ status }) => status >= 500), []);
  console.log('Navegador HTTPS: guard, login por formulario, expedientes, reportes, usuarios, actuaciones y recarga autenticada.');
} finally {
  socket?.close();
  chrome.kill();
}
