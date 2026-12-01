import { Service, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { CasoDto } from '../models/expediente-api';
import { Pagina } from '../models/pagina';
import { RegistroCatalogos } from './registro-catalogos';

export interface ExpedienteListado {
  caso: CasoDto;
  demandados: string;
  demandadosResumen: string;
  estadoFinal: boolean | null;
  etiquetas: Record<string, string | null>;
}

@Service()
export class CasosConsultaApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly catalogos = inject(RegistroCatalogos);

  listar() {
    return this.http.get<CasoDto[]>(apiUrl(this.base, 'casos'));
  }

  pagina(params: Record<string, string | number | boolean>) {
    return this.http.get<Pagina<ExpedienteListado>>(apiUrl(this.base, 'casos/pagina'), { params });
  }

  filtros(global: boolean, sucursalId: number | null) {
    return this.catalogos.filtrosResumen(global, sucursalId);
  }
}
