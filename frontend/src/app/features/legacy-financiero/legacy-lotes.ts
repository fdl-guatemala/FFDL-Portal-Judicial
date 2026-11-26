import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize, Observable, Subscription, tap } from 'rxjs';
import { PageHeader } from '../../components/page-header/page-header';
import { Pagination } from '../../components/pagination/pagination';
import {
  ConteoPreparacion,
  LotePreparacion,
  PaginaPreparacion,
  conteosPreparacion,
  esUuid,
  estadosPreparacion,
  rutaLotes,
} from '../../core/models/legacy-preparacion';
import {
  LegacyPreparacionApi,
  mensajePreparacion,
} from '../../core/services/legacy-preparacion-api';
import { Session } from '../../core/services/session';

@Component({
  selector: 'app-legacy-lotes',
  imports: [DatePipe, PageHeader, Pagination, RouterLink],
  templateUrl: './legacy-lotes.html',
  styleUrl: './legacy-lotes.scss',
})
export class LegacyLotes {
  private readonly api = inject(LegacyPreparacionApi);
  private readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private request = new Subscription();

  readonly id = signal<string | null>(null);
  readonly pagina = signal<PaginaPreparacion | null>(null);
  readonly lote = signal<LotePreparacion | null>(null);
  readonly page = signal(1);
  readonly size = signal(50);
  readonly sizes = [25, 50, 100];
  readonly loading = signal(false);
  readonly error = signal('');
  readonly rutaLotes = rutaLotes;
  readonly estados = estadosPreparacion;
  readonly conteos = Object.entries(conteosPreparacion) as [ConteoPreparacion, string][];
  readonly esUuid = esUuid;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.clear());
    this.session.contextChanges.pipe(takeUntilDestroyed()).subscribe(() => this.clear());
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.id.set(params.get('id'));
      this.load();
    });
  }

  setPage(page: number) {
    if (page !== this.page()) {
      this.page.set(page);
      this.load();
    }
  }

  setSize(size: number) {
    if (size !== this.size()) {
      this.size.set(size);
      this.page.set(1);
      this.load();
    }
  }

  load() {
    this.clear();
    if (!this.session.canVisit(rutaLotes)) return;
    const id = this.id();
    if (id !== null && !esUuid(id)) {
      this.error.set('El lote no está disponible.');
      return;
    }
    this.loading.set(true);
    const consulta: Observable<unknown> =
      id === null
        ? this.api.listar(this.page() - 1, this.size()).pipe(tap((value) => this.pagina.set(value)))
        : this.api.consultar(id).pipe(tap((value) => this.lote.set(value)));
    this.request = consulta.pipe(finalize(() => this.loading.set(false))).subscribe({
      error: (error: unknown) => {
        if (this.session.canVisit(rutaLotes))
          this.error.set(mensajePreparacion(error, id === null ? 'listar' : 'consultar'));
      },
    });
  }

  private clear() {
    this.request.unsubscribe();
    this.pagina.set(null);
    this.lote.set(null);
    this.error.set('');
  }
}
