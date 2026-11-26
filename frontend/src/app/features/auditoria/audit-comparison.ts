/** Compares recorded snapshots only: a missing key is never evidence of deletion. */
export type ChangeKind = 'Modificado' | 'Cambio de tipo' | 'Incorporado' | 'Retirado'
  | 'Sin cambios' | 'Información parcial';
export interface RecordedValue { present: boolean; text: string; type: string; }
export interface AuditChange {
  path: string;
  kind: ChangeKind;
  previous: RecordedValue;
  next: RecordedValue;
  green: boolean;
  removed: boolean;
}
export interface AuditComparison { rows: AuditChange[]; notice: string; limited: boolean; }
const MISSING = Symbol('not recorded');
const MAX_NODES = 4000;
const MAX_ROWS = 500;
const MAX_DEPTH = 20;
const MAX_TEXT = 200_000;

function type(value: unknown): string {
  if (value === MISSING) return 'ausente';
  if (value === null) return 'null';
  if (Array.isArray(value)) return 'lista';
  const types: Record<string, string> = {
    string: 'cadena', number: 'número', boolean: 'booleano', object: 'objeto',
  };
  return types[typeof value] ?? 'no compatible';
}

function recorded(value: unknown): RecordedValue {
  return { present: value !== MISSING, type: type(value), text: value === MISSING
    ? 'No incluido en este registro' : value === null ? 'null'
    : typeof value === 'boolean' ? (value ? 'Sí' : 'No')
    : typeof value === 'object' ? JSON.stringify(value)
    : typeof value === 'string' ? JSON.stringify(value) : String(value) };
}

// Validate before comparison/serialization: bounded depth, text and traversal, no executable values.
function validate(value: unknown, depth: number, budget: { nodes: number; text: number }, parents: Set<object>) {
  if (++budget.nodes > MAX_NODES || depth > MAX_DEPTH) throw new Error('limit');
  if (typeof value === 'string') budget.text += value.length;
  else if (typeof value === 'number' && !Number.isFinite(value)) throw new Error('invalid');
  else if (value !== null && typeof value === 'object') {
    if (parents.has(value) || (!Array.isArray(value) && Object.getPrototypeOf(value) !== Object.prototype
      && Object.getPrototypeOf(value) !== null)) throw new Error('invalid');
    parents.add(value);
    const keys = Object.keys(value);
    if (keys.length > MAX_NODES) throw new Error('limit');
    for (const key of keys) {
      budget.text += key.length;
      validate((value as Record<string, unknown>)[key], depth + 1, budget, parents);
    }
    parents.delete(value);
  } else if (value !== null && !['string', 'number', 'boolean'].includes(typeof value)) throw new Error('invalid');
  if (budget.text > MAX_TEXT) throw new Error('limit');
}

export function compareAudit(previous: unknown, next: unknown, action: string): AuditComparison {
  const rows: AuditChange[] = [];
  const operation = action.trim().toUpperCase();
  const deletionEvent = ['ELIMINAR', 'DELETE'].includes(operation);
  const creation = ['CREAR', 'CREATE'].includes(operation) && previous == null && next != null;
  const deletion = deletionEvent && previous != null && next == null;
  const baseNotice = 'Se comparan únicamente los valores registrados, que pueden ser parciales. '
    + 'Las listas se comparan por posición; un cambio de orden no demuestra un cambio de identidad.';
  if (previous == null && next == null) return { rows, limited: false,
    notice: 'No hay valores suficientes para determinar diferencias. Consulte la información original.' };
  // HTTP currently returns objects/null. Do not guess how to decode malformed or serialized snapshots.
  if (typeof previous === 'string' || typeof next === 'string') return { rows, limited: false,
    notice: 'Se recibió texto en lugar de un objeto JSON. No se puede determinar una comparación confiable; consulte el contenido original.' };
  try {
    const budget = { nodes: 0, text: 0 };
    validate(previous, 0, budget, new Set());
    validate(next, 0, budget, new Set());
    function walk(a: unknown, b: unknown, path: string, depth: number) {
      if (rows.length >= MAX_ROWS || depth > MAX_DEPTH) throw new Error('limit');
      const aObject = a !== null && typeof a === 'object';
      const bObject = b !== null && typeof b === 'object';
      const descend = (aObject && bObject && Array.isArray(a) === Array.isArray(b))
        || (a === MISSING && bObject) || (b === MISSING && aObject);
      if (descend) {
        const keys = new Set([...Object.keys(aObject ? a : {}), ...Object.keys(bObject ? b : {})]);
        if (keys.size) {
          const list = Array.isArray(a) || Array.isArray(b);
          for (const key of keys) {
            const fieldPath = list ? `${path}[${key}]` : `${path}[${JSON.stringify(key)}]`;
            walk(aObject && Object.hasOwn(a, key) ? (a as Record<string, unknown>)[key] : MISSING,
              bObject && Object.hasOwn(b, key) ? (b as Record<string, unknown>)[key] : MISSING,
              fieldPath, depth + 1);
          }
          return;
        }
      }
      const missing = a === MISSING || b === MISSING;
      const equal = !missing && (Object.is(a, b)
        || (aObject && bObject && type(a) === type(b) && Object.keys(a).length === 0 && Object.keys(b).length === 0));
      const kind: ChangeKind = equal ? 'Sin cambios'
        : creation && a === MISSING ? 'Incorporado' : deletion && b === MISSING ? 'Retirado'
        : missing ? 'Información parcial' : type(a) !== type(b) ? 'Cambio de tipo' : 'Modificado';
      rows.push({ path, kind, previous: recorded(a), next: recorded(b),
        green: !deletionEvent && ['Incorporado', 'Modificado', 'Cambio de tipo'].includes(kind), removed: kind === 'Retirado' });
    }
    walk(creation || (!deletion && previous == null) ? MISSING : previous,
      deletion || (!creation && next == null) ? MISSING : next, '$', 0);
    return { rows, limited: false, notice: (creation ? 'Creación: datos incorporados. '
      : deletion ? 'Eliminación: valores anteriores retirados según el evento. ' : '') + baseNotice };
  } catch (error) {
    const limited = error instanceof Error && error.message === 'limit';
    return { rows: [], limited, notice: limited
      ? 'El registro supera los límites de comparación (4.000 valores, 500 campos, 20 niveles o 200.000 caracteres). Consulte el contenido original.'
      : 'El contenido no es JSON válido o contiene tipos no compatibles. Consulte la información original.' };
  }
}
