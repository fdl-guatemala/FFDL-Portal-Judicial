import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';

export interface SucursalDto {
  id: number;
  codigo: string;
  nombre: string;
}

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
}
