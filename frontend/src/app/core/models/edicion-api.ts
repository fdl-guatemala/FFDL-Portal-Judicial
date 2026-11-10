import { CasoDto, DemandadoDto } from './expediente-api';
import { GrupoNuevo } from './registro-api';

// Local transport types for the existing PUT contracts; no backend contract changes.
export type CasoActualizacion = Omit<CasoDto, 'id' | 'actualizadoEn'> & {
  grupo?: GrupoNuevo;
};
export type DemandadoActualizacion = Omit<
  DemandadoDto,
  'id' | 'saldoSistema' | 'costasProcesales' | 'totalCobrar'
> & { costasProcesales?: number | null };
