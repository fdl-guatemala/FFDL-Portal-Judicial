export const estadosPreparacion = {
  VIGENTE: 'Vigente',
  EXPIRADO: 'Vencido',
  SIN_PLAZO: 'Sin plazo',
  PURGADO: 'Purgado',
} as const;

export const conteosPreparacion = {
  totalFilas: 'Total de filas',
  filasVElegibles: 'V elegibles',
  filasVInvalidas: 'V inválidas',
  filasFExcluidas: 'F excluidas',
  filasFInvalidas: 'F inválidas',
  filasIndicadorInvalido: 'Indicador ausente o inválido',
} as const;

export type EstadoPreparacion = keyof typeof estadosPreparacion;
export type ConteoPreparacion = keyof typeof conteosPreparacion;

export interface AnalisisPreparacion {
  numero: number;
  versionLector: string;
  versionReglas: string;
  conteos: Record<ConteoPreparacion, number>;
}

export interface LotePreparacion {
  id: string;
  fuente: string;
  creadoEn: string;
  retenerHasta: string | null;
  estado: EstadoPreparacion;
  analisis?: AnalisisPreparacion;
}

export interface PaginaPreparacion {
  lotes: LotePreparacion[];
  page: number;
  size: number;
  total: number;
}

export const rutaLotes = '/legacy-financiero/lotes';
export const esUuid = (value: unknown): value is string =>
  typeof value === 'string' && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(value);
