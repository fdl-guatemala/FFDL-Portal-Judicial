import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';

export interface SucursalDto {
  readonly id: number;
  codigo: string;
  nombre: string;
}

export type SucursalPayload = Pick<SucursalDto, 'codigo' | 'nombre'>;

@Service()
export class SucursalApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  list() {
    return this.http.get<SucursalDto[]>(apiUrl(this.base, 'sucursales'));
  }
  get(id: number) {
    return this.http.get<SucursalDto>(apiUrl(this.base, `sucursales/${id}`));
  }
  create(payload: SucursalPayload) {
    return this.http.post<SucursalDto>(apiUrl(this.base, 'sucursales'), payload);
  }
  update(id: number, payload: SucursalPayload) {
    return this.http.put<SucursalDto>(apiUrl(this.base, `sucursales/${id}`), payload);
  }
  delete(id: number) {
    return this.http.delete<void>(apiUrl(this.base, `sucursales/${id}`));
  }
}
