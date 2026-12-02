import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { defer, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { LegacyFilters, LegacyPreviewPage, LegacyPreviewSummary } from '../models/legacy-preview';
import { AuthApi } from './auth-api';

@Service()
export class LegacyPreviewApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);
  private readonly endpoint = apiUrl(inject(API_BASE_URL), 'legacy/previews');

  analyze(file: File, destino?: { fuente: 'CARTERA'; sucursalId?: number }) {
    return defer(() => this.auth.csrf()).pipe(
      switchMap(() => {
        const body = new FormData();
        body.append('file', file);
        if (destino) {
          body.append('fuente', destino.fuente);
          if (destino.sucursalId) body.append('sucursalId', String(destino.sucursalId));
        }
        return this.http.post<LegacyPreviewSummary>(this.endpoint, body);
      }),
    );
  }

  summary(id: string) {
    return this.http.get<LegacyPreviewSummary>(this.lotUrl(id));
  }

  operations(id: string, page = 0, size = 50, filters: LegacyFilters = {}) {
    let params = new HttpParams().set('page', page).set('size', size);
    if (filters.validation) params = params.set('validation', filters.validation);
    if (filters.review) params = params.set('review', filters.review);
    if (filters.block) params = params.set('block', filters.block);
    return this.http.get<LegacyPreviewPage>(`${this.lotUrl(id)}/operations`, { params });
  }

  private lotUrl(id: string) {
    return `${this.endpoint}/${encodeURIComponent(id)}`;
  }
}
