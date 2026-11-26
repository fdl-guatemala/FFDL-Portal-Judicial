import { HttpClient, HttpParams } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';

export interface AuditoriaDto {
  readonly id: number;
  readonly usuarioId: number;
  readonly accion: string;
  readonly tabla: string;
  readonly registroId: number;
  readonly valorAnterior: Record<string, unknown> | null;
  readonly valorNuevo: Record<string, unknown> | null;
  readonly fecha: string;
}

export interface AuditoriaFilters {
  tabla?: string;
  registroId?: number;
}

export interface ExportacionDto {
  id: number;
  actorId: number;
  rol: string;
  sucursalId: number | null;
  fecha: string;
  hojas: { entidad: string; filas: number | null }[];
  filas: number | null;
  bytes: number | null;
  resultado: 'GENERADO' | 'RECHAZADO' | 'ERROR';
}

@Service()
export class AuditoriaApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  listar(filters: AuditoriaFilters = {}) {
    let params = new HttpParams();
    if (filters.tabla) params = params.set('tabla', filters.tabla);
    if (filters.registroId !== undefined) params = params.set('registroId', filters.registroId);
    return this.http.get<AuditoriaDto[]>(apiUrl(this.base, 'auditoria'), { params });
  }

  obtener(id: number) {
    return this.http.get<AuditoriaDto>(apiUrl(this.base, `auditoria/${id}`));
  }

  exportaciones(limite: number, antesDe?: number) {
    let params = new HttpParams().set('limite', limite);
    if (antesDe !== undefined) params = params.set('antesDe', antesDe);
    return this.http.get<ExportacionDto[]>(apiUrl(this.base, 'auditoria/exportaciones'), { params, cache: 'no-store' });
  }
}
