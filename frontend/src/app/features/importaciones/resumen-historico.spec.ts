import { leerCausasHistoricas, leerResumenHistorico } from './resumen-historico';

describe('Resúmenes históricos locales', () => {
  const resumen = [
    'RULE=H2A.9-1', 'DRY_RUN=true', 'WRITES=0', 'RULE=H2A.9-1',
    'DATABASE_CAPTURED_AT=2026-10-01T12:00:00Z', 'READY=0', 'VALIDATED_PENDING_PERSISTENCE=8',
    'REVIEW_SOURCE=4', 'BLOCKED_TECHNICAL=1', 'linkedActions=7', 'pendingActions=3',
  ].join('\r\n');

  it('obtiene expedientes, pendientes y actuaciones del informe seleccionado', () => {
    expect(leerResumenHistorico(resumen)?.indicadores.map(({ cantidad }) => cantidad))
      .toEqual([8, 4, 1, 0, 7, 3]);
  });

  it('rechaza resúmenes contradictorios, incompletos o con escrituras', () => {
    expect(leerResumenHistorico(resumen + '\nREVIEW_SOURCE=9')).toBeNull();
    expect(leerResumenHistorico(resumen.replace('linkedActions=7', ''))).toBeNull();
    expect(leerResumenHistorico(resumen.replace('WRITES=0', 'WRITES=1'))).toBeNull();
  });

  it('distingue errores de catálogo y posibles duplicados sin exponer filas de origen', () => {
    const resultado = leerCausasHistoricas([
      'category,cause,distinct_cases,source_rows',
      'PERSISTENCE,juzgados:COUNTERPART_REQUIRED,3,4|5|6',
      'SOURCE,DUPLICATE_CASE,2,7|8',
    ].join('\n'));
    expect(resultado?.indicadores).toEqual([
      { etiqueta: 'Juzgados · correspondencia pendiente', cantidad: 3 },
      { etiqueta: 'Posibles duplicados · DUPLICATE_CASE', cantidad: 2 },
    ]);
  });
});
