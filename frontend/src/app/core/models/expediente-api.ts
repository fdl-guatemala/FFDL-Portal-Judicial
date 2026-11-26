// Response contracts only. Creation/update payloads will be defined with their services.
// Dates retain their ISO representation; timestamps from this API have no zone.
export interface CasoDto {
  readonly id: number;
  sucursalId: number;
  correlativo: number;
  grupoId: number | null;
  noAsistenciaFinanciera: string | null;
  tipoGarantiaId: number | null;
  fechaTrasladoJuridico: string | null;
  juzgado: string | null;
  juzgadoId?: number | null;
  noProceso?: string | null;
  transaccion?: boolean | null;
  noExpediente: string | null;
  oficialId: number | null;
  tipoJuicioId: number | null;
  estadoId: number | null;
  fechaPresentacionDemanda: string | null;
  demandaPresentada: boolean;
  conLugar: boolean;
  oficiosEntregadosJuzgado: boolean;
  oficiosBancosPresentados: boolean;
  oficioSalarioPresentado: boolean;
  cancelado: boolean | null;
  desistido: boolean;
  archivado: boolean;
  readonly actualizadoEn: string | null;
  version: number;
  readonly totalACobrar?: ImporteJson | null;
  readonly ultimaGestion?: string | null;
}


// BigDecimal is serialized as a JSON number by the existing backend.
// Transport only: do not calculate money with floating-point arithmetic.
export type ImporteJson = number;

export interface DemandadoDto {
  readonly id: number;
  casoId: number;
  nombre: string;
  montoDemanda: ImporteJson | null;
  capital: ImporteJson;
  gastosAdministrativos: ImporteJson;
  mora: ImporteJson;
  readonly saldoSistema: ImporteJson | null;
  gastosCobranza: ImporteJson;
  costasProcesales: ImporteJson | null;
  edictos: ImporteJson;
  origenDatos: string | null;
  referenciaOrigen: string | null;
  version: number;
  readonly totalCobrar: ImporteJson | null;
}

export interface GrupoDto {
  readonly id: number;
  codigo: string;
  nombre: string | null;
  version: number;
  casoId: number | null;
}
