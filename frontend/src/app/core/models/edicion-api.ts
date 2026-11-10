import { CasoDto, DemandadoDto } from './expediente-api';

// Local transport types for the existing PUT contracts; no backend contract changes.
export type CasoActualizacion = Omit<CasoDto, 'id' | 'actualizadoEn'>;
export type DemandadoActualizacion = Omit<
  DemandadoDto,
  'id' | 'saldoSistema' | 'costasProcesales' | 'totalCobrar'
> & { costasProcesales?: number | null };
