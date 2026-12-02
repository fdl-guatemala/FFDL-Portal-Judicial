// Utilidades CDP compartidas para laboratorios locales con API sintética.
const { setTimeout: pause } = require('node:timers/promises');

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

module.exports = { hasta, conectar };
