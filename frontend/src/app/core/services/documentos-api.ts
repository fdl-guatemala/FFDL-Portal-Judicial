import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import type { DocumentoMetadatos } from './ficha-api';

@Service()
export class DocumentosApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  listar(casoId?: number) {
    return this.http.get<DocumentoMetadatos[]>(apiUrl(this.base, 'documentos'), {
      params: casoId === undefined ? {} : { casoId },
    });
  }

  subirDocumento(archivo: File, casoId: number, categoriaId: number, demandadoId?: number) {
    const form = new FormData();
    form.append('archivo', archivo, archivo.name);
    form.append('casoId', String(casoId));
    form.append('categoriaId', String(categoriaId));
    if (demandadoId !== undefined) form.append('demandadoId', String(demandadoId));
    return this.http.post<DocumentoMetadatos>(apiUrl(this.base, 'documentos'), form);
  }

  descargar(id: number) {
    return this.http.get(apiUrl(this.base, `documentos/${id}/descargar`), {
      responseType: 'blob',
    });
  }

  ver(id: number) {
    return this.http.get(apiUrl(this.base, `documentos/${id}/ver`), {
      responseType: 'blob',
    });
  }
}
