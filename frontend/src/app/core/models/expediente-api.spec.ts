import { expectTypeOf } from 'vitest';
import { CasoDto, DemandadoDto, GrupoDto } from './expediente-api';

describe('Contratos de respuesta de expedientes', () => {
  it('conserva versiones, fechas ISO y ausencia de sucursal en grupos', () => {
    expectTypeOf<CasoDto['version']>().toEqualTypeOf<number>();
    expectTypeOf<DemandadoDto['version']>().toEqualTypeOf<number>();
    expectTypeOf<GrupoDto['version']>().toEqualTypeOf<number>();
    expectTypeOf<CasoDto['fechaTrasladoJuridico']>().toEqualTypeOf<string | null>();
    expectTypeOf<Extract<keyof GrupoDto, 'sucursalId'>>().toEqualTypeOf<never>();
  });

  it('admite derivados financieros históricos desconocidos sin convertirlos a cero', () => {
    const historico: DemandadoDto = {
      id: 1, casoId: 1, nombre: 'Fixture', montoDemanda: null,
      capital: 10.01, gastosAdministrativos: 0, mora: 0, saldoSistema: null,
      gastosCobranza: 0, costasProcesales: null, edictos: 0,
      origenDatos: null, referenciaOrigen: null, version: 0, totalCobrar: null,
    };
    expect(historico.totalCobrar).toBeNull();
    expect(historico.saldoSistema).toBeNull();
    expect(historico.capital).toBe(10.01);
  });
});
