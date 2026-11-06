import { Component, DestroyRef, ElementRef, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Subject, combineLatest, of, startWith, switchMap } from 'rxjs';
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
  ListadoActuaciones,
} from './actuaciones-consulta';
import { validDate, validId } from './actuacion-form';

const normalizar = (value: string) =>
  value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLocaleLowerCase();
@Component({
  imports: [RouterLink, PageHeader, SearchBar, Pagination, Message, Loading],
  templateUrl: './actuaciones-list.html',
  styleUrl: './actuaciones-list.scss',
})
export class ActuacionesList {
  private readonly api = inject(ActuacionesConsulta);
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
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) =>
        scope.allowed
          ? consultar(this.api.listado(scope.user), scope)
          : of({
              ...pendiente<ListadoActuaciones>(scope),
              loading: false,
              error: 'Acceso denegado.',
            }),
      ),
    ),
  );
  readonly state = computed(() =>
    this.result()?.scope === this.scope()
      ? this.result()!
      : pendiente<ListadoActuaciones>(this.scope()),
  );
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
      return 'El filtro de alcance u orden no es válido.';
    return '';
  });
  readonly people = computed(
    () =>
      this.state().data?.demandados.filter(
        (d) => !this.filters().casoId || d.casoId === Number(this.filters().casoId),
      ) ?? [],
  );
  readonly filtered = computed(() => {
    if (this.filterError()) return [];
    const f = this.filters(),
      q = normalizar(f.q.trim());
    return (this.state().data?.filas ?? [])
      .filter(
        ({ actuacion: a, caso: c, demandado: d }) =>
          (!f.casoId || a.casoId === Number(f.casoId)) &&
          (!f.demandadoId || a.demandadoId === Number(f.demandadoId)) &&
          (!f.alcance ||
            (f.alcance === 'general' ? a.demandadoId === null : a.demandadoId !== null)) &&
          (!f.desde || a.fecha >= f.desde) &&
          (!f.hasta || a.fecha <= f.hasta) &&
          (!q ||
            normalizar(
              [
                a.descripcion,
                c.correlativo,
                c.noExpediente ?? '',
                c.sucursalId,
                d?.nombre ?? '',
              ].join(' '),
            ).includes(q)),
      )
      .sort(
        (a, b) =>
          (a.actuacion.fecha.localeCompare(b.actuacion.fecha) || a.actuacion.id - b.actuacion.id) *
          (f.orden === 'fecha-asc' ? 1 : -1),
      );
  });
  readonly size = computed(() => {
    const size = Number(this.params().get('size'));
    return [10, 25, 50].includes(size) ? size : 10;
  });
  readonly page = computed(() => {
    const page = Number(this.params().get('page'));
    return Math.min(
      Number.isSafeInteger(page) && page > 0 ? page : 1,
      Math.max(1, Math.ceil(this.filtered().length / this.size())),
    );
  });
  readonly rows = computed(() =>
    this.filtered().slice((this.page() - 1) * this.size(), this.page() * this.size()),
  );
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
