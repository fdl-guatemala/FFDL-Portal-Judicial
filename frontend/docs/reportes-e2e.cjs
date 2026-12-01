// Ejecutado por ReportesNavegadorTests. El proxy solo conecta al puerto local de Spring de esa prueba.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { setTimeout: pause } = require('node:timers/promises');

const backend = Number(process.argv[2]);
assert.ok(Number.isInteger(backend) && backend > 1024 && backend < 65536);
const angular = path.resolve(process.env.REPORTES_ANGULAR ?? 'dist/frontend/browser');
assert.ok(fs.existsSync(path.join(angular, 'index.html')), 'Ejecute pnpm build antes de E2E');
const evidencia = path.resolve(process.env.REPORTES_EVIDENCIA ?? '.angular/reportes-e2e');
const temporal = fs.mkdtempSync(path.join(os.tmpdir(), 'ffdl-reportes-'));
const descargas = path.join(temporal, 'descargas');
fs.mkdirSync(descargas);
fs.mkdirSync(evidencia, { recursive: true });

const tipos = {
  '.html': 'text/html',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
  '.svg': 'image/svg+xml',
};
const servidor = http.createServer((req, res) => {
  const ruta = new URL(req.url, 'http://localhost').pathname;
  if (ruta.startsWith('/api/')) {
    const destino = http.request(
      { host: '127.0.0.1', port: backend, method: req.method, path: req.url, headers: req.headers },
      (respuesta) => {
        res.writeHead(respuesta.statusCode, respuesta.headers);
        respuesta.pipe(res);
      },
    );
    destino.on('error', () => {
      res.writeHead(502);
      res.end();
    });
    res.on('close', () => {
      if (!res.writableEnded) destino.destroy();
    });
    req.pipe(destino);
    return;
  }
  const archivo = path.resolve(angular, '.' + ruta);
  if (
    !archivo.toLowerCase().startsWith((angular + path.sep).toLowerCase()) &&
    archivo !== angular
  ) {
    res.writeHead(404);
    res.end();
    return;
  }
  const recurso =
    fs.existsSync(archivo) && fs.statSync(archivo).isFile()
      ? archivo
      : path.join(angular, 'index.html');
  res.setHeader('Content-Type', tipos[path.extname(recurso)] ?? 'application/octet-stream');
  fs.createReadStream(recurso).pipe(res);
});

async function hasta(operacion, accion) {
  for (let intento = 0; intento < 120; intento++) {
    const resultado = await operacion();
    if (resultado) return resultado;
    await pause(100);
  }
  throw Error('Tiempo de espera: ' + accion);
}

async function conectar(puerto) {
  const target = await hasta(async () => {
    try {
      return await (
        await fetch('http://127.0.0.1:' + puerto + '/json/new?about:blank', { method: 'PUT' })
      ).json();
    } catch {
      return false;
    }
  }, 'Chrome CDP');
  const socket = new WebSocket(target.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => {
    socket.onopen = resolve;
    socket.onerror = reject;
  });
  let secuencia = 0;
  const pendientes = new Map();
  const errores = [];
  socket.onmessage = ({ data }) => {
    const mensaje = JSON.parse(data);
    if (mensaje.method === 'Runtime.exceptionThrown')
      errores.push(mensaje.params.exceptionDetails.text);
    const pendiente = pendientes.get(mensaje.id);
    if (!pendiente) return;
    pendientes.delete(mensaje.id);
    mensaje.error
      ? pendiente.reject(Error(mensaje.error.message))
      : pendiente.resolve(mensaje.result);
  };
  const enviar = (method, params = {}) =>
    new Promise((resolve, reject) => {
      const id = ++secuencia;
      pendientes.set(id, { resolve, reject });
      socket.send(JSON.stringify({ id, method, params }));
    });
  const evaluar = async (expression) => {
    const resultado = await enviar('Runtime.evaluate', {
      expression,
      returnByValue: true,
      awaitPromise: true,
    });
    if (resultado.exceptionDetails)
      throw Error(resultado.exceptionDetails.exception?.description ?? expression);
    return resultado.result?.value;
  };
  await enviar('Page.enable');
  await enviar('Runtime.enable');
  return {
    socket,
    enviar,
    evaluar,
    errores,
    esperar: (expresion) => hasta(() => evaluar(expresion), expresion),
  };
}

async function run() {
  await new Promise((resolve) => servidor.listen(0, '127.0.0.1', resolve));
  const origen = 'http://localhost:' + servidor.address().port;
  const chrome = spawn(
    process.env.CHROME_PATH ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe',
    [
      '--headless=new',
      '--disable-gpu',
      '--no-first-run',
      '--remote-debugging-port=0',
      '--user-data-dir=' + temporal,
      'about:blank',
    ],
    { stdio: 'ignore', windowsHide: true },
  );
  let tab, segunda;
  try {
    const activo = path.join(temporal, 'DevToolsActivePort');
    const puerto = await hasta(
      () => {
        try {
          return Number(fs.readFileSync(activo, 'utf8').split('\n')[0]);
        } catch (error) {
          if (error.code === 'ENOENT' || error.code === 'EBUSY') return 0;
          throw error;
        }
      },
      'puerto de depuración',
    );
    tab = await conectar(puerto);
    const { enviar, evaluar, esperar } = tab;
    const navegar = (ruta) => enviar('Page.navigate', { url: origen + ruta });
    const viewport = (ancho, alto = 930) =>
      enviar('Emulation.setDeviceMetricsOverride', {
        width: ancho,
        height: alto,
        deviceScaleFactor: 1,
        mobile: ancho === 390,
      });
    const tecla = async (key, code, windowsVirtualKeyCode) => {
      const tecla = { key, code, windowsVirtualKeyCode };
      await enviar('Input.dispatchKeyEvent', {
        type: 'keyDown',
        ...tecla,
        text: key === 'Enter' ? '\r' : undefined,
      });
      await enviar('Input.dispatchKeyEvent', { type: 'keyUp', ...tecla });
    };
    const captura = async (nombre, selector, completa = false) => {
      await evaluar(
        selector
          ? 'document.querySelector(' +
              JSON.stringify(selector) +
              ').scrollIntoView({block:"center"})'
          : 'window.scrollTo(0,0)',
      );
      await evaluar('document.fonts.ready.then(() => true)');
      await pause(200);
      let ventana;
      if (completa) {
        const { cssContentSize, cssLayoutViewport } = await enviar('Page.getLayoutMetrics');
        ventana = cssLayoutViewport;
        // Chrome puede omitir el texto de las capas sticky fuera del viewport al capturarlas.
        await viewport(ventana.clientWidth, Math.ceil(cssContentSize.height));
        await pause(200);
        const altura = await evaluar('document.documentElement.scrollHeight');
        if (altura > cssContentSize.height) {
          await viewport(ventana.clientWidth, altura);
          await pause(150);
        }
      }
      try {
        const { data } = await enviar('Page.captureScreenshot', { format: 'png' });
        fs.writeFileSync(path.join(evidencia, nombre + '.png'), Buffer.from(data, 'base64'));
      } finally {
        if (ventana) await viewport(ventana.clientWidth, ventana.clientHeight);
      }
    };
    const ordenColumnas = () =>
      evaluar(
        "[...document.querySelectorAll('.orden-columnas li')].map(fila => fila.dataset.columna)",
      );
    const axe = async (estado) => {
      const defectos = await evaluar(
        "axe.run('#contenido', {runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21a','wcag21aa']}}).then(x => x.violations.map(v => ({id:v.id, nodos: v.nodes.map(n => n.target)})))",
      );
      assert.deepEqual(defectos, [], 'axe: ' + estado);
    };
    const boton = (texto, pagina = tab) =>
      pagina.evaluar(
        `[...document.querySelectorAll('button')].find(b => b.textContent.trim() === ${JSON.stringify(texto)}).click()`,
      );
    const cambiar = (selector, valor, evento = 'input', pagina = tab) =>
      pagina.evaluar(
        `(() => { const e=document.querySelector(${JSON.stringify(selector)}); e.value=${JSON.stringify(valor)};
        e.dispatchEvent(new Event(${JSON.stringify(evento)}, {bubbles:true})); })()`,
      );
    const iniciar = async (rol) => {
      await navegar('/reportes');
      await esperar(
        "location.pathname === '/login' && !!document.querySelector('form button[type=submit]:enabled')",
      );
      await cambiar('input[type=email]', 'r4-' + rol + '@example.test');
      await cambiar('input[type=password]', 'Reportes-sinteticos-123!');
      await evaluar("document.querySelector('form button[type=submit]').click()");
      await esperar(
        "location.pathname === '/reportes' && !!document.querySelector('.entidades input')",
      );
    };
    await enviar('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: descargas });
    await viewport(1440);
    await iniciar(0);
    await evaluar('document.querySelector(\'a[href="/dashboard"]\').click()');
    await esperar("location.pathname === '/dashboard'");
    await evaluar('document.querySelector(\'nav a[href="/reportes"]\').click()');
    await esperar(
      "location.pathname === '/reportes' && !!document.querySelector('.entidades input')",
    );
    assert.equal(await evaluar("!!document.querySelector('.descarga')"), false);
    await captura('01-inicial');
    await evaluar("document.querySelector('.entidades input').focus()");
    await tecla(' ', 'Space', 32);
    await esperar(
      "document.querySelector('#titulo-configuracion')?.textContent.includes('Expedientes')",
    );
    await evaluar("document.querySelectorAll('.entidades input')[1].click()");
    await esperar(
      "document.querySelector('#titulo-configuracion')?.textContent.includes('Demandados')",
    );
    await captura('02-multiples-hojas');
    assert.equal(await evaluar("document.querySelector('.limites').open"), false);
    await cambiar('input[type=search]', 'codigo');
    assert.equal(await evaluar("document.querySelectorAll('.disponibles input').length"), 1);
    await cambiar('input[type=search]', 'sin coincidencia');
    assert.equal(
      await evaluar(
        "document.querySelector('.disponibles [role=status]').textContent.includes('No hay columnas')",
      ),
      true,
    );
    await cambiar('input[type=search]', '');
    await captura('03-columnas', 'app-columnas-reporte');
    await boton('Quitar todas');
    assert.deepEqual(await ordenColumnas(), []);
    assert.equal(await evaluar("document.querySelector('.descarga button').disabled"), true);
    await boton('Seleccionar todas');
    assert.equal(
      (await ordenColumnas()).length,
      await evaluar("document.querySelectorAll('.disponibles input').length"),
    );
    const cantidadDemandados = (await ordenColumnas()).length;
    for (let i = 3; i < cantidadDemandados; i++)
      await evaluar("document.querySelectorAll('.disponibles input')[" + i + '].click()');
    await boton('Añadir filtro');
    await cambiar('.filtro input', 'R4-A');
    await boton('Añadir criterio');
    await cambiar('.orden label:nth-child(2) select', 'desc', 'change');
    await captura('04-filtros', '.filtro');
    await boton('Consultar vista previa');
    await esperar("document.querySelector('tbody')?.textContent.includes('Persona sintética')");
    await captura('05-vista-previa', '.vista');
    await boton('Expedientes');
    assert.equal(await evaluar("document.querySelectorAll('.filtro').length"), 0);
    const inicial = await ordenColumnas();
    assert.equal(inicial.length, 3);
    assert.equal(inicial[1], 'correlativo');
    await evaluar("document.querySelector('.orden-columnas li button').focus()");
    await tecla('Tab', 'Tab', 9);
    assert.equal(
      await evaluar("document.activeElement.getAttribute('aria-label')"),
      'Bajar columna Código de sucursal',
    );
    await tecla('Enter', 'Enter', 13);
    await esperar("document.querySelector('.orden-columnas li').dataset.columna === 'correlativo'");
    await esperar(
      "document.activeElement.getAttribute('aria-label') === 'Bajar columna Código de sucursal'",
    );
    const puntoOrigen = await evaluar(
      "(() => { const asa = document.querySelector('.orden-columnas .asa'); asa.scrollIntoView({block:'center',behavior:'instant'}); const r = asa.getBoundingClientRect(); return {x:Math.round(r.x+r.width/2),y:Math.round(r.y+r.height/2)}; })()",
    );
    await enviar('Input.dispatchMouseEvent', {
      type: 'mousePressed',
      ...puntoOrigen,
      button: 'left',
      buttons: 1,
      clickCount: 1,
    });
    await esperar("document.querySelector('.orden-columnas li.destino')?.dataset.columna === 'correlativo'");
    await enviar('Input.dispatchMouseEvent', {
      type: 'mouseMoved',
      x: puntoOrigen.x,
      y: puntoOrigen.y + 2,
      button: 'left',
      buttons: 1,
    });
    const columnaDestino = JSON.stringify(inicial[2]);
    let intento = 0;
    const puntoDestino = await hasta(async () => {
      const punto = await evaluar(`(() => {
        const fila = [...document.querySelectorAll('.orden-columnas li')].find(li => li.dataset.columna === ${columnaDestino});
        fila.scrollIntoView({block:'nearest',behavior:'instant'});
        const r = fila.getBoundingClientRect();
        const x = Math.round(r.x + r.width / 2) + ${intento++ % 2};
        const y = Math.round(r.y + r.height / 2);
        return document.elementFromPoint(x,y)?.closest('li[data-columna]') === fila ? {x,y} : null;
      })()`);
      if (!punto) return null;
      await enviar('Input.dispatchMouseEvent', { type: 'mouseMoved', ...punto, button: 'left', buttons: 1 });
      return (await evaluar(`document.querySelector('.orden-columnas li.destino')?.dataset.columna === ${columnaDestino}`))
        ? punto : null;
    }, 'destino visible del arrastre de columnas');
    await enviar('Input.dispatchMouseEvent', {
      type: 'mouseReleased',
      ...puntoDestino,
      button: 'left',
      clickCount: 1,
    });
    await esperar(
      "document.querySelector('.orden-columnas li:last-child').dataset.columna === 'correlativo'",
    );
    assert.deepEqual(await ordenColumnas(), [inicial[0], inicial[2], inicial[1]]);
    await boton('Añadir filtro');
    await cambiar('.filtro input', 'R4-A');
    await boton('Consultar vista previa');
    await esperar("document.querySelectorAll('tbody tr').length === 25");
    assert.equal(
      await evaluar("document.querySelector('thead th').textContent.trim()"),
      'Correlativo',
    );
    await evaluar(
      "[...document.querySelectorAll('app-pagination button')].find(b => b.textContent.includes('Siguiente')).click()",
    );
    await esperar(
      "document.querySelectorAll('tbody tr').length === 1 && document.querySelector('tbody').textContent.includes('R4-A-26')",
    );
    await cambiar('.filtro input', 'R4-B');
    await esperar("!document.querySelector('tbody')");
    await cambiar('.filtro input', 'R4-A');
    await evaluar('document.querySelector(\'[aria-label="Mover hoja Demandados antes"]\').click()');
    await cambiar('.descarga-form input', '../Cierre R4.xlsx');
    await boton('Descargar Excel');
    await esperar("document.querySelector('.descarga').textContent.includes('Archivo recibido')");
    const libro = path.join(descargas, 'Cierre R4.xlsx');
    await hasta(() => fs.existsSync(libro), 'archivo XLSX recibido por Chrome');
    assert.equal(fs.readFileSync(libro).subarray(0, 4).toString('hex'), '504b0304');
    fs.unlinkSync(libro);

    const axeRuta = path.resolve('.angular/axe.min.js');
    assert.ok(fs.existsSync(axeRuta), 'Se requiere axe-core en .angular/axe.min.js');
    await evaluar(fs.readFileSync(axeRuta, 'utf8'));
    await boton('Consultar vista previa');
    await esperar("document.querySelectorAll('tbody tr').length === 25");
    for (const ancho of [1440, 768, 390]) {
      await viewport(ancho);
      await pause(150);
      assert.equal(
        await evaluar('document.documentElement.scrollWidth <= innerWidth'),
        true,
        'desbordamiento a ' + ancho,
      );
      await axe('Reportes ' + ancho);
      await captura('reportes-' + ancho);
    }
    await viewport(1440);
    await esperar("document.querySelector('app-columnas-reporte details').open");
    await cambiar('input[type=search]', 'correlativo');
    await evaluar("document.querySelector('.disponibles input').click()");
    assert.equal(
      await evaluar("document.querySelector('.descarga').textContent.includes('Archivo recibido')"),
      false,
    );
    await cambiar('.filtro input', 'R4-B');
    await boton('Consultar vista previa');
    await esperar("document.querySelector('tbody')?.textContent.includes('R4-B-1')");
    assert.equal(await evaluar("!!document.querySelector('.tabla .fija')"), false);
    await cambiar('input[type=search]', '');
    await boton('Seleccionar todas');
    assert.ok((await ordenColumnas()).indexOf('correlativo') > 0);
    await boton('Consultar vista previa');
    await esperar("!!document.querySelector('.tabla .fija')");
    assert.equal(
      await evaluar("document.querySelectorAll('.tabla th').length"),
      (await ordenColumnas()).length,
    );
    assert.match(
      await evaluar("document.querySelector('.tabla tbody').textContent"),
      /\d{2}\/\d{2}\/\d{4} \d{2}:\d{2}/,
    );
    for (const ancho of [1440, 768, 390]) {
      await viewport(ancho, ancho === 390 ? 844 : 930);
      await esperar("!!document.querySelector('#ayuda-vista')");
      await esperar(
        'innerWidth === ' +
          ancho +
          " && document.querySelector('app-columnas-reporte details').open === " +
          (ancho === 1440),
      );
      assert.equal(await evaluar('document.documentElement.scrollWidth <= innerWidth'), true);
      await evaluar(
        "document.querySelector('.tabla').scrollLeft = 0; document.querySelector('.tabla').focus()",
      );
      await tecla('ArrowRight', 'ArrowRight', 39);
      await esperar("document.querySelector('.tabla').scrollLeft > 0");
      assert.equal(
        await evaluar(
          "(() => { const tabla = document.querySelector('.tabla'); const fijo = tabla.querySelector('th.fija'); return Math.abs(fijo.getBoundingClientRect().left - tabla.getBoundingClientRect().left) < 3; })()",
        ),
        true,
      );
      await axe('Vista ancha ' + ancho);
      if (ancho === 1440) {
        await evaluar(
          "const tablaAncha = document.querySelector('.tabla'); tablaAncha.scrollLeft = tablaAncha.scrollWidth",
        );
        await captura('06-tabla-desplazada', '.vista');
      }
      if (ancho === 390) {
        await evaluar(
          "document.querySelector('.tabla').scrollLeft = 0; document.activeElement.blur()",
        );
        await captura('07-movil', null, true);
        await captura('07b-vista-previa-movil', '.vista');
        await evaluar("document.querySelector('app-columnas-reporte details summary').focus()");
        await tecla('Enter', 'Enter', 13);
        await esperar("document.querySelector('app-columnas-reporte details').open");
        await axe('Selector móvil abierto');
      }
    }
    await viewport(1440);
    await evaluar('document.querySelector(\'a[href="/auditoria"]\').click()');
    await esperar('!!document.querySelector(\'a[href="/auditoria/exportaciones"]\')');
    await evaluar('document.querySelector(\'a[href="/auditoria/exportaciones"]\').click()');
    await esperar("document.querySelector('tbody')?.textContent.includes('Generado')");
    assert.equal(await evaluar("document.querySelector('tbody').textContent.includes('27')"), true);
    await captura('08-auditoria');
    for (const ancho of [1440, 768, 390]) {
      await viewport(ancho);
      await pause(150);
      assert.equal(await evaluar('document.documentElement.scrollWidth <= innerWidth'), true);
      await axe('Auditoría ' + ancho);
    }
    await viewport(1440);
    await evaluar('document.querySelector(\'a[href="/reportes"]\').click()');
    await esperar(
      "location.pathname === '/reportes' && !!document.querySelector('.entidades input')",
    );
    assert.equal(await evaluar("document.querySelectorAll('.entidades input:checked').length"), 0);
    await evaluar("document.querySelector('.entidades input').click()");

    segunda = await conectar(puerto);
    await segunda.enviar('Page.navigate', { url: origen + '/dashboard' });
    await segunda.esperar("!!document.querySelector('.change-role')");
    await segunda.evaluar("document.querySelector('.change-role').click()");
    await segunda.esperar("!!document.querySelector('#preview-role option')");
    const idAdmin = await segunda.evaluar(
      "[...document.querySelectorAll('#preview-role option')].find(o => o.textContent === 'Admin').value",
    );
    await cambiar('#preview-role', idAdmin, 'change', segunda);
    await boton('Aplicar vista', segunda);
    await segunda.esperar("!!document.querySelector('.preview-badge')");
    await esperar(
      "location.pathname === '/dashboard' && !document.querySelector('a[href=\"/reportes\"]')",
    );
    await navegar('/reportes');
    await esperar("location.pathname === '/acceso-denegado'");
    await boton('Volver a Admin');
    await esperar('!!document.querySelector(\'a[href="/reportes"]\')');
    segunda.socket.close();
    segunda = undefined;

    for (let rol = 1; rol <= 6; rol++) {
      await boton('Cerrar sesión');
      await esperar(
        "location.pathname === '/login' && !!document.querySelector('form button[type=submit]:enabled')",
      );
      await iniciar(rol);
      assert.equal(await evaluar('!!document.querySelector(\'a[href="/auditoria"]\')'), false);
      await evaluar("document.querySelector('.entidades input').click()");
      await boton('Añadir filtro');
      await cambiar('.filtro label:nth-child(2) select', 'contiene', 'change');
      await cambiar('.filtro input', 'R4-');
      await boton('Consultar vista previa');
      await esperar("!!document.querySelector('tbody')");
      const resumen = await evaluar("document.querySelector('app-pagination').textContent");
      assert.match(resumen, rol <= 3 ? /de 26/ : /de 27/);
    }
    assert.deepEqual(tab.errores, []);
    console.log(
      'R4.1 E2E: siete roles, búsqueda, selección, teclado, arrastre, tabla fija, paginación, XLSX, auditoría, contexto y axe 1440/768/390.',
    );
  } finally {
    tab?.socket.close();
    segunda?.socket.close();
    chrome.kill();
    servidor.closeAllConnections();
    await new Promise((resolve) => servidor.close(resolve));
  }
}

run().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
