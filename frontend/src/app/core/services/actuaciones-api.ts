import { Service, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import {
  ActuacionActualizacion,
  ActuacionCreacion,
  ActuacionLectura,
} from '../models/actuaciones-api';

@Service()
export class ActuacionesApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  listar() {
    return this.http.get<ActuacionLectura[]>(apiUrl(this.base, 'actuaciones'));
  }
  obtener(id: number) {
    return this.http.get<ActuacionLectura>(apiUrl(this.base, 'actuaciones/' + id));
  }
  crear(payload: ActuacionCreacion) {
    return this.http.post<ActuacionLectura>(apiUrl(this.base, 'actuaciones'), {
      casoId: payload.casoId,
      demandadoId: payload.demandadoId,
      fecha: payload.fecha,
      descripcion: payload.descripcion,
    });
  }
  actualizar(id: number, payload: ActuacionActualizacion) {
    return this.http.put<ActuacionLectura>(apiUrl(this.base, 'actuaciones/' + id), {
      casoId: payload.casoId,
      demandadoId: payload.demandadoId,
      fecha: payload.fecha,
      descripcion: payload.descripcion,
      version: payload.version,
    });
  }
}
