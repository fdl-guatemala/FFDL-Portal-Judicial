import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, combineLatest, map, of, startWith, Subject, switchMap } from 'rxjs';
import { ApiError } from '../../core/http/api-error';
import { GrupoDto } from '../../core/models/expediente-api';
import { FichaApi } from '../../core/services/ficha-api';
import { Session } from '../../core/services/session';
import { CatalogoListadoEstado } from '../catalogos/catalogo-listado-estado';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { Pagination } from '../../components/pagination/pagination';

interface ReadState {
  loading: boolean;
  data: GrupoDto[] | null;
  error: string;
}

@Component({
  selector: 'app-grupos-list',
  imports: [RouterLink, Loading, Message, Pagination],
  templateUrl: './grupos-list.html',
  styleUrl: './grupos-list.scss',
})
export class GruposListComponent {
  readonly session = inject(Session);
  private readonly api = inject(FichaApi);
  private readonly listadoEstado = inject(CatalogoListadoEstado);
  private readonly clave = 'grupos:' + this.session.profile().id;
  private readonly inicial = this.listadoEstado.obtener(this.clave);
  readonly retry = new Subject<void>();
  readonly query = signal(this.inicial.query);
  readonly page = signal(this.inicial.page);
  readonly size = signal(this.inicial.size);
  private readonly scope = computed(() => ({
    allowed: this.session.reader(),
    revision: this.session.preview()?.revision,
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) => {
        if (!scope.allowed)
          return of<ReadState>({
            loading: false,
            data: null,
            error: 'No tiene permiso para consultar grupos.',
          });
        return this.api.grupos().pipe(
          map((data) => ({ loading: false, data, error: '' })),
          catchError((error: unknown) =>
            of<ReadState>({
              loading: false,
              data: null,
              error:
                error instanceof ApiError
                  ? error.message
                  : 'No se pudieron consultar los grupos.',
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
    return (this.state().data ?? []).filter(
      (group) =>
        group.codigo.toLocaleLowerCase('es-GT').includes(query) ||
        (group.nombre ?? '').toLocaleLowerCase('es-GT').includes(query),
    );
  });
  readonly rows = computed(() =>
    this.filtered().slice((this.page() - 1) * this.size(), this.page() * this.size()),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() =>
      this.listadoEstado.guardar(this.clave, {
        query: this.query(),
        page: this.page(),
        size: this.size(),
      }),
    );
  }

  search(event: Event) {
    this.query.set((event.target as HTMLInputElement).value);
    this.page.set(1);
  }
}
