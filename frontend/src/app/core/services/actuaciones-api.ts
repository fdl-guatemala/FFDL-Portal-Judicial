import { Service, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import {
  ActuacionActualizacion,
  ActuacionCreacion,
  ActuacionLectura,
  ActuacionVista,
  CasoReferencia,
  DemandadoReferencia,
} from '../models/actuaciones-api';
import { Pagina, Referencias } from '../models/pagina';

@Service()
export class ActuacionesApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  listar() {
    return this.http.get<ActuacionLectura[]>(apiUrl(this.base, 'actuaciones'));
  }
  pagina(params: Record<string, string | number>) {
    return this.http.get<Pagina<ActuacionVista>>(apiUrl(this.base, 'actuaciones/pagina'), { params });
  }
  referenciasExpedientes(params: Record<string, string | number>) {
    return this.http.get<Referencias<CasoReferencia>>(apiUrl(this.base, 'actuaciones/referencias/expedientes'), { params });
  }
  referenciasDemandados(params: Record<string, string | number>) {
    return this.http.get<Referencias<DemandadoReferencia>>(apiUrl(this.base, 'actuaciones/referencias/demandados'), { params });
  }
  obtener(id: number) {
    return this.http.get<ActuacionLectura>(apiUrl(this.base, 'actuaciones/' + id));
  }
  crear(payload: ActuacionCreacion) {
    return this.http.post<ActuacionLectura>(apiUrl(this.base, 'actuaciones'), {
      casoId: payload.casoId,
      fecha: payload.fecha,
      descripcion: payload.descripcion,
    });
  }
  actualizar(id: number, payload: ActuacionActualizacion) {
    return this.http.put<ActuacionLectura>(apiUrl(this.base, 'actuaciones/' + id), {
      casoId: payload.casoId,
      fecha: payload.fecha,
      descripcion: payload.descripcion,
      version: payload.version,
    });
  }
}
