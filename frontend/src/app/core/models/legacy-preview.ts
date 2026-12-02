export const legacyColumns = [
  'cod_regist',
  'des_regist',
  'des_client',
  'cod_opera',
  'des_tipgar',
  'mon_aproba',
  'cap_vencid',
  'cap_mora',
  'int_mora',
  'mor_actual',
  'total_mora',
  'dmor_actua',
  'des_fondo',
  'monto_cuot',
  'diapag_cuo',
  'fch_ultpag',
  'en_ejecuc',
  'codcre_mig',
  'fch_evento',
  'det_evento',
] as const;

export const carteraColumns = [
  'cod_opera',
  'des_client',
  'cap_vencid',
  'ga_enmora',
  'ga_vencido',
  'int_morato',
] as const;

export type LegacyColumn = (typeof legacyColumns)[number];

export const validationLabels = { ELIGIBLE: 'Elegible', EXCLUDED: 'Excluido', INVALID: 'Inválido' };
export const reviewLabels = {
  PENDING_REVIEW: 'Pendiente de revisión',
  BLOCKED: 'Bloqueado',
  NOT_APPLICABLE: 'No aplica',
};
export const blockLabels = {
  INVALID_ROW: 'Fila inválida',
  AMBIGUOUS_OPERATION: 'Código de operación ambiguo',
  INCOMPLETE_INFORMATION: 'Información incompleta',
  MODALITY_UNKNOWN: 'Modalidad por confirmar',
  BRANCH_UNCONFIRMED: 'Sucursal sin confirmar',
};

export type LegacyValidation = keyof typeof validationLabels;
export type LegacyReview = keyof typeof reviewLabels;
export type LegacyBlock = keyof typeof blockLabels;
export type LegacyModality = 'UNKNOWN' | 'INDIVIDUAL' | 'GROUP';
export type LegacyPresence =
  'PRESENT' | 'EXPLICIT_ZERO' | 'EMPTY_CELL' | 'COLUMN_ABSENT' | 'ABSENT_MARKER' | 'INVALID';
export type LegacyReconciliationStatus = 'WITHIN_TOLERANCE' | 'OUTSIDE_TOLERANCE' | 'NOT_EVALUABLE';

export interface LegacyIssue {
  row: number;
  column: string;
  severity: 'WARNING' | 'ERROR';
  code: string;
}

export interface LegacyField {
  presence: LegacyPresence;
  original: string | null;
  value: string | null;
}

export interface LegacyOperation {
  previewId: string;
  rowNumber: number;
  fields: Record<LegacyColumn, LegacyField> & Record<string, LegacyField>;
  normalizedCodOpera: string | null;
  validation: LegacyValidation;
  review: LegacyReview;
  modality: LegacyModality;
  issues: LegacyIssue[];
  blockingReasons: LegacyBlock[];
  reconciliation: { status: LegacyReconciliationStatus; difference: string | null };
}

export interface LegacyPreviewSummary {
  fuente?: 'EXCEL' | 'CARTERA';
  sucursalId?: number | null;
  id: string;
  expiresAt: string;
  fileValid: boolean;
  totalRows: number;
  eligible: number;
  excluded: number;
  invalid: number;
  warnings: number;
  fileIssues: LegacyIssue[];
}

export interface LegacyPreviewPage {
  operations: LegacyOperation[];
  page: number;
  size: number;
  total: number;
}

export interface LegacyFilters {
  validation?: LegacyValidation;
  review?: LegacyReview;
  block?: LegacyBlock;
}
