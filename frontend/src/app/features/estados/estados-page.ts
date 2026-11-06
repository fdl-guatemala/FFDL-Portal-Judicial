import { Component, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { combineLatest, Subject, catchError, map, of, startWith, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { Pagination } from '../../components/pagination/pagination';
import { CatalogosHeader } from '../catalogos/catalogos-header';

interface EstadoDto {
  id: number;
  nombre: string;
  esFinal: boolean;
}
interface ReadState {
  loading: boolean;
  data: EstadoDto[] | null;
  error: string;
}

@Component({
  imports: [Loading, Message, Pagination, CatalogosHeader],
  templateUrl: './estados-page.html',
  styleUrl: './estados-page.scss',
})
export class EstadosPage {
  readonly session = inject(Session);
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  readonly retry = new Subject<void>();
  readonly query = signal('');
  readonly page = signal(1);
  readonly size = signal(10);
  private readonly scope = computed(() => ({ allowed: this.session.reader() }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) => {
        if (!scope.allowed)
          return of<ReadState>({
            loading: false,
            data: null,
            error: 'No tiene permiso para consultar estados.',
          });
        return this.http.get<EstadoDto[]>(apiUrl(this.base, 'estados')).pipe(
          map((data) => ({ loading: false, data, error: '' })),
          catchError((error: unknown) =>
            of<ReadState>({
              loading: false,
              data: null,
              error:
                error instanceof ApiError
                  ? error.message
                  : 'No se pudieron consultar los estados.',
            }),
          ),
          startWith<ReadState>({ loading: true, data: null, error: '' }),
        );
      }),
    ),
    { initialValue: { loading: true, data: null, error: '' } as ReadState },
  );
  readonly state = computed(() => this.result());
  readonly filtered = computed(() => {
    const query = this.query().trim().toLocaleLowerCase('es-GT');
    return (this.state().data ?? []).filter((item) =>
      item.nombre.toLocaleLowerCase('es-GT').includes(query),
    );
  });
  readonly rows = computed(() =>
    this.filtered().slice((this.page() - 1) * this.size(), this.page() * this.size()),
  );
  value(event: Event) {
    return (event.target as HTMLInputElement).value;
  }
  search(event: Event) {
    this.query.set(this.value(event));
    this.page.set(1);
  }
}
