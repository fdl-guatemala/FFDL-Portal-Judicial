import { Injectable, inject } from '@angular/core';
import { Row } from '../models/prototype';
import { MockStore } from './mock-store';
@Injectable({ providedIn: 'root' })
export class JudicialView {
  readonly store = inject(MockStore);
  history(caseId: number, defendantId?: number) {
    return this.store
      .list('actuaciones')
      .filter(
        (a) =>
          a['casoId'] === caseId &&
          (defendantId === undefined || !a['demandadoId'] || a['demandadoId'] === defendantId),
      )
      .sort((a, b) => String(b['fecha']).localeCompare(String(a['fecha'])) || b.id - a.id);
  }
  documents(caseId: number, defendantId?: number) {
    return this.store
      .list('documentos')
      .filter(
        (d) =>
          d['casoId'] === caseId &&
          (defendantId === undefined || !d['demandadoId'] || d['demandadoId'] === defendantId),
      );
  }
  summary(): Row[] {
    return this.store.cases().map((c) => ({
      ...c,
      demandados: this.store
        .list('demandados')
        .filter((d) => d['casoId'] === c.id)
        .map((d) => d['nombre'])
        .join(', '),
      ultimaGestion: this.history(c.id)[0]?.['descripcion'] ?? null,
      totalCobrar: 'Pendiente de validar',
    }));
  }
}
