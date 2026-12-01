export interface ActuacionLectura {
  readonly id: number;
  readonly casoId: number;
  readonly demandadoId: number | null;
  readonly fecha: string;
  readonly descripcion: string;
  readonly usuarioId: number | null;
  readonly version: number;
}

export interface ActuacionCreacion {
  casoId: number;
  fecha: string;
  descripcion: string;
}

export interface ActuacionActualizacion extends ActuacionCreacion {
  version: number;
}
import { CasoDto, DemandadoDto } from './expediente-api';


export type CasoReferencia = Pick<CasoDto, 'id' | 'sucursalId' | 'correlativo' | 'noExpediente'>;
export type DemandadoReferencia = Pick<DemandadoDto, 'id' | 'casoId' | 'nombre'>;
export interface ActuacionVista {
  actuacion: ActuacionLectura;
  caso: CasoReferencia;
  demandado: DemandadoReferencia | null;
}
