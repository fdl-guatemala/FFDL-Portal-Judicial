import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { ActuacionActualizacion, ActuacionLectura } from '../../core/models/actuaciones-api';
import { CasoReferencia, DemandadoReferencia } from './actuaciones-consulta';
import { ActuacionesApi } from '../../core/services/actuaciones-api';
import { Session } from '../../core/services/session';
import { ApiError } from '../../core/http/api-error';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { FormField } from '../../components/form-field/form-field';
import { Field } from '../../core/models/prototype';
import { actuacionForm, validDate, validId, validVersion } from './actuacion-form';

export interface ActuacionContexto {
  caso: CasoReferencia;
  person: DemandadoReferencia | null;
  people: DemandadoReferencia[] | null;
  actuacionId?: number;
  originalActuacion?: ActuacionLectura;
}

@Component({
  selector: 'app-actuacion-editor',
  imports: [ReactiveFormsModule, ConfirmDialog, Loading, Message, FormField],
  templateUrl: './actuacion-editor.html',
  styleUrl: './actuacion-editor.scss',
  host: { '(window:beforeunload)': 'beforeUnload($event)', '[class.page]': 'page()' },
})
export class ActuacionEditor {
  readonly context = input.required<ActuacionContexto>();
  readonly page = input(false);
  readonly individualMode = signal(false);
  readonly saved = output<ActuacionLectura>();
  readonly closed = output();
  readonly review = output();
  private readonly api = inject(ActuacionesApi);
  readonly session = inject(Session);
  private readonly destroy = inject(DestroyRef);
  readonly form = actuacionForm();
  readonly dateField: Field = { key: 'fecha', label: 'Fecha', type: 'date', required: true };
  readonly descriptionField: Field = {
    key: 'descripcion',
    label: 'Descripción',
    type: 'textarea',
    required: true,
  };
  readonly pageDateField: Field = { ...this.dateField, label: 'Fecha de actuación' };
  readonly pageDescriptionField: Field = {
    ...this.descriptionField,
    label: 'Descripción de la actuación',
  };
  readonly loading = signal(false);
  readonly submitting = signal(false);
  readonly checking = signal(false);
  readonly conflict = signal(false);
  readonly uncertain = signal(false);
  readonly success = signal(false);
  readonly error = signal('');
  readonly original = signal<ActuacionLectura | null>(null);
  readonly current = signal<ActuacionLectura | null>(null);
  readonly confirm = viewChild.required<ConfirmDialog>('confirm');
  readonly dialogTitle = signal('');
  readonly dialogMessage = signal('');
  readonly scope = computed(() => ({
    context: this.context(),
    user: this.session.profile(),
    allowed: this.session.canWrite('actuaciones'),
    global: this.session.global(),
  }));
  private readonly initialized = signal<ReturnType<typeof this.scope> | null>(null);
  readonly available = computed(() => {
    const s = this.scope(),
      c = s.context;
    return (
      this.initialized() === s &&
      s.allowed &&
      validId(c.caso.id) &&
      (s.global || c.caso.sucursalId === s.user.sucursalId) &&
      (!c.person || (validId(c.person.id) && c.person.casoId === c.caso.id))
    );
  });
  readonly blocked = computed(
    () =>
      !this.available() ||
      this.loading() ||
      this.submitting() ||
      this.checking() ||
      this.conflict() ||
      this.uncertain() ||
      this.success() ||
      (this.context().actuacionId !== undefined && !this.original()),
  );
  private initialValues = '';
  private read?: Subscription;
  private write?: Subscription;
  private resolveDialog: ((accepted: boolean) => void) | null = null;

  constructor() {
    const element: ElementRef<HTMLElement> = inject(ElementRef);
    afterNextRender(() =>
      element.nativeElement.querySelector<HTMLElement>('#actuation-editor-title')?.focus(),
    );
    effect(() => {
      const s = this.scope();
      this.read?.unsubscribe();
      this.write?.unsubscribe();
      this.answer(false);
      this.form.reset();
      this.original.set(null);
      this.current.set(null);
      this.error.set('');
      this.conflict.set(false);
      this.uncertain.set(false);
      this.success.set(false);
      this.submitting.set(false);
      this.checking.set(false);
      this.loading.set(false);
      this.initialValues = '';
      this.individualMode.set(false);
      this.initialized.set(s);
      // Read scope directly: never let a new identity inherit the previous draft.
      const c = s.context;
      if (
        !s.allowed ||
        !validId(c.caso.id) ||
        (!s.global && c.caso.sucursalId !== s.user.sucursalId) ||
        (c.person && c.person.casoId !== c.caso.id)
      )
        return;
      this.form.controls.demandadoId.setValue(c.person?.id ?? null);
      this.initialValues = this.values();
      if (c.actuacionId !== undefined) {
        if (c.originalActuacion) this.acceptOriginal(c.originalActuacion, c.actuacionId);
        else this.loadOriginal(c.actuacionId, s);
      }
    });
    this.destroy.onDestroy(() => {
      this.read?.unsubscribe();
      this.write?.unsubscribe();
      this.answer(false);
      this.form.reset();
      this.original.set(null);
      this.current.set(null);
      this.initialValues = '';
    });
  }
  private values() {
    return JSON.stringify(this.form.getRawValue());
  }
  hasChanges() {
    return (
      this.available() &&
      !!this.initialValues &&
      (this.values() !== this.initialValues ||
        (!this.context().actuacionId && this.individualMode()))
    );
  }
  private matches(a: ActuacionLectura, id?: number) {
    const c = this.context();
    return (
      !!a &&
      validId(a.id) &&
      (id === undefined || a.id === id) &&
      a.casoId === c.caso.id &&
      (a.demandadoId === null || validId(a.demandadoId)) &&
      (!c.person || a.demandadoId === null || a.demandadoId === c.person.id) &&
      validVersion(a.version) &&
      typeof a.fecha === 'string' &&
      validDate(a.fecha) &&
      typeof a.descripcion === 'string' &&
      !!a.descripcion.trim()
    );
  }
  private loadOriginal(id: number, scope: ReturnType<typeof this.scope>) {
    if (!validId(id)) {
      this.error.set('Identificador de actuación inválido.');
      return;
    }
    this.loading.set(true);
    this.read = this.api.obtener(id).subscribe({
      next: (a) => {
        if (scope !== this.scope()) return;
        this.loading.set(false);
        this.acceptOriginal(a, id);
      },
      error: (e: unknown) => {
        if (scope === this.scope()) {
          this.loading.set(false);
          this.error.set(this.message(e));
        }
      },
    });
  }
  private acceptOriginal(a: ActuacionLectura, id: number) {
    if (!this.matches(a, id)) {
      this.error.set('La actuación no corresponde a esta ficha o su respuesta no es válida.');
      return;
    }
    this.original.set(a);
    this.populate(a);
  }
  setIndividual(individual: boolean) {
    if (this.blocked() || this.context().actuacionId || this.context().person) return;
    this.individualMode.set(individual);
    this.form.controls.demandadoId.setValue(null);
    this.form.markAsDirty();
  }
  private populate(a: ActuacionLectura) {
    this.form.setValue({ fecha: a.fecha, descripcion: a.descripcion, demandadoId: a.demandadoId });
    this.initialValues = this.values();
    this.form.markAsPristine();
  }
  private payload(): ActuacionActualizacion {
    if (!this.available() || this.form.invalid)
      throw new Error('Revise la fecha y la descripción obligatorias.');
    const c = this.context(),
      a = this.original(),
      value = this.form.getRawValue();
    const demandadoId = a
      ? a.demandadoId
      : c.person
        ? c.person.id
        : this.page() && !this.individualMode()
          ? null
          : value.demandadoId;
    if (!a && this.page() && this.individualMode() && demandadoId === null)
      throw new Error('Seleccione un demandado del expediente.');
    if (
      demandadoId !== null &&
      (!validId(demandadoId) ||
        (!a && !c.person && !c.people?.some((p) => p.id === demandadoId && p.casoId === c.caso.id)))
    )
      throw new Error('Seleccione un demandado del expediente.');
    return {
      casoId: a?.casoId ?? c.caso.id,
      demandadoId,
      fecha: value.fecha,
      descripcion: value.descripcion,
      version: a?.version ?? 0,
    };
  }
  async requestSave() {
    if (this.blocked() || this.resolveDialog || (this.original() && !this.hasChanges())) return;
    this.form.markAllAsTouched();
    const scope = this.scope();
    try {
      const payload = this.payload(),
        a = this.original();
      const warning =
        a?.demandadoId === null && this.context().person
          ? ' Es una actuación general: el cambio afectará al historial general y a todas las fichas donde aparezca.'
          : '';
      if (
        !(await this.ask(
          a ? 'Confirmar edición de actuación' : 'Confirmar registro de actuación',
          'Se guardará la actuación en el expediente ' +
            this.context().caso.correlativo +
            (payload.demandadoId === null
              ? ', con alcance general.'
              : ', para el demandado ID ' + payload.demandadoId + '.') +
            warning,
        ))
      )
        return;
      if (
        scope !== this.scope() ||
        this.blocked() ||
        JSON.stringify(payload) !== JSON.stringify(this.payload())
      )
        return;
      this.submitting.set(true);
      this.error.set('');
      this.current.set(null);
      const request = a ? this.api.actualizar(a.id, payload) : this.api.crear(payload);
      this.write = request.subscribe({
        next: (saved) => {
          if (scope !== this.scope()) return;
          this.submitting.set(false);
          if (
            !this.matches(saved, a?.id) ||
            saved.demandadoId !== payload.demandadoId ||
            saved.fecha !== payload.fecha ||
            saved.descripcion !== payload.descripcion ||
            !validId(saved.usuarioId ?? 0) ||
            (a ? saved.usuarioId !== a.usuarioId : saved.usuarioId !== scope.user.id)
          ) {
            this.markUncertain();
            return;
          }
          this.success.set(true);
          this.form.markAsPristine();
          this.initialValues = this.values();
          this.saved.emit(saved);
        },
        error: (e: unknown) => {
          if (scope !== this.scope()) return;
          this.submitting.set(false);
          if (e instanceof ApiError && e.status === 409) {
            this.conflict.set(true);
            this.error.set(
              'Conflicto de versión, bloqueo o integridad. El borrador se conserva. Revise los datos actuales antes de continuar.',
            );
          } else if (!(e instanceof ApiError) || e.status === 0 || e.status >= 500)
            this.markUncertain();
          else this.error.set(this.message(e));
        },
      });
    } catch (e: unknown) {
      this.error.set(e instanceof Error ? e.message : 'Revise los datos.');
    }
  }
  private markUncertain() {
    this.uncertain.set(true);
    this.error.set(
      'Resultado incierto: el servidor podría haber guardado la operación. Su borrador se conserva. Revise el historial; no se reenviará la solicitud. Una coincidencia de fecha y descripción no confirma el guardado.',
    );
  }
  consultCurrent() {
    const a = this.original(),
      scope = this.scope();
    if (!a || !this.available() || this.submitting() || this.checking()) return;
    this.current.set(null);
    this.checking.set(true);
    this.read = this.api.obtener(a.id).subscribe({
      next: (value) => {
        if (scope !== this.scope()) return;
        this.checking.set(false);
        if (!this.matches(value, a.id) || value.demandadoId !== a.demandadoId) {
          this.error.set(
            'La actuación cambió de asociación o ya no corresponde a esta ficha. No se cargará en el borrador.',
          );
          return;
        }
        this.current.set(value);
      },
      error: (e: unknown) => {
        if (scope === this.scope()) {
          this.checking.set(false);
          this.error.set(this.message(e));
        }
      },
    });
  }
  async useCurrent() {
    const a = this.current(),
      scope = this.scope();
    if (!a || !this.available() || this.submitting() || this.checking()) return;
    if (
      !(await this.ask(
        'Descartar borrador y cargar datos actuales',
        'Se descartarán sus cambios y se cargará la instantánea consultada. No se fusionarán versiones.',
      ))
    )
      return;
    if (scope !== this.scope() || a !== this.current()) return;
    this.original.set(a);
    this.populate(a);
    this.current.set(null);
    this.conflict.set(false);
    this.uncertain.set(false);
    this.error.set('');
  }
  private message(e: unknown) {
    return e instanceof ApiError ? e.message : 'No se pudo consultar la actuación.';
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
    if (!this.available() || this.success()) return true;
    if (this.submitting()) {
      this.error.set('Espere la respuesta antes de salir.');
      return false;
    }
    if (!this.hasChanges() && !this.uncertain()) return true;
    return this.ask(
      'Descartar borrador',
      'Se descartarán los cambios locales. Salir no revierte una operación que el servidor haya recibido. ¿Desea continuar?',
    );
  }
  async cancel() {
    if (await this.canLeave()) this.closed.emit();
  }
  beforeUnload(event: BeforeUnloadEvent) {
    if (
      this.available() &&
      !this.success() &&
      (this.hasChanges() || this.submitting() || this.uncertain())
    ) {
      event.preventDefault();
      event.returnValue = '';
    }
  }
}
