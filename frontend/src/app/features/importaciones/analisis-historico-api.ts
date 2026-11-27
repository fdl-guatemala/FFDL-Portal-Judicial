import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { Observable, map, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { AuthApi } from '../../core/services/auth-api';

export interface PosicionHistorica { sheet: number; row: number; column: number | null }
export interface ValorHistorico { origin: PosicionHistorica; type: string; original: string | null }
export interface ReferenciaHistorica {
  catalog: string;
  status: 'CONFIRMED' | 'PENDING' | 'UNKNOWN' | 'UNAPPROVED_PROPOSAL' | 'CONFLICT';
  source: ValorHistorico | null;
  reason: string;
  comparison: { status: 'NOT_CHECKED' | 'LITERAL' | 'MULTIPLE' | 'NO_MATCH' | 'PROPOSAL';
    exactMatch: boolean; candidateCount: number; candidates: string[] };
}
export interface FilaReferenciaHistorica { caseNumber: number; reference: ReferenciaHistorica }
export interface GrupoCatalogo {
  number: number;
  catalog: string;
  original: string;
  occurrences: number;
  eligible: number;
  comparisons: ReferenciaHistorica['comparison']['status'][];
}
export interface AparicionCatalogo {
  cellId: string;
  caseNumber: number;
  origin: PosicionHistorica | null;
  blockedReason: string | null;
}
export interface CandidatoCatalogo { id: number; name: string; catalog: string; fingerprint: string }
export interface DetalleGrupoCatalogo {
  group: GrupoCatalogo;
  cells: AparicionCatalogo[];
  candidates: CandidatoCatalogo[];
  selectableDestinationId: number | null;
  decisionRegistry?: boolean;
}
export type OperacionCorrespondencia = 'PROPOSE' | 'APPROVE' | 'REJECT' | 'REVOKE';
export type EstadoCorrespondencia = 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'REVOKED';
export interface RegistroCorrespondencia {
  id: string;
  version: number;
  state: EstadoCorrespondencia;
  destinationId: number;
  cellIds: string[];
  applicable: boolean;
  events: { state: EstadoCorrespondencia; actorId: number; at: string; reason: string }[];
}
export interface SolicitudCorrespondencia {
  requestId: string;
  operation: OperacionCorrespondencia;
  proposalId: string | null;
  version: number | null;
  destinationId: number;
  cellIds: string[];
  reason: string;
  confirmed: true;
}
export interface ExpedienteHistorico {
  number: number;
  origin: PosicionHistorica;
  status: 'VALID' | 'WARNINGS' | 'REVIEW_REQUIRED' | 'UNINTERPRETABLE';
  possibleDuplicate: boolean;
  correlativo: ValorHistorico | null;
  sucursal: ValorHistorico | null;
  expediente: ValorHistorico | null;
  proceso: ValorHistorico | null;
  asistenciaFinanciera: ValorHistorico | null;
  linkedSheets: number[];
  parties: string[];
  partySource: ValorHistorico | null;
  partyStatus: string;
  catalogs: ReferenciaHistorica[];
  linkedActions: number;
}
export interface ActuacionHistorica {
  number: number;
  origin: PosicionHistorica;
  caseNumber: number | null;
  date: string | null;
  description: string | null;
  dateSource: ValorHistorico | null;
  descriptionSource: ValorHistorico | null;
  status: 'ASSOCIATED' | 'PENDING' | 'OMITTED';
  reason: string;
}
export interface IncidenciaHistorica {
  origin: PosicionHistorica;
  severity: 'WARNING' | 'ERROR';
  code: string;
  category: 'STRUCTURE' | 'CASE' | 'IDENTITY' | 'PARTY' | 'ACTION' | 'CATALOG';
  caseNumber: number | null;
  actionNumber: number | null;
  description: string;
  reviewRequired: boolean;
}
export interface ResumenAnalisis {
  id: string;
  dryRun: boolean;
  generatedAt: string;
  expiresAt: string;
  fileName: string;
  sheets: number;
  cases: number;
  parties: number;
  casesWithUnresolvedParties: number;
  actions: number;
  linkedActions: number;
  pendingActions: number;
  omittedActions: number;
  issues: number;
  unresolvedCatalogs: number;
  catalogConflicts: number;
  possibleDuplicates: number;
  casesRequiringReview: number;
  catalogSnapshot: { source: 'JUDICIAL_CATALOGS'; queriedAt: string } | null;
}
export interface ActuacionPendiente {
  id: string;
  sha256: string | null;
  sheet: number | null;
  row: number | null;
  reason: string;
  caseId: number | null;
}
interface CeldaActuacionOriginal {
  type: string;
  text: string | null;
  cachedText: string | null;
  format: string | null;
}
export interface DetalleActuacionPendiente {
  pending: ActuacionPendiente;
  source: {
    sheetName: string | null;
    date: CeldaActuacionOriginal;
    description: CeldaActuacionOriginal;
    identityEvidence: { field: string; row: number; original: CeldaActuacionOriginal }[];
  };
}
export interface EventoActuacionPendiente {
  id: number;
  decision: string;
  reviewerId: number;
  at: string;
  reason: string | null;
  caseId: number | null;
  authorId: number | null;
  actionId: number | null;
}
export interface RevisionActuacionPendiente {
  proof: { id: string; caseId: number; correlativo: number; branch: string; authorId: number; author: string;
    associationDigest: string; authorDigest: string; fingerprint: string } | null;
  blocker: string | null;
  resolved: boolean;
  writeAllowed: boolean;
  events: EventoActuacionPendiente[];
}
export interface DecisionActuacionPendiente {
  requestId: string;
  decision: 'MIGRAR' | 'RECHAZAR';
  proofId: string | null;
  fingerprint: string | null;
  reason: string | null;
  confirmed: true;
}
interface Pagina<T> { items: T[]; page: number; size: number; total: number }
export type SeccionAnalisis = 'expedientes' | 'actuaciones' | 'incidencias' | 'referencias-catalogo' | 'correspondencias-agrupadas';
export type FiltrosAnalisis = { reviewOnly?: boolean; caseNumber?: number; severity?: string; status?: string; comparison?: string };
export type PaginaAnalisis =
  | { tipo: 'expedientes'; pagina: Pagina<ExpedienteHistorico> }
  | { tipo: 'actuaciones'; pagina: Pagina<ActuacionHistorica> }
  | { tipo: 'incidencias'; pagina: Pagina<IncidenciaHistorica> }
  | { tipo: 'referencias-catalogo'; pagina: Pagina<FilaReferenciaHistorica> }
  | { tipo: 'correspondencias-agrupadas'; pagina: Pagina<GrupoCatalogo> };

@Service()
export class AnalisisHistoricoApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);
  private readonly ruta = apiUrl(inject(API_BASE_URL), 'importaciones/excel-abogado/analisis');
  private readonly pendientes = this.ruta + '/migracion-laboratorio/actuaciones-pendientes';

  revisionPendientesDisponible() {
    return this.http.get<{ enabled: boolean }>(this.pendientes + '/revision');
  }

  listaPendientes(page: number) {
    return this.http.get<ActuacionPendiente[]>(this.pendientes, { params: { page } });
  }

  detallePendiente(id: string) {
    return this.http.get<DetalleActuacionPendiente>(this.pendientes + '/' + encodeURIComponent(id));
  }

  revisionPendiente(id: string, page: number) {
    return this.http.get<RevisionActuacionPendiente>(this.pendientes + '/' + encodeURIComponent(id) + '/revision', { params: { page } });
  }

  decidirPendiente(id: string, command: DecisionActuacionPendiente) {
    return this.auth.csrf().pipe(switchMap(() => this.http.post<EventoActuacionPendiente>(
      this.pendientes + '/' + encodeURIComponent(id) + '/revision', command)));
  }

  analizar(file: File) {
    const form = new FormData();
    form.append('file', file);
    return this.auth.csrf().pipe(switchMap(() => this.http.post<ResumenAnalisis>(this.ruta, form)));
  }

  resumen(id: string) {
    return this.http.get<ResumenAnalisis>(this.analisis(id));
  }

  detalleGrupo(id: string, number: number) {
    return this.http.get<DetalleGrupoCatalogo>(this.analisis(id) + '/correspondencias-agrupadas/' + number);
  }

  historialGrupo(id: string, number: number, page: number) {
    return this.http.get<RegistroCorrespondencia[]>(this.decisiones(id, number), { params: { page } });
  }

  registrarDecision(id: string, number: number, solicitud: SolicitudCorrespondencia) {
    return this.auth.csrf().pipe(switchMap(() =>
      this.http.post<Pick<RegistroCorrespondencia, 'id' | 'version' | 'state'>>(this.decisiones(id, number), solicitud)));
  }

  private decisiones(id: string, number: number) {
    return this.analisis(id) + '/correspondencias-agrupadas/' + number + '/decisiones';
  }

  pagina(id: string, tipo: SeccionAnalisis, page: number, size: number, filtros: FiltrosAnalisis): Observable<PaginaAnalisis> {
    const url = this.analisis(id) + '/' + tipo;
    const params = { page, size: Math.min(100, Math.max(1, size)), ...filtros };
    switch (tipo) {
      case 'expedientes':
        return this.http.get<Pagina<ExpedienteHistorico>>(url, { params }).pipe(map(pagina => ({ tipo, pagina })));
      case 'actuaciones':
        return this.http.get<Pagina<ActuacionHistorica>>(url, { params }).pipe(map(pagina => ({ tipo, pagina })));
      case 'incidencias':
        return this.http.get<Pagina<IncidenciaHistorica>>(url, { params }).pipe(map(pagina => ({ tipo, pagina })));
      case 'referencias-catalogo':
        return this.http.get<Pagina<FilaReferenciaHistorica>>(url, { params }).pipe(map(pagina => ({ tipo, pagina })));
      case 'correspondencias-agrupadas':
        return this.http.get<Pagina<GrupoCatalogo>>(url, { params }).pipe(map(pagina => ({ tipo, pagina })));
    }
  }

  private analisis(id: string) {
    return this.ruta + '/' + encodeURIComponent(id);
  }
}
