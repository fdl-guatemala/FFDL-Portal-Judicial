import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { forkJoin, map, of, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { CarteraSugerencia, RegistroCompleto, RegistroRespuesta } from '../models/registro-api';
import { FichaApi } from './ficha-api';

@Service()
export class RegistroApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly ficha = inject(FichaApi);
  create(payload: RegistroCompleto) {
    return this.http.post<RegistroRespuesta>(apiUrl(this.base, 'casos/registro-completo'), payload);
  }
  buscarCartera(sucursalId: number, codOpera: string) {
    return this.http.post<CarteraSugerencia>(
      apiUrl(this.base, 'legacy/preparaciones/cartera/buscar'),
      { sucursalId, codOpera },
    );
  }
  siguienteCorrelativo(sucursalId: number) {
    return this.http.get<{ siguiente: number }>(
      apiUrl(this.base, `sucursales/${sucursalId}/correlativo/siguiente`),
    );
  }
  grupos() {
    return this.ficha.grupos();
  }
  get(id: number) {
    return this.ficha.caso(id).pipe(
      switchMap((caso) =>
        forkJoin({
          grupo: caso.grupoId === null ? of(null) : this.ficha.grupo(caso.grupoId),
          demandados: this.ficha.demandados(id),
        }).pipe(map((related) => ({ caso, ...related }))),
      ),
    );
  }
}
