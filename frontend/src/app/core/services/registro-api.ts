import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { forkJoin, map, of, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { RegistroCompleto, RegistroRespuesta } from '../models/registro-api';
import { CasoDto, DemandadoDto, GrupoDto } from '../models/expediente-api';

@Service()
export class RegistroApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  create(payload: RegistroCompleto) {
    return this.http.post<RegistroRespuesta>(apiUrl(this.base, 'casos/registro-completo'), payload);
  }
  grupos() {
    return this.http.get<GrupoDto[]>(apiUrl(this.base, 'grupos'));
  }
  get(id: number) {
    return this.http.get<CasoDto>(apiUrl(this.base, `casos/${id}`)).pipe(
      switchMap((caso) =>
        forkJoin({
          grupo:
            caso.grupoId === null
              ? of(null)
              : this.http.get<GrupoDto>(apiUrl(this.base, `grupos/${caso.grupoId}`)),
          demandados: this.http.get<DemandadoDto[]>(apiUrl(this.base, 'demandados'), {
            params: { casoId: id },
          }),
        }).pipe(map((related) => ({ caso, ...related }))),
      ),
    );
  }
}
