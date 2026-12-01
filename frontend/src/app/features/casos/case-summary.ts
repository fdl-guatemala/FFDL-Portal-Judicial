import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import {
  catchError,
  combineLatest,
  map,
  Observable,
  of,
  startWith,
  Subject,
  switchMap,
} from 'rxjs';
import { Field, Row } from '../../core/models/prototype';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { CasosConsultaApi } from '../../core/services/casos-consulta-api';
import { ColumnSelector } from '../../components/column-selector/column-selector';
import { Pagination } from '../../components/pagination/pagination';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { ExpedientesTable } from './components/expedientes-table';
import { feature } from './casos.config';

type Consulta = ReturnType<CasosConsultaApi['pagina']> extends Observable<infer T> ? T : never;
interface ReadState {
  loading: boolean;
  data: Consulta | null;
  error: string;
}
@Component({
  selector: 'app-case-summary',
  imports: [RouterLink, ColumnSelector, Pagination, Loading, Message, ExpedientesTable],
  templateUrl: './case-summary.html',
  styleUrl: './case-summary.scss',
})
export class CaseSummary {
  readonly session = inject(Session);
  private readonly api = inject(CasosConsultaApi);
  readonly retry = new Subject<void>();
  private readonly scope = computed(() => ({
    user: this.session.profile(),
    allowed: this.session.reader(),
    global: this.session.global(),
  }));
  readonly query = signal('');
  readonly branch = signal('');
  readonly stateFilter = signal('');
  readonly trial = signal('');
  readonly from = signal('');
  readonly to = signal('');
  readonly order = signal('correlativo');
  readonly descending = signal(false);
  readonly size = signal(5);
  readonly moreFilters = signal(false);
  readonly invalidDates = computed(() => !!this.from() && !!this.to() && this.from() > this.to());
  private readonly filtros = computed(() => ({
    q: this.query().trim(),
    ...(this.scope().global && this.branch() ? { sucursalId: this.branch() } : {}),
    estado: this.stateFilter(),
    ...(this.trial() ? { tipoJuicioId: this.trial() } : {}),
    ...(this.from() ? { desde: this.from() } : {}),
    ...(this.to() ? { hasta: this.to() } : {}),
    orden: this.order(),
    descendente: this.descending(),
    tamano: this.size(),
  }));
  readonly page = linkedSignal({
    source: () => ({ filtros: this.filtros(), scope: this.scope() }),
    computation: () => 1,
  });
  private readonly request = computed(() => ({
    scope: this.scope(),
    params: { ...this.filtros(), pagina: this.page() },
    invalid: this.invalidDates(),
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.request), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([request]) => {
        const wrap = (state: ReadState) => ({ ...state, request });
        if (request.invalid) return of(wrap({ loading: false, data: null, error: '' }));
        if (!request.scope.allowed)
          return of(
            wrap({
              loading: false,
              data: null,
              error: 'No tiene permiso para consultar expedientes.',
            }),
          );
        return this.api.pagina(request.params).pipe(
          map((data) => {
            if (!request.scope.global &&
                data.filas.some(({ caso }) => caso.sucursalId !== request.scope.user.sucursalId))
              return wrap({ loading: false, data: null, error: 'La respuesta contiene expedientes fuera de su alcance.' });
            return wrap({ loading: false, data, error: '' });
          }),
          catchError((error: unknown) =>
            of(
              wrap({
                loading: false,
                data: null,
                error:
                  error instanceof ApiError
                    ? error.message
                    : 'No se pudieron consultar los expedientes.',
              }),
            ),
          ),
          startWith(wrap({ loading: true, data: null, error: '' })),
        );
      }),
    ),
  );
  // Hide stale data before the observable cancels a request after identity changes.
  readonly state = computed<ReadState>(() => {
    const result = this.result();
    return result?.request === this.request()
      ? result
      : { loading: this.session.reader() && !this.invalidDates(), data: null, error: '' };
  });
  private readonly catalogoResult = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) =>
        scope.allowed
          ? this.api.filtros(scope.global, scope.user.sucursalId).pipe(
              map((data) => ({ scope, data, error: '' })),
              catchError(() => of({ scope, data: null, error: 'No se pudieron consultar los filtros.' })),
            )
          : of(null),
      ),
    ),
  );
  readonly catalogos = computed(() => {
    const result = this.catalogoResult();
    return result?.scope === this.scope() ? result : null;
  });
  readonly advancedFilterCount = computed(
    () => [this.trial(), this.from(), this.to()].filter(Boolean).length,
  );
  readonly allFields: Field[] = [
    { key: 'id', label: 'ID' },
    ...feature.fields.map((field) => ({
      ...field,
      label:
        (
          {
            correlativo: 'Caso',
            noAsistenciaFinanciera: 'Asistencia financiera',
            noExpediente: 'Expediente',
          } as Record<string, string>
        )[field.key] ?? field.label,
    })),
    { key: 'demandados', label: 'Demandados' },
    { key: 'ultimaGestion', label: 'Última gestión' },
    { key: 'totalACobrar', label: 'Total a cobrar', type: 'number' },
  ];
  readonly defaults = [
    'correlativo',
    'noAsistenciaFinanciera',
    'demandados',
    'sucursalId',
    'noExpediente',
    'estadoId',
    'ultimaGestion',
  ];
  readonly selected = signal([...this.defaults]);
  readonly fields = computed(() =>
    this.selected()
      .map((key) => this.allFields.find((field) => field.key === key))
      .filter((field): field is Field => field !== undefined),
  );
  readonly orderFields = this.allFields.filter(
    (field) => !['ultimaGestion', 'totalACobrar'].includes(field.key),
  );
  readonly branches = computed(() => this.catalogos()?.data?.sucursalId ?? []);
  readonly total = computed(() => this.state().data?.total ?? 0);
  readonly rows = computed<Row[]>(() =>
    (this.state().data?.filas ?? []).map(({ caso, etiquetas, demandados, demandadosResumen, estadoFinal }) => ({
      ...caso,
      ...etiquetas,
      demandados,
      demandadosResumen,
      estadoFinal,
    })),
  );
  value(event: Event) {
    return (event.target as HTMLInputElement).value;
  }
  clearFilters() {
    this.query.set('');
    this.branch.set('');
    this.stateFilter.set('');
    this.trial.set('');
    this.from.set('');
    this.to.set('');
  }
}
