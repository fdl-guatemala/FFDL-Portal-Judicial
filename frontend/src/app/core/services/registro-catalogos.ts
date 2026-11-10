import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { forkJoin, map } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { SucursalApi } from './sucursal-api';

export interface CatalogoDto {
  id: number;
  nombre: string;
}
export interface EstadoDto extends CatalogoDto {
  esFinal: boolean;
}
@Service()
export class RegistroCatalogos {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly branches = inject(SucursalApi);
  load(admin: boolean, sucursalId: number | null) {
    return forkJoin({
      sucursalId: admin
        ? this.branches.list()
        : this.branches.get(sucursalId!).pipe(map((branch) => [branch])),
      estadoId: this.http.get<EstadoDto[]>(apiUrl(this.base, 'estados')),
      tipoGarantiaId: this.http.get<CatalogoDto[]>(apiUrl(this.base, 'tiposGarantia')),
      tipoJuicioId: this.http.get<CatalogoDto[]>(apiUrl(this.base, 'tiposJuicio')),
      juzgadoId: this.http.get<CatalogoDto[]>(apiUrl(this.base, 'juzgados')),
      oficialId: this.http.get<CatalogoDto[]>(apiUrl(this.base, 'oficiales')),
    });
  }
}
