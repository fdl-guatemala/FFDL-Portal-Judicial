import { CasoDto, DemandadoDto, GrupoDto } from './expediente-api';

export type CasoNuevo = Omit<
  CasoDto,
  'id' | 'grupoId' | 'actualizadoEn' | 'version' | 'correlativo'
> & { correlativo?: number };
export interface GrupoNuevo {
  codigo: string;
  nombre: string | null;
}
export interface DemandadoRegistro {
  nombre: string;
  montoDemanda: number | null;
  capital: number;
  gastosAdministrativos: number;
  mora: number;
  gastosCobranza: number;
  costasProcesales?: number | null;
  edictos: number;
  origenDatos: string | null;
  referenciaOrigen: string | null;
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
