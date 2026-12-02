import { CasoDto, DemandadoDto, GrupoDto } from './expediente-api';

export type CasoNuevo = Omit<
  CasoDto,
  'id' | 'grupoId' | 'actualizadoEn' | 'version' | 'correlativo' | 'totalACobrar' | 'ultimaGestion'
> & { correlativo?: number };
export interface GrupoNuevo {
  codigo: string;
  nombre: string | null;
}
export interface DemandadoRegistro {
  nombre: string;
  capital: number;
  gastosAdministrativos: number;
  mora: number;
  costasProcesales?: number | null;
  edictos: number;
  origenDatos: string | null;
  referenciaOrigen: string | null;
  procedenciaCartera?: string;
}
export interface CarteraSugerencia {
  procedenciaCartera: string;
  expiresAt: string;
  codOpera: string;
  nombre: string;
  capVencid: string;
  gaEnmora: string;
  gaVencido: string;
  intMorato: string;
  importesSugeridos: {
    versionAsignacion: string;
    capital: string;
    gastosAdministrativos: string;
    mora: string;
  };
}
// Creation payload deliberately excludes existing IDs, versions and derived amounts.
export interface RegistroCompleto {
  caso: CasoNuevo;
  grupoId?: number;
  grupo?: GrupoNuevo | null;
  demandados: DemandadoRegistro[];
}
export interface RegistroRespuesta {
  caso: CasoDto;
  grupo: GrupoDto | null;
  demandados: DemandadoDto[];
}
