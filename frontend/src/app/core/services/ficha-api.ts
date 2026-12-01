import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { map, Observable, of, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { CasoDto, DemandadoDto, GrupoDto } from '../models/expediente-api';

import { ActuacionLectura } from '../models/actuaciones-api';
import { DocumentosApi } from './documentos-api';
export type { ActuacionLectura } from '../models/actuaciones-api';
export interface DocumentoMetadatos {
  id: number;
  casoId: number;
  demandadoId: number | null;
  nombre: string;
  tipo: string;
  categoriaId: number;
  categoria: string;
  tamanoBytes: number | null;
  subidoPor: number | null;
  subidoEn: string | null;
  version: number;
}
@Service()
export class FichaApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly documentosApi = inject(DocumentosApi);
  caso(id: number) {
    return this.http.get<CasoDto>(apiUrl(this.base, 'casos/' + id));
  }
  demandado(id: number) {
    return this.http.get<DemandadoDto>(apiUrl(this.base, 'demandados/' + id));
  }
  expediente(
    id: number,
    individual: boolean,
    casoEsperado: number | null,
    alcance: { global: boolean; sucursalId: number | null },
  ) {
    const persona: Observable<DemandadoDto | null> = individual ? this.demandado(id) : of(null);
    return persona.pipe(
      switchMap((person) => {
        if (individual && (!person || person.id !== id || (casoEsperado !== null && person.casoId !== casoEsperado)))
          throw new Error('El demandado no pertenece al caso indicado.');
        const casoId = person ? person.casoId : id;
        return this.caso(casoId).pipe(map((caso) => {
          if (caso.id !== casoId || (!alcance.global && caso.sucursalId !== alcance.sucursalId))
            throw new Error('El expediente no está disponible para su sucursal.');
          return { caso, person };
        }));
      }),
    );
  }
  grupo(id: number) {
    return this.http.get<GrupoDto>(apiUrl(this.base, 'grupos/' + id));
  }
  grupos() {
    return this.http.get<GrupoDto[]>(apiUrl(this.base, 'grupos'));
  }
  demandados(casoId?: number) {
    return this.http.get<DemandadoDto[]>(apiUrl(this.base, 'demandados'), {
      params: casoId === undefined ? {} : { casoId },
    });
  }
  actuaciones(casoId: number, demandadoId?: number) {
    const params: Record<string, number> =
      demandadoId === undefined ? { casoId } : { casoId, demandadoId };
    return this.http.get<ActuacionLectura[]>(apiUrl(this.base, 'actuaciones'), { params });
  }
  documentos(casoId: number) {
    // Allowlist: ruta, returned by the existing backend, never enters view state.
    return this.documentosApi.listar(casoId)
      .pipe(
        map((rows) =>
          rows.map((d) => ({
            id: d.id,
            casoId: d.casoId,
            demandadoId: d.demandadoId,
            nombre: d.nombre,
            tipo: d.tipo,
            categoriaId: d.categoriaId,
            categoria: d.categoria,
            tamanoBytes: d.tamanoBytes,
            subidoPor: d.subidoPor,
            subidoEn: d.subidoEn,
            version: d.version,
          })),
        ),
      );
  }

  subirDocumento(archivo: File, casoId: number, categoriaId: number, demandadoId?: number) {
    return this.documentosApi.subirDocumento(archivo, casoId, categoriaId, demandadoId);
  }

  descargarDocumento(id: number) {
    return this.documentosApi.descargar(id);
  }

  verDocumento(id: number) {
    return this.documentosApi.ver(id);
  }
}
