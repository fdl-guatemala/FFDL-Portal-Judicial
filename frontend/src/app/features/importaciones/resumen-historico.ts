const h2a9 = [
  ['VALIDATED_PENDING_PERSISTENCE', 'Validados, pendientes de persistencia'],
  ['REVIEW_SOURCE', 'Pendientes de revisión del origen'],
  ['BLOCKED_TECHNICAL', 'Bloqueos técnicos'],
  ['READY', 'Marcados como listos en el informe'],
  ['linkedActions', 'Actuaciones vinculadas en el análisis'],
  ['pendingActions', 'Actuaciones pendientes de asociación'],
] as const;

const h2a10 = [
  ['PROPOSALS', 'Propuestas de catálogo'],
  ['VARIANT_PAIRS', 'Pares de variantes para revisión'],
  ['APPROVALS_APPLIED', 'Aprobaciones aplicadas en el informe'],
] as const;

const claves = new Set<string>([
  'RULE', 'DRY_RUN', 'WRITES', 'DATABASE_CAPTURED_AT',
  ...h2a9.map(([clave]) => clave), ...h2a10.map(([clave]) => clave),
]);

export interface ResumenHistorico {
  etapa: 'H2A.9' | 'H2A.10' | 'Incidencias agrupadas';
  captura: string | null;
  indicadores: { etiqueta: string; cantidad: number }[];
}

const catalogos: Readonly<Record<string, string>> = {
  juzgados: 'Juzgados', oficiales: 'Oficiales',
  tipos_juicio: 'Tipos de juicio', tipos_garantia: 'Tipos de garantía',
};
const duplicados = new Set([
  'DUPLICATE_CASE', 'DUPLICATE_HISTORICAL_NUMBER', 'DUPLICATE_ORIGIN',
  'POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW',
]);

export function leerCausasHistoricas(texto: string): ResumenHistorico | null {
  const [cabecera, ...filas] = texto.trim().split(/\r?\n/);
  if (cabecera !== 'category,cause,distinct_cases,source_rows') return null;
  const indicadores: ResumenHistorico['indicadores'] = [];
  const vistos = new Set<string>();
  for (const fila of filas) {
    const match = /^(SOURCE|PERSISTENCE),([a-zA-Z0-9_:]+),(\d+),[\d|]*$/.exec(fila);
    if (!match) return null;
    const [, categoria, causa, cantidadTexto] = match;
    const clave = categoria + ':' + causa;
    const cantidad = Number(cantidadTexto);
    if (vistos.has(clave) || !Number.isSafeInteger(cantidad)) return null;
    vistos.add(clave);
    const [campo, motivo] = causa.split(':');
    if (Object.hasOwn(catalogos, campo) && motivo === 'COUNTERPART_REQUIRED')
      indicadores.push({ etiqueta: catalogos[campo] + ' · correspondencia pendiente', cantidad });
    else if (Object.hasOwn(catalogos, campo) && motivo === 'SOURCE_FORMULA_REQUIRES_VERIFICATION')
      indicadores.push({ etiqueta: catalogos[campo] + ' · fórmula pendiente de revisión', cantidad });
    else if (duplicados.has(causa))
      indicadores.push({ etiqueta: 'Posibles duplicados · ' + causa, cantidad });
  }
  return { etapa: 'Incidencias agrupadas', captura: null, indicadores };
}

export function leerResumenHistorico(texto: string): ResumenHistorico | null {
  const campos = new Map<string, string>();
  for (const linea of texto.split(/\r?\n/)) {
    const match = /^([A-Za-z_]+)=(.*)$/.exec(linea.trim());
    if (!match || !claves.has(match[1])) continue;
    const [, clave, valor] = match;
    const anterior = campos.get(clave);
    if (anterior !== undefined && anterior !== valor) return null;
    campos.set(clave, valor);
  }
  if (campos.get('DRY_RUN') !== 'true' || campos.get('WRITES') !== '0') return null;
  const regla = campos.get('RULE');
  if (regla !== 'H2A.9-1' && regla !== 'H2A.10-1') return null;
  const captura = campos.get('DATABASE_CAPTURED_AT') ?? '';
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?Z$/.test(captura) ||
      !Number.isFinite(Date.parse(captura))) return null;
  const etapa = regla === 'H2A.9-1' ? 'H2A.9' : 'H2A.10';
  const indicadores = [];
  for (const [clave, etiqueta] of etapa === 'H2A.9' ? h2a9 : h2a10) {
    const literal = campos.get(clave) ?? '';
    const cantidad = Number(literal);
    if (!/^\d+$/.test(literal) || !Number.isSafeInteger(cantidad)) return null;
    indicadores.push({ etiqueta, cantidad });
  }
  return { etapa, captura, indicadores };
}
