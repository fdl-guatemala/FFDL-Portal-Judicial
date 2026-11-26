import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ElementRef, effect, signal, untracked, viewChild } from '@angular/core';
import { ActuacionContexto, ActuacionEditor } from '../actuaciones/actuacion-editor';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import {
  Observable,
  Subject,
  catchError,
  combineLatest,
  filter,
  map,
  of,
  startWith,
  switchMap,
  throwError,
} from 'rxjs';
import { CasoDto, DemandadoDto } from '../../core/models/expediente-api';
import { FichaApi } from '../../core/services/ficha-api';
import { RegistroCatalogos } from '../../core/services/registro-catalogos';
import { Session } from '../../core/services/session';
import { ApiError } from '../../core/http/api-error';
import { Tabs, Tab } from '../../components/tabs/tabs';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { DocumentoUpload } from '../documentos/documento-upload';
import { feature } from './casos.config';
import { feature as defendants } from '../demandados/demandados.config';

interface Section<T> {
  loading: boolean;
  data: T | null;
  error: string;
}
const empty = <T>(): Section<T> => ({ loading: true, data: null, error: '' });
const validId = (raw: string | null) =>
  raw !== null && /^\d+$/.test(raw) && Number(raw) > 0 && Number(raw) <= 2147483647;

@Component({
  imports: [RouterLink, Tabs, Loading, Message, ActuacionEditor, DocumentoUpload],
  templateUrl: './case-detail.html',
  styleUrl: './case-detail.scss',
})
export class CaseDetail {
  private readonly api = inject(FichaApi);
  private readonly catalogs = inject(RegistroCatalogos);
  readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  private readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly individual = this.route.snapshot.data['individual'] === true;
  readonly retry = new Subject<string>();
  private readonly element: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly editing = signal<{ scope: unknown; context: ActuacionContexto } | null>(null);
  readonly editor = viewChild(ActuacionEditor);
  readonly editorContext = computed(() => {
    const entry = this.editing();
    return entry?.scope === this.scope() && this.session.canWrite('actuaciones')
      ? entry.context
      : null;
  });
  private readonly notice = signal<{ scope: unknown; text: string } | null>(null);
  readonly documentNotice = signal('');
  readonly savedNotice = computed(() =>
    this.notice()?.scope === this.scope() ? this.notice()!.text : '',
  );
  openActuation(actuacionId?: number) {
    const data = this.state().data;
    if (!data || this.editorContext() || !this.session.canWrite('actuaciones')) return;
    this.notice.set(null);
    this.editing.set({
      scope: this.scope(),
      context: {
        caso: data.caso,
        person: data.person,
        people: data.demandados.data,
        actuacionId,
      },
    });
  }
  closeActuation() {
    this.editing.set(null);
    queueMicrotask(() =>
      this.element.nativeElement
        .querySelector<HTMLElement>('.actuation-action:not(:disabled)')
        ?.focus(),
    );
  }
  actuationSaved() {
    this.notice.set({
      scope: this.scope(),
      text: 'Actuación guardada. Se está consultando el historial actualizado.',
    });
    this.closeActuation();
    this.retry.next('actuaciones');
  }
  documentUploaded() {
    this.retry.next('documentos');
  }
  viewDocument(id: number) {
    this.api.verDocumento(id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const ventana = window.open(url, '_blank', 'noopener,noreferrer');
        if (!ventana) this.documentNotice.set('El navegador bloqueó la vista previa del documento.');
        window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
      },
      error: (error: unknown) => this.documentNotice.set(this.errorMessage(error)),
    });
  }
  downloadDocument(id: number, nombre: string) {
    this.api.descargarDocumento(id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = nombre;
        link.hidden = true;
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.setTimeout(() => URL.revokeObjectURL(url), 0);
      },
      error: (error: unknown) => this.documentNotice.set(this.errorMessage(error)),
    });
  }
  private errorMessage(error: unknown) {
    return error instanceof ApiError
      ? error.message
      : 'No se pudo acceder al archivo del documento.';
  }
  canLeave(): boolean | Promise<boolean> {
    const editor = this.editor();
    if (!this.editorContext() || !editor) return true;
    const answer = editor.canLeave();
    if (typeof answer === 'boolean') return answer;
    return answer.then((accepted) => {
      if (accepted && this.editor() === editor) this.closeActuation();
      return accepted;
    });
  }
  constructor() {
    effect(() => {
      const scope = this.scope();
      untracked(() => {
        if (this.editing()?.scope !== scope) this.editing.set(null);
        if (this.notice()?.scope !== scope) this.notice.set(null);
      });
    });
  }
  private readonly expectedCase = computed(() => this.query().get('casoId'));
  private readonly scope = computed(() => ({
    params: this.params(),
    expected: this.expectedCase(),
    user: this.session.profile(),
    allowed: this.session.reader(),
    global: this.session.global(),
  }));
  private section<T>(key: string, request: () => Observable<T>) {
    return this.retry.pipe(
      filter((k) => k === key),
      startWith(key),
      switchMap(() =>
        request().pipe(
          map((data) => ({ loading: false, data, error: '' })),
          catchError((e: unknown) =>
            of({
              loading: false,
              data: null,
              error: e instanceof ApiError ? e.message : 'No se pudo consultar esta sección.',
            }),
          ),
          startWith(empty<T>()),
        ),
      ),
    );
  }
  private readonly result = toSignal(
    combineLatest([
      toObservable(this.scope),
      this.retry.pipe(
        filter((k) => k === 'ficha'),
        startWith('ficha'),
      ),
    ]).pipe(
      switchMap(([scope]) => {
        const wrap = <T>(state: Section<T>) => ({ ...state, scope });
        const id = scope.params.get('id');
        const parent = scope.expected;
        if (!scope.allowed || !validId(id) || (parent !== null && !validId(parent)))
          return of(
            wrap({
              loading: false,
              data: null,
              error: 'Identificador inválido o acceso no autorizado.',
            }),
          );
        const root: Observable<{ caso: CasoDto; person: DemandadoDto | null }> = this.individual
          ? this.api.demandado(Number(id)).pipe(
              switchMap((person) => {
                if (
                  person.id !== Number(id) ||
                  (parent !== null && person.casoId !== Number(parent))
                )
                  return throwError(() => new Error('Pertenencia inválida'));
                return this.api.caso(person.casoId).pipe(map((caso) => ({ caso, person })));
              }),
            )
          : this.api.caso(Number(id)).pipe(map((caso) => ({ caso, person: null })));
        return root.pipe(
          switchMap(({ caso, person }) => {
            if (
              caso.id !== (person?.casoId ?? Number(id)) ||
              (!scope.global && caso.sucursalId !== scope.user.sucursalId)
            )
              return throwError(() => new Error('Acceso inválido'));
            // No related requests before validating case and selected defendant.
            return combineLatest({
              catalogos: this.section('catalogos', () =>
                this.catalogs.load(scope.global, scope.user.sucursalId),
              ),
              grupo: this.section('grupo', () =>
                caso.grupoId === null ? of(null) : this.api.grupo(caso.grupoId),
              ),
              demandados: this.section('demandados', () =>
                person
                  ? of([person])
                  : this.api
                      .demandados(caso.id)
                      .pipe(map((rows) => rows.filter((d) => d.casoId === caso.id))),
              ),
              actuaciones: this.section('actuaciones', () =>
                this.api
                  .actuaciones(caso.id, person?.id)
                  .pipe(
                    map((rows) =>
                      rows
                        .filter(
                          (a) =>
                            a.casoId === caso.id &&
                            (!person || a.demandadoId === null || a.demandadoId === person.id),
                        )
                        .sort((a, b) => b.fecha.localeCompare(a.fecha) || b.id - a.id),
                    ),
                  ),
              ),
              documentos: this.section('documentos', () =>
                this.api
                  .documentos(caso.id)
                  .pipe(
                    map((rows) =>
                      rows.filter(
                        (d) =>
                          d.casoId === caso.id &&
                          (!person || d.demandadoId === null || d.demandadoId === person.id),
                      ),
                    ),
                  ),
              ),
            }).pipe(
              map((sections) =>
                wrap({ loading: false, data: { caso, person, ...sections }, error: '' }),
              ),
            );
          }),
          catchError((e: unknown) =>
            of(
              wrap({
                loading: false,
                data: null,
                error:
                  e instanceof ApiError
                    ? e.message
                    : 'No se pudo consultar la ficha o comprobar su pertenencia al expediente.',
              }),
            ),
          ),
          startWith(wrap(empty<never>())),
        );
      }),
    ),
  );
  // Hide stale state synchronously, before observable cancellation on identity/URL changes.
  readonly state = computed(() => {
    const result = this.result();
    return result?.scope === this.scope() ? result : empty<never>();
  });
  readonly tabs = computed<Tab[]>(() =>
    this.individual
      ? [
          { key: 'general', label: 'Información personal' },
          { key: 'finanzas', label: 'Datos financieros' },
          { key: 'actuaciones', label: 'Cronología' },
          { key: 'documentos', label: 'Documentos' },
        ]
      : [
          { key: 'general', label: 'Información general' },
          { key: 'demandados', label: 'Demandados' },
          { key: 'actuaciones', label: 'Actuaciones' },
          { key: 'documentos', label: 'Documentos' },
        ],
  );
  readonly active = computed(
    () =>
      this.tabs().find((t) => t.key === this.query().get('tab'))?.key ??
      (this.individual ? 'actuaciones' : 'demandados'),
  );
  readonly generalFields = feature.fields.filter(
    (f) =>
      ![
        'correlativo',
        'fechaTrasladoJuridico',
        'juzgadoId',
        'noProceso',
        'noExpediente',
        'oficialId',
        'tipoJuicioId',
        'tipoGarantiaId',
        'sucursalId',
        'cancelado',
        'transaccion',
      ].includes(f.key),
  );
  readonly processFields = [
    'correlativo',
    'fechaTrasladoJuridico',
    'juzgadoId',
    'noExpediente',
    'noProceso',
    'oficialId',
    'tipoJuicioId',
    'tipoGarantiaId',
    'sucursalId',
  ].map((key) => feature.fields.find((f) => f.key === key)!);
  readonly moneyFields = [
    ...defendants.fields.filter((f) =>
      [
        'montoDemanda',
        'capital',
        'gastosAdministrativos',
        'mora',
        'saldoSistema',
        'gastosCobranza',
        'costasProcesales',
        'edictos',
      ].includes(f.key),
    ),
    { key: 'totalCobrar', label: 'Total a cobrar' },
  ];
  private readonly currency = new Intl.NumberFormat('es-GT', {
    style: 'currency',
    currency: 'GTQ',
    minimumFractionDigits: 2,
  });
  money(value: number | null | undefined) {
    return value == null ? 'Desconocido' : this.currency.format(value);
  }
  amount(person: DemandadoDto, key: string) {
    return this.money(person[key as keyof DemandadoDto] as number | null);
  }
  date(value: string | null) {
    if (!value) return 'Sin dato';
    const [date, time] = value.split('T');
    const [year, month, day] = date.split('-');
    return day + '/' + month + '/' + year + (time ? ' · ' + time : '');
  }
  caseValue(caso: CasoDto, key: string): string {
    if (key === 'juzgadoId' && !caso.juzgadoId) return caso.juzgado ?? 'Sin dato';
    const value = caso[key as keyof CasoDto];
    if (value == null && ['cancelado', 'transaccion', 'estadoId'].includes(key)) return 'Sin información';
    if (value == null || value === '') return 'Sin dato';
    if (typeof value === 'boolean') return value ? 'Sí' : 'No';
    if (key.startsWith('fecha') || key === 'actualizadoEn') return this.date(String(value));
    const catalogs = this.state().data?.catalogos.data;
    if (catalogs && key in catalogs)
      return (
        catalogs[key as keyof typeof catalogs].find((c) => c.id === value)?.nombre ?? 'ID ' + value
      );
    return key.endsWith('Id') ? 'ID ' + value : String(value);
  }
  scopeLabel(id: number | null) {
    return id === null ? 'General del expediente' : 'Individual · demandado ID ' + id;
  }
  count(id: number) {
    const s = this.state().data?.actuaciones;
    return s?.data
      ? s.data.filter((a) => a.demandadoId === id).length + ' actuaciones individuales'
      : 'Conteo no disponible';
  }
}
