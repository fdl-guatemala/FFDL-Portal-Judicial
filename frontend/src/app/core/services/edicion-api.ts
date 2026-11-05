import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { CasoDto, DemandadoDto } from '../models/expediente-api';
import { CasoActualizacion, DemandadoActualizacion } from '../models/edicion-api';

@Service()
export class EdicionApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  caso(id: number, payload: CasoActualizacion) {
    return this.http.put<CasoDto>(apiUrl(this.base, 'casos/' + id), payload);
  }
  demandado(id: number, payload: DemandadoActualizacion) {
    return this.http.put<DemandadoDto>(apiUrl(this.base, 'demandados/' + id), payload);
  }
}
