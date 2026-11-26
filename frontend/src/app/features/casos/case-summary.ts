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

type Consulta = ReturnType<CasosConsultaApi['load']> extends Observable<infer T> ? T : never;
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
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) => {
        const wrap = (state: ReadState) => ({ ...state, scope });
        if (!scope.allowed)
          return of(
            wrap({
              loading: false,
              data: null,
              error: 'No tiene permiso para consultar expedientes.',
            }),
          );
        return this.api.load(this.session.global(), scope.user.sucursalId).pipe(
          map((data) => wrap({ loading: false, data, error: '' })),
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
    return result?.scope === this.scope()
      ? result
      : { loading: this.session.reader(), data: null, error: '' };
  });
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
  readonly branches = computed(
    () =>
      this.state().data?.catalogos.sucursalId.filter(
        (b) => this.session.global() || b.id === this.session.profile().sucursalId,
      ) ?? [],
  );
  readonly source = computed<Row[]>(() => {
    const data = this.state().data;
    if (!data) return [];
    const names = new Map<number, string[]>();
    for (const d of data.demandados) {
      const list = names.get(d.casoId) ?? [];
      list.push(d.nombre);
      names.set(d.casoId, list);
    }
    return data.casos
      .filter((c) => this.session.global() || c.sucursalId === this.session.profile().sucursalId)
      .map((c) => ({
        ...c,
        demandados: (names.get(c.id) ?? []).join(', '),
        demandadosResumen:
          (names.get(c.id)?.[0] ?? '') +
          ((names.get(c.id)?.length ?? 0) > 1
            ? ' y ' + (names.get(c.id)!.length - 1) + ' más'
            : ''),
        ultimaGestion: c.ultimaGestion ?? null,
        totalACobrar: c.totalACobrar ?? null,
      }));
  });
  readonly filtered = computed(() =>
    this.invalidDates()
      ? []
      : this.source().filter(
          (r) =>
            (!this.branch() || String(r['sucursalId']) === this.branch()) &&
            (!this.stateFilter() || (this.stateFilter() === 'unknown'
              ? r['estadoId'] == null : String(r['estadoId']) === this.stateFilter())) &&
            (!this.trial() || String(r['tipoJuicioId']) === this.trial()) &&
            (!this.from() ||
              (r['fechaTrasladoJuridico'] != null &&
                String(r['fechaTrasladoJuridico']) >= this.from())) &&
            (!this.to() ||
              (r['fechaTrasladoJuridico'] != null &&
                String(r['fechaTrasladoJuridico']) <= this.to())) &&
            ['correlativo', 'noExpediente', 'noAsistenciaFinanciera', 'demandados'].some((key) =>
              String(r[key] ?? '')
                .toLocaleLowerCase('es-GT')
                .includes(this.query().trim().toLocaleLowerCase('es-GT')),
            ),
        ),
  );
  readonly displayRows = computed(() => {
    const data = this.state().data;
    if (!data) return [];
    const labels = new Map<string, Map<number, string>>();
    for (const key of [
      'sucursalId',
      'estadoId',
      'tipoGarantiaId',
      'tipoJuicioId',
      'oficialId',
      'juzgadoId',
    ] as const)
      labels.set(key, new Map(data.catalogos[key].map((item) => [item.id, item.nombre])));
    labels.set(
      'grupoId',
      new Map(data.grupos.map((g) => [g.id, g.codigo + (g.nombre ? ' · ' + g.nombre : '')])),
    );
    return this.filtered().map((row) => {
      const result: Row = { ...row };
      result['estadoFinal'] =
        data.catalogos.estadoId.find((estado) => estado.id === row['estadoId'])?.esFinal ?? null;
      for (const [key, lookup] of labels) {
        const id = row[key];
        result[key] =
          id == null
            ? key === 'juzgadoId'
              ? (row['juzgado'] ?? null)
              : null
            : (lookup.get(Number(id)) ?? 'ID ' + id);
      }
      return result;
    });
  });
  readonly sorted = computed(() =>
    [...this.displayRows()].sort((a, b) => {
      const key = this.order();
      return (
        String(a[key] ?? '').localeCompare(String(b[key] ?? ''), 'es-GT', { numeric: true }) *
          (this.descending() ? -1 : 1) || a.id - b.id
      );
    }),
  );
  readonly page = linkedSignal({
    source: () => ({ rows: this.sorted(), size: this.size() }),
    computation: () => 1,
  });
  readonly rows = computed(() =>
    this.sorted().slice((this.page() - 1) * this.size(), this.page() * this.size()),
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
