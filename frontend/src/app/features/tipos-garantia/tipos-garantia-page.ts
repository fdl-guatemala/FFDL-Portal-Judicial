import { Router } from '@angular/router';
import { CatalogoAcciones } from '../catalogos/catalogo-acciones';
import { CatalogoListadoEstado } from '../catalogos/catalogo-listado-estado';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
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

interface TipoGarantiaDto {
  id: number;
  nombre: string;
}
interface ReadState {
  loading: boolean;
  data: TipoGarantiaDto[] | null;
  error: string;
}

@Component({
  imports: [CatalogoAcciones, Loading, Message, Pagination, CatalogosHeader],
  templateUrl: './tipos-garantia-page.html',
  styleUrl: './tipos-garantia-page.scss',
})
export class TiposGarantiaPage {
  readonly session = inject(Session);
  readonly notice = signal<string>(
    inject(Router).currentNavigation()?.extras.state?.['catalogSuccess'] ?? '',
  );
  deleted() {
    this.notice.set('Registro eliminado correctamente.');
    if (this.rows().length === 1 && this.page() > 1) this.page.update((value) => value - 1);
    this.retry.next();
  }
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  readonly retry = new Subject<void>();
  private readonly listadoEstado = inject(CatalogoListadoEstado);
  private readonly listadoClave = 'tipos-garantia:' + this.session.profile().id;
  private readonly inicial = this.listadoEstado.obtener(this.listadoClave);
  readonly query = signal(this.inicial.query);
  readonly page = signal(this.inicial.page);
  readonly size = signal(this.inicial.size);
  constructor() {
    inject(DestroyRef).onDestroy(() =>
      this.listadoEstado.guardar(this.listadoClave, {
        query: this.query(),
        page: this.page(),
        size: this.size(),
      }),
    );
  }
  private readonly scope = computed(() => ({
    allowed: this.session.reader(),
    user: this.session.profile(),
    revision: this.session.preview()?.revision,
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) => {
        if (!scope.allowed)
          return of<ReadState>({
            loading: false,
            data: null,
            error: 'No tiene permiso para consultar tipos de garantía.',
          });
        return this.http.get<TipoGarantiaDto[]>(apiUrl(this.base, 'tiposGarantia')).pipe(
          map((data) => {
            const query = this.query().trim().toLocaleLowerCase('es-GT');
            const total = data.filter((item) =>
              item.nombre.toLocaleLowerCase('es-GT').includes(query),
            ).length;
            this.page.update((value) =>
              Math.min(value, Math.max(1, Math.ceil(total / this.size()))),
            );
            return { loading: false, data, error: '' };
          }),
          catchError((error: unknown) =>
            of<ReadState>({
              loading: false,
              data: null,
              error:
                error instanceof ApiError
                  ? error.message
                  : 'No se pudieron consultar los tipos de garantía.',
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
  search(event: Event) {
    this.query.set((event.target as HTMLInputElement).value);
    this.page.set(1);
  }
}
