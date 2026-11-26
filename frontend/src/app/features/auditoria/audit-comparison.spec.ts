import { compareAudit } from './audit-comparison';

describe('Comparación estructural de registros históricos', () => {
  it('ignora el orden de propiedades, también en objetos anidados', () => {
    const result = compareAudit({ a: 1, b: { x: 2, y: 3 } }, { b: { y: 3, x: 2 }, a: 1 }, 'MODIFICAR');
    expect(result.rows).toHaveLength(3);
    expect(result.rows.every(row => row.kind === 'Sin cambios' && !row.green)).toBe(true);
  });
  it('identifica una modificación simple y su ruta', () => {
    const [row] = compareAudit({ nombre: 'Juan' }, { nombre: 'Juan Carlos' }, 'MODIFICAR').rows;
    expect(row.path).toBe('$["nombre"]');
    expect(row.kind).toBe('Modificado');
    expect(row.green).toBe(true);
  });
  it('identifica varios cambios sin resaltar valores iguales', () => {
    expect(compareAudit({ a: 1, b: 2, c: 3 }, { a: 2, b: 3, c: 3 }, 'MODIFICAR')
      .rows.map(row => row.green)).toEqual([true, true, false]);
  });
  it('distingue null de ausencia y nunca infiere una eliminación por una clave ausente', () => {
    const rows = compareAudit({ a: null, b: 2 }, { b: null, c: null }, 'MODIFICAR').rows;
    expect(rows[0].previous.text).toBe('null');
    expect(rows[0].next.text).toBe('No incluido en este registro');
    expect(rows[0].kind).toBe('Información parcial');
    expect(rows[1].kind).toBe('Cambio de tipo');
    expect(rows[2].previous.present).toBe(false);
    expect(rows.every(row => !row.removed)).toBe(true);
  });
  it('preserva cero, falso y cadena vacía', () => {
    const rows = compareAudit({ a: 0, b: false, c: '' }, { a: 0, b: false, c: '' }, 'MODIFICAR').rows;
    expect(rows.map(row => row.next.text)).toEqual(['0', 'No', '""']);
    expect(rows.every(row => row.kind === 'Sin cambios')).toBe(true);
    expect(compareAudit({ b: false }, { b: true }, 'MODIFICAR').rows[0].next.text).toBe('Sí');
  });
  it('conserva rutas anidadas sin confundir nombres con puntos o corchetes', () => {
    expect(compareAudit({ 'a.b': { '[x]': 1 } }, { 'a.b': { '[x]': 2 } }, 'MODIFICAR')
      .rows[0].path).toBe('$["a.b"]["[x]"]');
  });
  it('compara listas por posición sin atribuir identidades', () => {
    const result = compareAudit({ lista: ['a', 'b'] }, { lista: ['b', 'a', 'c'] }, 'MODIFICAR');
    expect(result.rows.map(row => row.path)).toEqual(['$["lista"][0]', '$["lista"][1]', '$["lista"][2]']);
    expect(result.rows.map(row => row.kind)).toEqual(['Modificado', 'Modificado', 'Información parcial']);
    expect(result.notice).toContain('no demuestra un cambio de identidad');
  });
  it('distingue tipos y no equipara cadenas con números', () => {
    expect(compareAudit({ a: 2, b: {} }, { a: '2', b: [] }, 'MODIFICAR')
      .rows.map(row => row.kind)).toEqual(['Cambio de tipo', 'Cambio de tipo']);
  });
  it('muestra creaciones sin inventar anteriores', () => {
    const result = compareAudit(null, { nombre: 'Nuevo', datos: { activo: true } }, 'CREAR');
    expect(result.notice).toContain('Creación');
    expect(result.rows.every(row => row.kind === 'Incorporado' && row.green && !row.previous.present)).toBe(true);
  });
  it('marca retirados solo en eliminación explícita sin nuevos datos', () => {
    const rows = compareAudit({ id: 1, nombre: 'Anterior' }, null, 'ELIMINAR').rows;
    expect(rows.every(row => row.kind === 'Retirado' && row.removed && !row.green && !row.next.present)).toBe(true);
    expect(compareAudit({ a: 1 }, {}, 'ELIMINAR').rows[0].kind).toBe('Información parcial');
    expect(compareAudit({ a: 1 }, { a: 2 }, 'ELIMINAR').rows[0].green).toBe(false);
  });
  it('no inventa modificaciones cuando solo hay un snapshot parcial', () => {
    expect(compareAudit(null, { a: 1 }, 'CAMBIO_CASO').rows[0].kind).toBe('Información parcial');
    expect(compareAudit({ a: 1 }, null, 'MODIFICAR').rows[0].removed).toBe(false);
    expect(compareAudit(null, null, 'OTRO').notice).toContain('No hay valores suficientes');
  });
  it('avisa ante JSON textual inválido o serializado inesperado sin ejecutarlo', () => {
    expect(compareAudit('{incompleto', { a: 1 }, 'MODIFICAR').rows).toEqual([]);
    expect(compareAudit('{"a":1}', { a: 1 }, 'MODIFICAR').notice).toContain('texto');
  });
  it('preserva precisión de importes recibidos sin redondeo, recálculo ni coerción', () => {
    const rows = compareAudit({ capital: '5000.000001', mora: 0.125 },
      { capital: '4500.000000001', mora: 0.126 }, 'MODIFICAR').rows;
    expect(rows[0].next.text).toBe('"4500.000000001"');
    expect(rows[1].next.text).toBe('0.126');
  });
  it('no modifica originales ni interpreta fechas o etiquetas de catálogos', () => {
    const previous = Object.freeze({ fecha: '2020-01-01T13:30:00', estadoId: 1 });
    const next = Object.freeze({ fecha: '2020-01-02T13:30:00', estadoId: 2 });
    const before = JSON.stringify([previous, next]);
    const result = compareAudit(previous, next, 'MODIFICAR');
    expect(JSON.stringify([previous, next])).toBe(before);
    expect(result.rows[0].next.text).toBe('"2020-01-02T13:30:00"');
    expect(result.rows[1].next.text).toBe('2');
  });
  it('mantiene objetos y listas vacíos como valores', () => {
    expect(compareAudit({ a: {}, b: [] }, { a: {}, b: [] }, 'MODIFICAR').rows
      .every(row => row.kind === 'Sin cambios')).toBe(true);
    expect(compareAudit({}, { a: {} }, 'MODIFICAR').rows[0].kind).toBe('Información parcial');
  });
  it('limita listas grandes, profundidad y texto sin presentar resultados parciales como completos', () => {
    expect(compareAudit([], Array.from({ length: 600 }, (_, i) => i), 'MODIFICAR').limited).toBe(true);
    expect(compareAudit({}, { largo: 'a'.repeat(200_001) }, 'MODIFICAR').rows).toEqual([]);
    let deep: unknown = 1;
    for (let i = 0; i < 25; i++) deep = { child: deep };
    expect(compareAudit({}, deep, 'MODIFICAR').limited).toBe(true);
    expect(compareAudit({}, Array(4001).fill(1), 'MODIFICAR').limited).toBe(true);
  });
  it('rechaza ciclos y tipos que no corresponden a JSON', () => {
    const cycle: Record<string, unknown> = {}; cycle['self'] = cycle;
    for (const next of [cycle, { a: undefined }, { a: NaN }, { a: 1n }, new Date()]) {
      expect(compareAudit({}, next, 'MODIFICAR').notice).toContain('no es JSON válido');
    }
  });
});
