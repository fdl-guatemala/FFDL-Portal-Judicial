import assert from 'node:assert/strict';
import { X509Certificate, createHash } from 'node:crypto';
import { request } from 'node:https';

export async function connection(lab) {
  const { https: port, http } = await lab.ports();
  const ca = await lab.compose(['exec', '-T', 'caddy', 'cat', '/data/caddy/pki/authorities/local/root.crt']);
  const origin = `https://localhost:${port}`;
  const certificates = new Set();
  async function send(path, options = {}) {
    const { method = 'GET', headers = {}, body } = options;
    return new Promise((resolve, reject) => {
      const req = request({ hostname: '127.0.0.1', servername: 'localhost', port, path, ca,
        method, headers: { Host: `localhost:${port}`, ...headers }, timeout: 12000 }, (res) => {
        const peer = res.socket?.getPeerCertificate();
        if (res.socket?.authorized && peer?.raw) {
          const leaf = new X509Certificate(peer.raw);
          certificates.add(createHash('sha256').update(leaf.publicKey.export({ type: 'spki', format: 'der' })).digest('base64'));
        }
        const chunks = [];
        res.on('data', (chunk) => chunks.push(chunk));
        res.on('error', reject);
        res.on('end', () => {
          const content = Buffer.concat(chunks);
          resolve({ status: res.statusCode, headers: res.headers, content, json: () => JSON.parse(content) });
        });
      });
      req.on('timeout', () => req.destroy(new Error('Tiempo de espera HTTPS')));
      req.on('error', reject);
      req.end(body);
    });
  }
  return { origin, http, ca, send, certificates };
}

export function client(server) {
  const cookies = new Map();
  const send = async (path, { method = 'GET', status = 200, json, raw, headers = {}, csrf = true } = {}) => {
    const body = json === undefined ? raw : Buffer.from(JSON.stringify(json));
    if (body) headers = { 'Content-Type': 'application/json', ...headers, 'Content-Length': body.length };
    if (cookies.size) headers.Cookie = [...cookies.entries()].map(([name, value]) => name + '=' + value).join('; ');
    if (csrf && ['POST', 'PUT', 'DELETE'].includes(method) && cookies.has('__Host-XSRF-TOKEN')) {
      headers['X-XSRF-TOKEN'] = cookies.get('__Host-XSRF-TOKEN');
    }
    const response = await server.send(path, { method, headers, body });
    for (const line of response.headers['set-cookie'] ?? []) {
      const [pair] = line.split(';');
      const index = pair.indexOf('=');
      cookies.set(pair.slice(0, index), pair.slice(index + 1));
    }
    assert.ok([status].flat().includes(response.status),
      `${method} ${path}: ${response.status}, se esperaba ${status} (${response.content.toString('utf8').slice(0, 220)})`);
    return response;
  };
  send.reconnect = (next) => { server = next; };
  return send;
}

export async function login(request, account, password) {
  const csrf = await request('/api/auth/csrf', { status: 204 });
  assert.match(csrf.headers['set-cookie']?.[0] ?? '', /^__Host-XSRF-TOKEN=.+;[\s\S]*\bSecure\b/);
  const res = await request('/api/auth/login', { method: 'POST', json: { correo: account + '@d5.invalid', contrasena: password } });
  const session = res.headers['set-cookie']?.find((item) => item.startsWith('__Host-FFDL-SESSION='));
  assert.ok(session);
  for (const attribute of ['; Path=/', '; Secure', '; HttpOnly', '; SameSite=Lax']) assert.ok(session.includes(attribute));
  assert.equal(res.headers['cache-control'], 'no-store');
  return res.json();
}
