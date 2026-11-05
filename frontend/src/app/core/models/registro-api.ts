import { CasoDto, DemandadoDto, GrupoDto } from './expediente-api';

export type CasoNuevo = Omit<CasoDto, 'id' | 'grupoId' | 'actualizadoEn' | 'version'>;
export interface GrupoNuevo {
  codigo: string;
  nombre: string;
}
export interface DemandadoRegistro {
  nombre: string;
  montoDemanda: number | null;
  capital: number;
  gastosAdministrativos: number;
  mora: number;
  gastosCobranza: number;
  edictos: number;
  origenDatos: string | null;
  referenciaOrigen: string | null;
}
// Creation payload deliberately excludes existing IDs, versions and derived amounts.
export interface RegistroCompleto {
  caso: CasoNuevo;
  grupo: GrupoNuevo | null;
  demandados: DemandadoRegistro[];
}
export interface RegistroRespuesta {
  caso: CasoDto;
  grupo: GrupoDto | null;
  demandados: DemandadoDto[];
}
