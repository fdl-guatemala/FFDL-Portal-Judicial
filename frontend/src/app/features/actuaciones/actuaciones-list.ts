import { Component, DestroyRef, ElementRef, Signal, computed, inject, linkedSignal, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Observable, Subject, combineLatest, of, startWith, switchMap } from 'rxjs';
import { Session } from '../../core/services/session';
import { PageHeader } from '../../components/page-header/page-header';
import { SearchBar } from '../../components/search-bar/search-bar';
import { Pagination } from '../../components/pagination/pagination';
import { Message } from '../../components/message/message';
import { Loading } from '../../components/loading/loading';
import {
  ActuacionesConsulta,
  consultar,
  pendiente,
  ActuacionVista,
} from './actuaciones-consulta';
import { ActuacionesApi } from '../../core/services/actuaciones-api';
import { Pagina, Referencias } from '../../core/models/pagina';
import { validDate, validId } from './actuacion-form';

@Component({
  imports: [RouterLink, PageHeader, SearchBar, Pagination, Message, Loading],
  templateUrl: './actuaciones-list.html',
  styleUrl: './actuaciones-list.scss',
})
export class ActuacionesList {
  private readonly api = inject(ActuacionesConsulta);
  private readonly referencias = inject(ActuacionesApi);
  readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly destroyRef = inject(DestroyRef);
  readonly retry = new Subject<void>();
  readonly moreFilters = signal(false);
  readonly advancedFilterCount = computed(() => {
    const f = this.filters();
    return Number(!!f.casoId) + Number(!!f.demandadoId) + Number(f.orden !== 'fecha-desc');
  });
  private readonly scope = computed(() => ({
    user: this.session.profile(),
    allowed: this.session.reader(),
  }));
  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly filters = computed(() => {
    const p = this.params();
    return {
      q: p.get('q') ?? '',
      casoId: p.get('casoId') ?? '',
      demandadoId: p.get('demandadoId') ?? '',
      alcance: p.get('alcance') ?? '',
      desde: p.get('desde') ?? '',
      hasta: p.get('hasta') ?? '',
      orden: p.get('orden') ?? 'fecha-desc',
    };
  });
  readonly filterError = computed(() => {
    const f = this.filters();
    if (
      [f.casoId, f.demandadoId].some(
        (id) => id !== '' && (!/^[1-9]\d*$/.test(id) || !validId(Number(id))),
      )
    )
      return 'El filtro de expediente o demandado no es válido.';
    if (
      ![f.desde, f.hasta].every((date) => !date || validDate(date)) ||
      (f.desde && f.hasta && f.desde > f.hasta)
    )
      return 'Revise el intervalo de fechas.';
    if (
      !['', 'general', 'individual'].includes(f.alcance) ||
      !['fecha-desc', 'fecha-asc'].includes(f.orden)
    )
      return 'El filtro de vínculo u orden no es válido.';
    return '';
  });
  readonly size = computed(() => {
    const size = Number(this.params().get('size'));
    return [10, 25, 50].includes(size) ? size : 10;
  });
  private readonly requestedPage = computed(() => {
    const page = Number(this.params().get('page'));
    return Number.isSafeInteger(page) && page > 0 ? Math.min(page, 2_147_483_647) : 1;
  });
  private readonly request = computed(() => ({
    scope: this.scope(),
    valid: !this.filterError(),
    params: {
      ...Object.fromEntries(Object.entries(this.filters()).filter(([, value]) => value !== '')),
      pagina: this.requestedPage(),
      tamano: this.size(),
    },
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.request), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([query]) =>
        query.scope.allowed && query.valid
          ? consultar(this.api.listado(query.scope.user, query.params), query)
          : of({
              ...pendiente<Pagina<ActuacionVista>>(query),
              loading: false,
              error: query.scope.allowed ? '' : 'Acceso denegado.',
            }),
      ),
    ),
  );
  readonly state = computed(() => {
    const result = this.result(), request = this.request();
    return result?.scope === request
      ? result
      : { ...pendiente<Pagina<ActuacionVista>>(request), loading: request.valid };
  });
  readonly page = computed(() => this.state().data?.pagina ?? 1);
  readonly rows = computed(() => this.state().data?.filas ?? []);
  readonly buscarEnReferencias = linkedSignal({
    source: () => [this.scope(), this.filters().q],
    computation: () => true,
  });
  private readonly referenciaCasoPage = linkedSignal({
    source: () => [this.scope(), this.filters().q, this.buscarEnReferencias()],
    computation: () => 1,
  });
  private readonly referenciaPersonaPage = linkedSignal({
    source: () => [this.scope(), this.filters().q, this.filters().casoId, this.buscarEnReferencias()],
    computation: () => 1,
  });
  readonly expedientes = this.opciones(
    this.referenciaCasoPage,
    () => this.filters().casoId,
    (params) => this.referencias.referenciasExpedientes(params),
  );
  readonly people = this.opciones(
    this.referenciaPersonaPage,
    () => this.filters().demandadoId,
    (params) => this.referencias.referenciasDemandados(params),
    () => this.filters().casoId,
  );

  private opciones<T extends { id: number }>(
    pagina: Signal<number>,
    seleccion: () => string,
    cargar: (params: Record<string, string | number>) => Observable<Referencias<T>>,
    caso = () => '',
  ) {
    const request = computed(() => ({
      scope: this.scope(), elegida: seleccion(), pagina: pagina(), caso: caso(),
      q: this.buscarEnReferencias() ? this.filters().q.trim() : '',
      abierto: this.moreFilters(), valido: !this.filterError(),
    }));
    const result = toSignal(combineLatest([toObservable(request), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([r]) =>
        r.scope.allowed && r.valido && (r.abierto || r.elegida)
          ? consultar(cargar({
              q: r.q, pagina: r.pagina,
              ...(r.elegida ? { elegida: r.elegida } : {}),
              ...(r.caso ? { casoId: r.caso } : {}),
            }), r)
          : of(null),
      ),
    ));
    return computed(() => {
      const actual = result(), datos = actual?.scope === request() ? actual.data : null;
      const filas = datos?.resultados.filas ?? [];
      const elegida = datos?.seleccionada;
      return {
        filas: elegida && !filas.some((fila) => fila.id === elegida.id) ? [elegida, ...filas] : filas,
        pagina: datos?.resultados.pagina ?? 1,
        anterior: (datos?.resultados.pagina ?? 1) > 1,
        siguiente: !!datos && datos.resultados.pagina * 50 < datos.resultados.total,
        error: actual?.scope === request() ? actual.error : '',
      };
    });
  }

  setReference(key: 'casoId' | 'demandadoId', event: Event) {
    const control = event.target as HTMLSelectElement;
    if (control.value === 'alternar-busqueda') {
      control.value = this.filters()[key];
      this.buscarEnReferencias.update((buscar) => !buscar);
      return;
    }
    if (control.value !== 'anterior' && control.value !== 'siguiente') {
      this.setFilter(key, control.value);
      return;
    }
    const caso = key === 'casoId';
    const actual = caso ? this.expedientes() : this.people();
    const destino = actual.pagina + (control.value === 'anterior' ? -1 : 1);
    control.value = this.filters()[key];
    (caso ? this.referenciaCasoPage : this.referenciaPersonaPage).set(destino);
  }
  readonly returnParams = computed(() =>
    Object.fromEntries(this.params().keys.map((key) => [key, this.params().get(key)])),
  );
  setFilter(key: string, value: string | number) {
    this.preserveFocus(
      this.router.navigate([], {
        relativeTo: this.route,
        queryParamsHandling: 'merge',
        queryParams: {
          [key]: value || null,
          ...(key === 'page' ? {} : { page: null }),
          ...(key === 'casoId' ? { demandadoId: null } : {}),
        },
        replaceUrl: key === 'q',
      }),
    );
  }
  value(event: Event): string {
    return (event.target as HTMLInputElement | HTMLSelectElement).value;
  }
  displayDate(value: string): string {
    // Date-only presentation: keep the ISO value and avoid timezone conversions.
    return value.split('-').reverse().join('/');
  }
  setPagination(page: number, size: number) {
    // Pagination emits size and page on resize; carry both values in either navigation.
    this.preserveFocus(
      this.router.navigate([], {
        relativeTo: this.route,
        queryParamsHandling: 'merge',
        queryParams: { page, size },
      }),
    );
  }
  clearFilters() {
    this.preserveFocus(this.router.navigate([], { relativeTo: this.route, queryParams: {} }));
  }
  private preserveFocus(navigation: Promise<boolean>): void {
    const root = this.element.nativeElement;
    const control = root.ownerDocument.activeElement;
    void navigation.then((changed) => {
      if (!changed || !(control instanceof HTMLElement) || !root.contains(control)) return;
      // App focuses h1 after NavigationEnd. Filter-only navigation must keep its control usable.
      setTimeout(() => {
        if (
          !this.destroyRef.destroyed &&
          control.isConnected &&
          root.contains(root.ownerDocument.activeElement) &&
          root.ownerDocument.activeElement?.tagName === 'H1'
        )
          control.focus();
      });
    });
  }
}
