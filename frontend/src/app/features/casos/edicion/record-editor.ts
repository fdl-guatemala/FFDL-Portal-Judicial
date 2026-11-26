import { Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import {
  EMPTY,
  Observable,
  Subscription,
  catchError,
  defer,
  finalize,
  forkJoin,
  map,
  of,
  switchMap,
} from 'rxjs';
import { ApiError } from '../../../core/http/api-error';
import { CasoDto, DemandadoDto, GrupoDto } from '../../../core/models/expediente-api';
import { CasoActualizacion, DemandadoActualizacion } from '../../../core/models/edicion-api';
import { FichaApi } from '../../../core/services/ficha-api';
import { EdicionApi } from '../../../core/services/edicion-api';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { Session } from '../../../core/services/session';
import { FormField } from '../../../components/form-field/form-field';
import { ConfirmDialog } from '../../../components/confirm-dialog/confirm-dialog';
import { Message } from '../../../components/message/message';
import { Loading } from '../../../components/loading/loading';
import { Field, Option, Profile } from '../../../core/models/prototype';
import { caseForm, defendantForm, defendantFields } from '../registro/registro-form';
import { feature } from '../casos.config';
import { montoCalculado } from '../registro/importe-calculado';
import {
  baseKeys,
  caseUpdate,
  changesBases,
  compatibleBases,
  fillCase,
  fillPerson,
  personUpdate,
  validVersion,
} from './edicion-form';

type Catalogs = ReturnType<RegistroCatalogos['load']> extends Observable<infer T> ? T : never;
export interface EditRecord {
  caso: CasoDto;
  person: DemandadoDto | null;
  catalogos: Catalogs | null;
  grupos: GrupoDto[];
}
interface EditScope {
  params: ParamMap;
  user: Profile;
  allowed: boolean;
  global: boolean;
}
const validId = (value: string | null) =>
  !!value && /^[1-9]\d*$/.test(value) && Number(value) <= 2147483647;

@Component({
  imports: [RouterLink, ReactiveFormsModule, FormField, ConfirmDialog, Message, Loading],
  templateUrl: './record-editor.html',
  styleUrl: './record-editor.scss',
  host: { '(window:beforeunload)': 'beforeUnload($event)' },
})
export class RecordEditor {
  readonly session = inject(Session);
  private readonly api = inject(FichaApi);
  private readonly writes = inject(EdicionApi);
  private readonly catalogs = inject(RegistroCatalogos);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroy = inject(DestroyRef);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly individual = this.route.snapshot.data['individual'] === true;
  private readonly scope = computed(() => ({
    params: this.params(),
    user: this.session.profile(),
    allowed: this.session.canWrite(this.individual ? 'demandados' : 'casos'),
    global: this.session.global(),
  }));
  private readonly loaded = signal<{ scope: EditScope; data: EditRecord } | null>(null);
  readonly record = computed(() => {
    const loaded = this.loaded();
    return loaded?.scope === this.scope() && this.scope().allowed ? loaded.data : null;
  });
  readonly loading = signal(true);
  readonly error = signal('');
  readonly submitting = signal(false);
  readonly uncertain = signal(false);
  readonly conflict = signal(false);
  readonly financial = signal(false);
  readonly checking = signal(false);
  readonly server = signal<EditRecord | null>(null);
  readonly success = signal(false);
  readonly groupChoice = signal<'none' | 'existing' | 'new'>('none');
  readonly existingGroupId = new FormControl<number | null>(null);
  readonly grupos = signal<GrupoDto[]>([]);
  readonly grupo = new FormGroup({
    codigo: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(30)] }),
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(150)] }),
  });
  readonly caseForm = caseForm(true);
  readonly personForm = defendantForm();
  private readonly personValues = toSignal(
    this.personForm.valueChanges.pipe(map(() => this.personForm.getRawValue())),
    { initialValue: this.personForm.getRawValue() },
  );
  readonly general = feature.fields.filter(
    (f) => !f.readonly && !['sucursalId', 'grupoId'].includes(f.key) && f.type !== 'checkbox',
  );
  readonly flags = feature.fields.filter((f) => f.type === 'checkbox');
  readonly currentCaseFields = [...this.general, ...this.flags];
  readonly personFields = defendantFields.filter((f) => ['nombre'].includes(f.key));
  montoPreview() {
    return this.financial()
      ? montoCalculado(this.personValues())
      : String(this.record()?.person?.montoDemanda ?? 'Desconocido');
  }
  readonly baseFields = defendantFields.filter((f) => baseKeys.some((key) => key === f.key));
  readonly confirm = viewChild.required<ConfirmDialog>('confirm');
  readonly dialogTitle = signal('');
  readonly dialogMessage = signal('');
  private resolveDialog: ((answer: boolean) => void) | null = null;
  private activeWrite?: Subscription;
  private activeRead?: Subscription;
  private initialValues = '';
  readonly unsafeBases = computed(() => {
    const person = this.record()?.person;
    return !!person && !compatibleBases(person);
  });
  readonly blocked = computed(
    () =>
      this.submitting() ||
      this.uncertain() ||
      this.conflict() ||
      this.checking() ||
      this.success() ||
      this.unsafeBases(),
  );

  constructor() {
    toObservable(this.scope)
      .pipe(
        switchMap((scope) =>
          defer(() => {
            this.reset();
            const id =
              scope.params.get(this.individual ? 'demandadoId' : 'id') ?? scope.params.get('id');
            const parent = scope.params.get('casoId');
            if (!scope.allowed || !validId(id) || (parent !== null && !validId(parent))) {
              this.loading.set(false);
              this.error.set('Acceso no autorizado o identificador inválido.');
              return EMPTY;
            }
            const root: Observable<{ caso: CasoDto; person: DemandadoDto | null }> = this.individual
              ? this.api.demandado(Number(id)).pipe(
                  switchMap((person) => {
                    if (
                      person.id !== Number(id) ||
                      (parent !== null && person.casoId !== Number(parent))
                    )
                      throw new Error('El demandado no pertenece al caso indicado.');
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
                  throw new Error('El expediente no está disponible para su sucursal.');
                if (!validVersion(caso.version) || (person && !validVersion(person.version)))
                  throw new Error('La versión recibida no es válida. Vuelva a consultar.');
                // Legacy defendant URLs resolve exclusively through real GETs, then canonicalize.
                if (person && parent === null) {
                  void this.router.navigate(
                    ['/casos/registrados', caso.id, 'demandados', person.id, 'editar'],
                    { replaceUrl: true },
                  );
                  return EMPTY;
                }
                const catalogs = person
                  ? of({ catalogos: null as Catalogs | null, grupos: [] as GrupoDto[] })
                  : forkJoin({
                      catalogos: this.catalogs.load(scope.global, scope.user.sucursalId),
                      grupos: of([] as GrupoDto[]),
                    });
                return catalogs.pipe(map(({ catalogos, grupos }) => ({ caso, person, catalogos, grupos })));
              }),
              map((data) => ({ scope, data })),
              catchError((e: unknown) => {
                if (scope === this.scope()) this.error.set(this.message(e));
                return EMPTY;
              }),
              finalize(() => {
                if (scope === this.scope()) this.loading.set(false);
              }),
            );
          }),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((loaded) => {
        if (loaded.scope !== this.scope()) return;
        this.loaded.set(loaded);
        this.populate(loaded.data);
      });
    this.destroy.onDestroy(() => {
      this.activeWrite?.unsubscribe();
      this.activeRead?.unsubscribe();
      const resolve = this.resolveDialog;
      this.resolveDialog = null;
      resolve?.(false);
      this.loaded.set(null);
      this.server.set(null);
      this.caseForm.reset();
      this.personForm.reset();
      this.existingGroupId.reset();
      this.grupo.reset();
      this.grupo.disable();
      this.groupChoice.set('none');
      this.grupos.set([]);
      this.initialValues = '';
    });
  }

  private reset() {
    this.activeWrite?.unsubscribe();
    this.activeRead?.unsubscribe();
    this.answer(false);
    this.loaded.set(null);
    this.server.set(null);
    this.caseForm.reset();
    this.personForm.reset();
    this.initialValues = '';
    this.loading.set(true);
    this.error.set('');
    this.submitting.set(false);
    this.uncertain.set(false);
    this.conflict.set(false);
    this.checking.set(false);
    this.financial.set(false);
    this.success.set(false);
  }
  private populate(data: EditRecord) {
    if (data.person) fillPerson(this.personForm, data.person);
    else {
      fillCase(this.caseForm, data.caso);
      this.grupos.set(data.grupos);
      this.groupChoice.set(data.caso.grupoId === null ? 'none' : 'existing');
      this.existingGroupId.setValue(data.caso.grupoId);
      this.grupo.reset();
      this.grupo.disable();
    }
    this.financial.set(false);
    this.initialValues = this.values();
    this.caseForm.markAsPristine();
    this.personForm.markAsPristine();
  }
  private values() {
    return JSON.stringify(
      this.individual
        ? this.personForm.getRawValue()
        : {
            caso: this.caseForm.getRawValue(),
            groupChoice: this.groupChoice(),
            grupoId: this.existingGroupId.value,
            grupo: this.grupo.getRawValue(),
          },
    );
  }
  hasChanges() {
    return !!this.record() && !!this.initialValues && this.values() !== this.initialValues;
  }
  private message(e: unknown) {
    return e instanceof ApiError
      ? e.message
      : e instanceof Error
        ? e.message
        : 'No se pudo completar la operación.';
  }
  private ask(title: string, message: string): Promise<boolean> {
    if (this.resolveDialog) return Promise.resolve(false);
    this.dialogTitle.set(title);
    this.dialogMessage.set(message);
    return new Promise((resolve) => {
      this.resolveDialog = resolve;
      this.confirm().open();
    });
  }
  answer(accepted: boolean) {
    const resolve = this.resolveDialog;
    this.resolveDialog = null;
    if (resolve) {
      this.confirm().dialog().nativeElement.close();
      resolve(accepted);
    }
  }
  canLeave(): boolean | Promise<boolean> {
    if (!this.record() || !this.scope().allowed) return true; // Mandatory logout must never be blocked.
    if (this.success()) return true;
    if (this.submitting()) {
      this.error.set('Espere la respuesta del guardado antes de salir.');
      return false;
    }
    if (this.success() || !this.hasChanges()) return true;
    return this.ask(
      'Descartar cambios locales',
      'Tiene cambios sin guardar. Si continúa, se descartarán. ¿Desea salir?',
    );
  }
  beforeUnload(event: BeforeUnloadEvent) {
    if (this.record() && (this.submitting() || this.hasChanges()) && !this.success()) {
      event.preventDefault();
      event.returnValue = '';
    }
  }
  cancel() {
    void this.router.navigateByUrl(this.backUrl());
  }
  backUrl() {
    const data = this.record();
    return data?.person
      ? '/demandados/' + data.person.id + '?casoId=' + data.caso.id
      : '/casos/registrados/' + (data?.caso.id ?? '');
  }
  async toggleFinancial(event: Event) {
    const target = event.target as HTMLInputElement;
    const enabled = target.checked,
      scope = this.scope(),
      data = this.record();
    if (this.blocked() || !data?.person) {
      target.checked = this.financial();
      return;
    }
    if (
      !enabled &&
      baseKeys.some((key) => this.personForm.controls[key].value !== String(data.person![key]))
    ) {
      target.checked = true;
      if (
        !(await this.ask(
          'Descartar cambios financieros',
          'Se restaurarán las seis conceptos originales. Sus otros cambios se conservarán. ¿Desea continuar?',
        ))
      )
        return;
      if (scope !== this.scope()) return;
      target.checked = false;
    }
    this.financial.set(enabled);
    for (const key of baseKeys) {
      if (enabled) this.personForm.controls[key].enable();
      else {
        this.personForm.controls[key].setValue(String(this.record()!.person![key]));
        this.personForm.controls[key].disable();
      }
    }
  }
  control(field: Field): FormControl {
    return this.caseForm.controls[field.key as keyof typeof this.caseForm.controls];
  }
  groupAllowed() {
    return ['Admin', 'Asistente', 'Asesor legal'].includes(this.session.profile().rol);
  }
  setGroupChoice(choice: 'none' | 'existing' | 'new') {
    if (this.blocked() || !this.groupAllowed()) return;
    this.groupChoice.set(choice);
    if (choice === 'existing' && !this.grupos().length) {
      this.api.grupos().subscribe({
        next: (groups) => this.grupos.set(groups),
        error: (error: unknown) => this.error.set(this.message(error)),
      });
    }
    this.existingGroupId.setValue(choice === 'existing' ? this.record()?.caso.grupoId ?? null : null);
    if (choice === 'new') this.grupo.enable();
    else {
      this.grupo.reset();
      this.grupo.disable();
    }
  }
  personControl(field: Field): FormControl {
    return this.personForm.controls[field.key as keyof typeof this.personForm.controls];
  }
  options(field: Field): Option[] {
    const data = this.record();
    if (!data?.catalogos || !(field.key in data.catalogos)) return [];
    const rows = data.catalogos[field.key as keyof Catalogs].map((c) => ({
      value: c.id,
      label: c.nombre,
    }));
    const current = data.caso[field.key as keyof CasoDto];
    if (typeof current === 'number' && !rows.some((row) => row.value === current))
      rows.push({ value: current, label: 'ID ' + current + ' (valor actual)' });
    return rows;
  }
  async requestSave() {
    const data = this.record(),
      scope = this.scope();
    if (!data || this.blocked() || this.resolveDialog || !this.hasChanges()) return;
    const form = data.person ? this.personForm : this.caseForm;
    form.markAllAsTouched();
    try {
      const payload = data.person
        ? personUpdate(this.personForm, data.person, this.financial())
        : caseUpdate(
            this.caseForm,
            data.caso,
            this.groupChoice() === 'existing' ? this.existingGroupId.value : null,
            this.groupChoice() === 'new'
              ? { codigo: this.grupo.controls.codigo.value.trim(), nombre: this.grupo.controls.nombre.value.trim() || null }
              : null,
          );
      if (data.person && changesBases(payload as DemandadoActualizacion, data.person)) {
        if (
          !(await this.ask(
            'Confirmar cambio financiero',
            'Al guardar, el servidor recalculará el monto de demanda, el saldo y el total a cobrar. Los nuevos resultados podrían diferir de los valores históricos. ¿Desea guardar estos cambios?',
          ))
        )
          return;
        // Do not use a stale confirmation if context or field values changed.
        if (
          scope !== this.scope() ||
          JSON.stringify(payload) !==
            JSON.stringify(personUpdate(this.personForm, data.person, this.financial()))
        )
          return;
      }
      if (scope !== this.scope() || !this.record() || this.blocked()) return;
      this.submitting.set(true);
      this.error.set('');
      this.server.set(null);
      const request: Observable<CasoDto | DemandadoDto> = data.person
        ? this.writes.demandado(data.person.id, payload as DemandadoActualizacion)
        : this.writes.caso(data.caso.id, payload as CasoActualizacion);
      this.activeWrite = request
        .pipe(
          takeUntilDestroyed(this.destroy),
          finalize(() => {
            if (scope === this.scope()) this.submitting.set(false);
          }),
        )
        .subscribe({
          next: (saved) => {
            if (scope !== this.scope()) return;
            if (
              saved.id !== (data.person?.id ?? data.caso.id) ||
              !validVersion(saved.version) ||
              (data.person
                ? (saved as DemandadoDto).casoId !== data.caso.id
                : (saved as CasoDto).sucursalId !== data.caso.sucursalId ||
                  (saved as CasoDto).grupoId !== data.caso.grupoId)
            ) {
              this.uncertain.set(true);
              this.error.set(
                'La respuesta no permite confirmar el guardado. Consulte los datos actuales.',
              );
              return;
            }
            const updated = {
              ...data,
              ...(data.person ? { person: saved as DemandadoDto } : { caso: saved as CasoDto }),
            };
            this.loaded.set({ scope, data: updated });
            this.populate(updated);
            this.success.set(true);
            void this.router.navigateByUrl(this.backUrl());
          },
          error: (e: unknown) => {
            if (scope !== this.scope()) return;
            if (e instanceof ApiError && e.status === 409) {
              this.conflict.set(true);
              this.error.set(
                'No se pudo guardar por un conflicto de versión o de integridad. Sus cambios locales se conservan. Consulte la información actual antes de continuar.',
              );
            } else if (!(e instanceof ApiError) || e.status === 0 || e.status >= 500) {
              this.uncertain.set(true);
              this.error.set(
                'No se pudo confirmar el resultado del guardado. Es posible que el servidor lo haya aplicado. Sus cambios se conservan; consulte los datos actuales antes de volver a guardar.',
              );
            } else this.error.set(this.message(e));
          },
        });
    } catch (e: unknown) {
      this.error.set(this.message(e));
    }
  }
  consultCurrent() {
    const original = this.record(),
      scope = this.scope();
    if (!original || this.submitting() || this.checking()) return;
    this.server.set(null);
    this.checking.set(true);
    const root = original.person
      ? this.api.demandado(original.person.id).pipe(
          switchMap((person) => {
            if (person.id !== original.person!.id || person.casoId !== original.caso.id)
              throw new Error('La relación del demandado cambió. Vuelva a la ficha.');
            return this.api
              .caso(original.caso.id)
              .pipe(map((caso) => ({ ...original, person, caso })));
          }),
        )
      : this.api.caso(original.caso.id).pipe(map((caso) => ({ ...original, caso })));
    this.activeRead = root
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => {
          if (scope === this.scope()) this.checking.set(false);
        }),
      )
      .subscribe({
        next: (current) => {
          if (scope !== this.scope()) return;
          if (
            current.caso.id !== original.caso.id ||
            (!scope.global && current.caso.sucursalId !== scope.user.sucursalId)
          ) {
            this.error.set('El expediente ya no está disponible para su sucursal.');
            return;
          }
          this.server.set(current);
        },
        error: (e: unknown) => {
          if (scope === this.scope()) this.error.set(this.message(e));
        },
      });
  }
  async useCurrent() {
    const current = this.server(),
      scope = this.scope();
    if (!current || this.submitting() || this.checking()) return;
    if (
      !(await this.ask(
        'Descartar y cargar datos actuales',
        'Se descartarán sus cambios locales y se cargará la información consultada del servidor. No se fusionarán los cambios. ¿Desea continuar?',
      ))
    )
      return;
    if (scope !== this.scope() || current !== this.server()) return;
    if (
      !validVersion(current.caso.version) ||
      (current.person && !validVersion(current.person.version))
    ) {
      this.error.set('La versión consultada no es válida.');
      return;
    }
    this.loaded.set({ scope, data: current });
    this.populate(current);
    this.server.set(null);
    this.conflict.set(false);
    this.uncertain.set(false);
    this.error.set('');
  }
  money(value: number | null | undefined) {
    return value == null
      ? 'Desconocido'
      : new Intl.NumberFormat('es-GT', { style: 'currency', currency: 'GTQ' }).format(value);
  }
  serverAmount(person: DemandadoDto, key: string) {
    return this.money(person[key as keyof DemandadoDto] as number | null);
  }
  serverCaseValue(caso: CasoDto, key: string) {
    const value = caso[key as keyof CasoDto];
    if (value == null && ['cancelado', 'transaccion', 'estadoId'].includes(key)) return 'Sin información';
    return value === null
      ? 'Sin dato'
      : typeof value === 'boolean'
        ? value
          ? 'Sí'
          : 'No'
        : String(value);
  }
}
