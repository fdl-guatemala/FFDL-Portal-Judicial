import {
  Component,
  DestroyRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, finalize, map, of, switchMap } from 'rxjs';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Session } from '../../../core/services/session';
import { RegistroApi } from '../../../core/services/registro-api';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { ApiError, isUncertainWrite } from '../../../core/http/api-error';
import { GrupoDto } from '../../../core/models/expediente-api';
import { RegistroCompleto, RegistroRespuesta } from '../../../core/models/registro-api';
import { Field, Option } from '../../../core/models/prototype';
import { PageHeader } from '../../../components/page-header/page-header';
import { FormField } from '../../../components/form-field/form-field';
import { Message } from '../../../components/message/message';
import { Loading } from '../../../components/loading/loading';
import { ConfirmDialog } from '../../../components/confirm-dialog/confirm-dialog';
import { DemandadoForm } from './demandado-form';
import { RegistroResultado } from './resultado';
import {
  caseForm,
  casePayload,
  defendantForm,
  defendantPayload,
  invalidarCartera,
  validarCartera,
  nonBlank,
} from './registro-form';
import { feature } from '../casos.config';

@Component({
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeader,
    FormField,
    Message,
    Loading,
    ConfirmDialog,
    DemandadoForm,
    RegistroResultado,
  ],
  templateUrl: './registro.html',
  styleUrl: './registro.scss',
  host: { class: 'registration-page' },
})
export class Registro {
  readonly session = inject(Session);
  private readonly api = inject(RegistroApi);
  private readonly catalogues = inject(RegistroCatalogos);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  readonly loading = signal(true);
  readonly catalogError = signal('');
  readonly options = signal<Record<string, Option[]>>({});
  readonly submitting = signal(false);
  readonly error = signal('');
  readonly uncertain = signal(false);
  readonly result = signal<RegistroRespuesta | null>(null);
  readonly review = signal<RegistroCompleto | null>(null);
  readonly groupChoice = signal<'none' | 'existing' | 'new'>('none');
  readonly groupMode = computed(() => this.groupChoice() === 'new');
  readonly existingGroupId = new FormControl<number | null>(null);
  readonly groups = signal<GrupoDto[]>([]);
  readonly discardMessage = signal('');
  private pendingDiscard: (() => void) | null = null;
  readonly discardDialog = viewChild.required<ConfirmDialog>('discardDialog');
  readonly allowed = computed(() => this.session.editor());
  readonly groupAllowed = computed(
    () =>
      this.allowed() && ['Admin', 'Asistente', 'Asesor legal'].includes(this.session.profile().rol),
  );
  readonly groupLinkAllowed = computed(
    () =>
      this.allowed() && ['Admin', 'Asistente', 'Asesor legal'].includes(this.session.profile().rol),
  );
  readonly caso = caseForm();
  private readonly retryCorrelativo = signal(0);
  private readonly sucursalSeleccionada = toSignal(this.caso.controls.sucursalId.valueChanges, {
    initialValue: this.caso.controls.sucursalId.value,
  });
  readonly sucursalDemandados = computed(() =>
    this.session.admin() ? this.sucursalSeleccionada() : this.session.profile().sucursalId,
  );
  private readonly solicitudCorrelativo = computed(() => {
    const perfil = this.session.profile();
    const id = this.session.admin() ? this.sucursalSeleccionada() : perfil.sucursalId;
    return this.allowed() &&
      !this.session.contextChanging() &&
      !this.result() &&
      this.options()['sucursalId']?.some((sucursal) => sucursal.value === id) &&
      id !== null
      ? { id, perfil, intento: this.retryCorrelativo() }
      : null;
  });
  private readonly respuestaCorrelativo = toSignal(
    toObservable(this.solicitudCorrelativo).pipe(
      switchMap((solicitud) =>
        solicitud
          ? this.api.siguienteCorrelativo(solicitud.id).pipe(
              map(({ siguiente }) => ({ solicitud, numero: siguiente, error: '' })),
              catchError((error: unknown) =>
                of({
                  solicitud,
                  numero: null,
                  error:
                    error instanceof ApiError && error.status === 409
                      ? 'Numeración agotada para esta sucursal.'
                      : 'No se pudo consultar el correlativo previsto.',
                }),
              ),
            )
          : of(null),
      ),
    ),
  );
  readonly correlativoPrevisto = computed(() => {
    const solicitud = this.solicitudCorrelativo();
    const respuesta = this.respuestaCorrelativo();
    if (!solicitud) return { numero: null, aviso: 'Seleccione una sucursal.', error: '' };
    if (respuesta?.solicitud !== solicitud)
      return { numero: null, aviso: 'Consultando correlativo…', error: '' };
    return { ...respuesta, aviso: 'El servidor confirma el número definitivo al guardar.' };
  });
  reintentarCorrelativo(): void {
    this.retryCorrelativo.update((intento) => intento + 1);
  }
  readonly grupo = new FormGroup({
    codigo: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, nonBlank, Validators.maxLength(30)],
    }),
    nombre: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(150)],
    }),
  });
  readonly demandados = new FormArray([defendantForm()]);
  readonly form = new FormGroup({
    caso: this.caso,
    grupo: this.grupo,
    demandados: this.demandados,
    grupoId: this.existingGroupId,
  });
  readonly generalFields = feature.fields
    .filter(
      (f) =>
        !['grupoId', 'actualizadoEn', 'version', 'correlativo'].includes(f.key) &&
        f.type !== 'checkbox',
    )
    .map((f) => (f.key === 'sucursalId' ? { ...f, required: true } : f));
  readonly flags = feature.fields.filter((f) => f.type === 'checkbox');
  constructor() {
    this.caso.controls.sucursalId.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      this.demandados.controls.forEach(invalidarCartera);
    });
    this.session.contextChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      this.demandados.controls.forEach(invalidarCartera);
      this.review.set(null);
    });
    this.grupo.disable();
    this.caso.controls.correlativo.disable();
    if (!this.session.admin()) {
      this.caso.controls.sucursalId.setValue(this.session.profile().sucursalId);
      this.caso.controls.sucursalId.disable();
    }
    this.loadCatalogues();
  }
  loadCatalogues(): void {
    if (!this.allowed() || (!this.session.admin() && this.session.profile().sucursalId === null)) {
      this.loading.set(false);
      this.catalogError.set('No tiene permisos o una sucursal autorizada para registrar.');
      return;
    }
    if (this.submitting()) return;
    this.loading.set(true);
    this.catalogError.set('');
    this.catalogues
      .load(this.session.admin(), this.session.profile().sucursalId)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (catalogos) => {
          const options: Record<string, Option[]> = {};
          for (const [key, rows] of Object.entries(catalogos)) {
            options[key] = rows.map((row) => ({ value: row.id, label: row.nombre }));
            const control = this.caso.controls[key as keyof typeof this.caso.controls];
            control.setValidators([
              ...(key === 'sucursalId' ? [Validators.required] : []),
              (c) =>
                c.value === null || rows.some((row) => row.id === c.value)
                  ? null
                  : { reference: true },
            ]);
            control.updateValueAndValidity();
          }
          this.options.set(options);
        },
        error: () =>
          this.catalogError.set(
            'No se pudieron cargar los catálogos autorizados. Sus datos se conservan; vuelva a consultar antes de guardar.',
          ),
      });
  }
  control(field: Field): FormControl {
    return this.caso.controls[field.key as keyof typeof this.caso.controls];
  }
  setGroup(enabled: boolean): void {
    this.setGroupChoice(enabled ? 'new' : 'none');
  }
  setGroupChoice(choice: 'none' | 'existing' | 'new'): void {
    if (this.submitting() || this.result() || this.review()) return;
    if (choice === 'new' && !this.groupAllowed()) return;
    if (choice === 'existing' && !this.groupLinkAllowed()) return;
    if (
      choice === 'none' &&
      (this.grupo.controls.codigo.value ||
        this.grupo.controls.nombre.value ||
        this.demandados.length > 1)
    ) {
      this.confirmDiscard(
        'Se eliminarán los datos del grupo y los demandados adicionales. Se conservará el primer demandado.',
        () => this.applyGroupChoice(choice),
      );
    } else this.applyGroupChoice(choice);
  }
  private applyGroupChoice(choice: 'none' | 'existing' | 'new'): void {
    this.groupChoice.set(choice);
    if (choice === 'existing' && !this.groups().length) {
      this.api.grupos().subscribe({
        next: (groups) => this.groups.set(groups),
        error: () => this.error.set('No se pudieron consultar los grupos disponibles.'),
      });
    }
    this.existingGroupId.reset();
    if (choice === 'new') this.grupo.enable();
    else {
      this.grupo.reset();
      this.grupo.disable();
    }
    if (choice === 'none') {
      while (this.demandados.length > 1) this.demandados.removeAt(this.demandados.length - 1);
    }
  }
  addDefendant(): void {
    if (
      this.groupMode() &&
      this.groupAllowed() &&
      !this.submitting() &&
      !this.review() &&
      !this.result()
    )
      this.demandados.push(defendantForm());
  }
  removeDefendant(index: number): void {
    if (
      index < 0 ||
      index >= this.demandados.length ||
      this.demandados.length <= 1 ||
      this.submitting() ||
      this.review() ||
      this.result()
    )
      return;
    this.confirmDiscard(
      `Se eliminará el demandado ${index + 1} y sus importes. Esta acción no puede deshacerse.`,
      () => this.demandados.removeAt(index),
    );
  }
  private confirmDiscard(message: string, action: () => void): void {
    this.pendingDiscard = action;
    this.discardMessage.set(message);
    this.discardDialog().open();
  }
  acceptDiscard(): void {
    this.pendingDiscard?.();
    this.pendingDiscard = null;
  }
  cancelDiscard(): void {
    this.pendingDiscard = null;
  }
  requestReview(): void {
    if (this.submitting() || this.result() || this.uncertain()) return;
    this.form.markAllAsTouched();
    if (!this.valid()) {
      this.error.set('Revise los campos obligatorios, importes y referencias antes de guardar.');
      return;
    }
    this.error.set('');
    this.review.set(this.payload());
    afterNextRender(() => document.getElementById('review-heading')?.focus(), {
      injector: this.injector,
    });
  }
  private valid(): boolean {
    const branch = this.session.admin()
      ? this.caso.controls.sucursalId.value
      : this.session.profile().sucursalId;
    this.demandados.controls.forEach((form) => validarCartera(form, branch));
    return (
      this.session.valid() &&
      !this.session.contextChanging() &&
      this.allowed() &&
      !this.loading() &&
      !this.catalogError() &&
      this.form.valid &&
      (this.groupChoice() === 'none'
        ? this.demandados.length === 1
        : this.groupChoice() === 'existing'
          ? this.groupLinkAllowed() && this.existingGroupId.value !== null
          : this.groupAllowed() && this.grupo.valid) &&
      this.demandados.length >= 1
    );
  }
  private payload(): RegistroCompleto {
    const branch = this.session.admin()
      ? this.caso.controls.sucursalId.value
      : this.session.profile().sucursalId;
    if (branch === null) throw new Error('Sucursal no autorizada.');
    const grupoNuevo = this.groupMode()
      ? {
          codigo: this.grupo.controls.codigo.value.trim(),
          nombre: this.grupo.controls.nombre.value.trim() || null,
        }
      : null;
    return {
      caso: casePayload(this.caso, branch),
      demandados: this.demandados.controls.map((form) => defendantPayload(form)),
      ...(this.groupChoice() === 'existing' && this.existingGroupId.value !== null
        ? { grupoId: this.existingGroupId.value }
        : grupoNuevo
          ? { grupo: grupoNuevo }
          : { grupo: null }),
    };
  }
  save(): void {
    if (this.submitting() || this.result() || this.uncertain() || !this.review()) return;
    if (!this.valid()) {
      this.review.set(null);
      this.error.set(
        'Revise los datos. Si consultó una asistencia, vuelva a consultarla o continúe manualmente.',
      );
      return;
    }
    const payload = this.payload();
    if (JSON.stringify(payload) !== JSON.stringify(this.review())) {
      this.review.set(null);
      this.error.set('Los datos cambiaron. Revise nuevamente antes de confirmar.');
      return;
    }
    this.submitting.set(true);
    this.error.set('');
    this.api
      .create(payload)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.submitting.set(false)),
      )
      .subscribe({
        next: (response) => {
          this.review.set(null);
          if (
            !response?.caso ||
            !Number.isInteger(response.caso.id) ||
            response.caso.id <= 0 ||
            response.caso.sucursalId !== payload.caso.sucursalId ||
            !Array.isArray(response.demandados) ||
            response.demandados.length !== payload.demandados.length
          ) {
            this.markUncertain(payload.caso.sucursalId);
            return;
          }
          this.result.set(response);
        },
        error: (failure: unknown) => {
          this.review.set(null);
          if (isUncertainWrite(failure)) {
            this.markUncertain(payload.caso.sucursalId);
          } else if (
            failure instanceof ApiError &&
            failure.status === 409 &&
            payload.demandados.some((d) => !!d.procedenciaCartera)
          ) {
            this.demandados.controls.forEach(invalidarCartera);
            this.error.set(
              'No se pudo confirmar la procedencia o hubo un conflicto. La publicación pudo cambiar. Consulte nuevamente las asistencias antes de guardar, o continúe manualmente. Sus datos se conservan.',
            );
          } else
            this.error.set(
              failure instanceof ApiError
                ? failure.message
                : 'No fue posible completar el registro. Sus datos se conservan.',
            );
        },
      });
  }

  private markUncertain(sucursalId: number): void {
    this.uncertain.set(true);
    this.error.set(
      `No se pudo confirmar el resultado. El expediente podría haberse creado. Revise los expedientes recientes de la sucursal ${sucursalId} antes de intentar nuevamente.`,
    );
  }
}
