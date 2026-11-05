import { Service, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { forkJoin, of, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { CasoDto, DemandadoDto, GrupoDto } from '../models/expediente-api';
import { RegistroCatalogos } from './registro-catalogos';

// Lists are complete authorized arrays, not server pages. No cross-session cache.
@Service()
export class CasosConsultaApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly catalogos = inject(RegistroCatalogos);

  listar() {
    return this.http.get<CasoDto[]>(apiUrl(this.base, 'casos'));
  }

  load(global: boolean, sucursalId: number | null) {
    return this.listar().pipe(
      switchMap((casos) =>
        forkJoin({
          casos: of(casos),
          catalogos: this.catalogos.load(global, sucursalId),
          demandados: casos.length
            ? this.http.get<DemandadoDto[]>(apiUrl(this.base, 'demandados'))
            : of<DemandadoDto[]>([]),
          grupos: casos.some((caso) => caso.grupoId !== null)
            ? this.http.get<GrupoDto[]>(apiUrl(this.base, 'grupos'))
            : of<GrupoDto[]>([]),
        }),
      ),
    );
  }
}
