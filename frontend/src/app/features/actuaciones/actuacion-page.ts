import { Component, DestroyRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import {
  Observable,
  Subject,
  Subscription,
  combineLatest,
  map,
  of,
  startWith,
  switchMap,
} from 'rxjs';
import { Session } from '../../core/services/session';
import { CasosConsultaApi } from '../../core/services/casos-consulta-api';
import { FichaApi } from '../../core/services/ficha-api';
import { ActuacionLectura } from '../../core/models/actuaciones-api';
import { PageHeader } from '../../components/page-header/page-header';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { ActuacionContexto, ActuacionEditor } from './actuacion-editor';
import {
  ActuacionesConsulta,
  CasoReferencia,
  Consulta,
  ConsultaError,
  consultar,
  pendiente,
} from './actuaciones-consulta';
import { validId } from './actuacion-form';

interface PageData {
  casos: CasoReferencia[];
  context: ActuacionContexto | null;
}
interface Selection {
  scope: unknown;
  id: number;
  context: ActuacionContexto | null;
  loading: boolean;
  error: string;
}

@Component({
  imports: [NgTemplateOutlet, RouterLink, PageHeader, Loading, Message, ActuacionEditor],
  templateUrl: './actuacion-page.html',
  styleUrl: './actuacion-page.scss',
})
export class ActuacionPage {
  readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly casos = inject(CasosConsultaApi);
  private readonly ficha = inject(FichaApi);
  private readonly consulta = inject(ActuacionesConsulta);
  readonly editing = this.route.snapshot.data['editing'] === true;
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly editor = viewChild(ActuacionEditor);
  readonly retry = new Subject<void>();
  readonly selecting = signal(false);
  private readonly selection = signal<Selection | null>(null);
  private readonly receipt = signal<{
    scope: unknown;
    context: ActuacionContexto;
    id: number;
  } | null>(null);
  private readonly confirmation = signal<Consulta<ActuacionLectura> | null>(null);
  private readonly history = signal<Consulta<ActuacionLectura[]> | null>(null);
  private selectionRead?: Subscription;
  private currentRead?: Subscription;
  private historyRead?: Subscription;
  private leaving = false;
  readonly scope = computed(() => ({
    id: this.params().get('id'),
    user: this.session.profile(),
    allowed: this.session.canWrite('actuaciones'),
    global: this.session.global(),
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]): Observable<Consulta<PageData>> => {
        if (!scope.allowed)
          return of({ ...pendiente<PageData>(scope), loading: false, error: 'Acceso denegado.' });
        if (this.editing) {
          const id = Number(scope.id);
          if (!scope.id || !/^[1-9]\d*$/.test(scope.id) || !validId(id))
            return of({
              ...pendiente<PageData>(scope),
              loading: false,
              error: 'Identificador de actuación inválido.',
            });
          return consultar(
            this.consulta.detalle(id, scope.user).pipe(
              map((row) => ({
                casos: [],
                context: {
                  caso: row.caso,
                  person: row.demandado,
                  people: row.demandado ? [row.demandado] : [],
                  actuacionId: id,
                  originalActuacion: row.actuacion,
                },
              })),
            ),
            scope,
          );
        }
        return consultar(
          this.casos.listar().pipe(
            map((casos) => ({
              casos: casos
                .filter(
                  (c) => validId(c.id) && (scope.global || c.sucursalId === scope.user.sucursalId),
                )
                .map(({ id, sucursalId, correlativo, noExpediente }) => ({
                  id,
                  sucursalId,
                  correlativo,
                  noExpediente,
                })),
              context: null,
            })),
          ),
          scope,
        );
      }),
    ),
  );
  readonly state = computed(() =>
    this.result()?.scope === this.scope() ? this.result()! : pendiente<PageData>(this.scope()),
  );
  readonly selected = computed(() =>
    this.selection()?.scope === this.scope() ? this.selection() : null,
  );
  readonly context = computed(() => this.state().data?.context ?? this.selected()?.context ?? null);
  readonly saved = computed(() => (this.receipt()?.scope === this.scope() ? this.receipt() : null));
  readonly current = computed(() =>
    this.confirmation()?.scope === this.scope() ? this.confirmation() : null,
  );
  readonly recent = computed(() =>
    this.history()?.scope === this.context() ? this.history() : null,
  );

  constructor() {
    effect(() => {
      this.scope();
      this.selectionRead?.unsubscribe();
      this.currentRead?.unsubscribe();
      this.historyRead?.unsubscribe();
      this.selection.set(null);
      this.receipt.set(null);
      this.confirmation.set(null);
      this.history.set(null);
      this.selecting.set(false);
      this.leaving = false;
    });
    inject(DestroyRef).onDestroy(() => {
      this.selectionRead?.unsubscribe();
      this.currentRead?.unsubscribe();
      this.historyRead?.unsubscribe();
    });
  }
  async chooseCase(event: Event) {
    const select = event.target as HTMLSelectElement,
      id = Number(select.value),
      scope = this.scope();
    select.value = String(this.selected()?.id ?? '');
    if (
      this.selecting() ||
      !scope.allowed ||
      !validId(id) ||
      id === this.selected()?.id ||
      !this.state().data?.casos.some((c) => c.id === id)
    )
      return;
    this.selecting.set(true);
    const allowed = await (this.editor()?.canLeave() ?? true);
    if (scope !== this.scope()) return;
    this.selecting.set(false);
    if (!allowed) return;
    this.loadCase(id, scope);
  }
  retryCase() {
    const selected = this.selected();
    if (selected && !selected.loading && !selected.context)
      this.loadCase(selected.id, this.scope());
  }
  private loadCase(id: number, scope: ReturnType<typeof this.scope>) {
    this.selectionRead?.unsubscribe();
    this.historyRead?.unsubscribe();
    this.history.set(null);
    this.selection.set({ scope, id, loading: true, context: null, error: '' });
    this.selectionRead = consultar(
      this.ficha.caso(id).pipe(
        switchMap((caso) => {
          if (caso.id !== id || (!scope.global && caso.sucursalId !== scope.user.sucursalId))
            throw new ConsultaError('El expediente no pertenece a su alcance autorizado.');
          return this.ficha.demandados(id).pipe(
            map((people) => {
              if (people.some((p) => !validId(p.id) || p.casoId !== id))
                throw new ConsultaError(
                  'No se pudo verificar que los demandados pertenezcan al expediente.',
                );
              return { caso, people, person: null } satisfies ActuacionContexto;
            }),
          );
        }),
      ),
      scope,
    ).subscribe((result) => {
      if (scope === this.scope())
        this.selection.set({
          scope,
          id,
          context: result.data,
          loading: result.loading,
          error: result.error,
        });
    });
  }
  onSaved(a: ActuacionLectura) {
    const context = this.context();
    if (!context || !this.scope().allowed || a.casoId !== context.caso.id) return;
    this.receipt.set({ scope: this.scope(), context, id: a.id });
    this.readSaved();
  }
  readSaved() {
    const receipt = this.saved(),
      scope = this.scope();
    if (!receipt || this.current()?.loading) return;
    this.currentRead?.unsubscribe();
    this.currentRead = consultar(
      this.consulta.detalle(receipt.id, scope.user).pipe(
        map((row) => {
          if (row.caso.id !== receipt.context.caso.id)
            throw new ConsultaError('La actuación cambió de expediente. Consulte el listado.');
          return row.actuacion;
        }),
      ),
      scope,
    ).subscribe((value) => {
      if (scope === this.scope()) this.confirmation.set(value);
    });
  }
  reviewHistory() {
    const context = this.context(),
      scope = this.scope();
    if (!context || !scope.allowed || this.recent()?.loading) return;
    this.historyRead?.unsubscribe();
    this.historyRead = consultar(
      this.ficha
        .actuaciones(context.caso.id)
        .pipe(
          map((rows) =>
            rows
              .filter((a) => a.casoId === context.caso.id)
              .sort((a, b) => b.fecha.localeCompare(a.fecha) || b.id - a.id),
          ),
        ),
      context,
    ).subscribe((value) => {
      if (scope === this.scope() && context === this.context()) this.history.set(value);
    });
  }
  canLeave(): boolean | Promise<boolean> {
    return this.leaving || (this.editor()?.canLeave() ?? true);
  }
  close() {
    this.leaving = true;
    void this.router
      .navigate(['/actuaciones'], { queryParamsHandling: 'preserve' })
      .then((navigated) => {
        if (!navigated) this.leaving = false;
      });
  }
}
