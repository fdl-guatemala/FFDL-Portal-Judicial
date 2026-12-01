import { CasoDto, DemandadoDto } from './expediente-api';
import { GrupoNuevo } from './registro-api';

// Local transport types for the existing PUT contracts; no backend contract changes.
export type CasoActualizacion = Omit<CasoDto, 'id' | 'actualizadoEn' | 'totalACobrar' | 'ultimaGestion'> & {
  grupo?: GrupoNuevo;
};
export type DemandadoActualizacion = Omit<
  DemandadoDto,
  'id' | 'montoDemanda' | 'saldoSistema' | 'gastosCobranza' | 'costasProcesales' | 'totalCobrar'
> & { costasProcesales?: number | null };
