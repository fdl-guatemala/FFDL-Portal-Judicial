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
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Session } from '../../../core/services/session';
import { RegistroApi } from '../../../core/services/registro-api';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { ApiError } from '../../../core/http/api-error';
import { RegistroCompleto, RegistroRespuesta } from '../../../core/models/registro-api';
import { Field, Option } from '../../../core/models/prototype';
import { PageHeader } from '../../../components/page-header/page-header';
import { FormField } from '../../../components/form-field/form-field';
import { Message } from '../../../components/message/message';
import { Loading } from '../../../components/loading/loading';
import { ConfirmDialog } from '../../../components/confirm-dialog/confirm-dialog';
import { DemandadoForm } from './demandado-form';
import { RegistroResultado } from './resultado';
import { caseForm, casePayload, defendantForm, defendantPayload, nonBlank } from './registro-form';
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
  readonly groupMode = signal(false);
  readonly discardMessage = signal('');
  private pendingDiscard: (() => void) | null = null;
  readonly discardDialog = viewChild.required<ConfirmDialog>('discardDialog');
  readonly allowed = computed(() => this.session.editor());
  readonly groupAllowed = computed(
    () =>
      this.allowed() && ['Admin', 'Asistente', 'Asesor legal'].includes(this.session.profile().rol),
  );
  readonly caso = caseForm();
  readonly grupo = new FormGroup({
    codigo: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, nonBlank, Validators.maxLength(30)],
    }),
    nombre: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, nonBlank, Validators.maxLength(150)],
    }),
  });
  readonly demandados = new FormArray([defendantForm()]);
  readonly form = new FormGroup({
    caso: this.caso,
    grupo: this.grupo,
    demandados: this.demandados,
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
    this.grupo.disable();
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
        next: (data) => {
          const options: Record<string, Option[]> = {};
          for (const [key, rows] of Object.entries(data)) {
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
    if (this.submitting() || this.result() || this.review() || (enabled && !this.groupAllowed()))
      return;
    if (enabled) {
      this.groupMode.set(true);
      this.grupo.enable();
      return;
    }
    if (
      this.grupo.controls.codigo.value ||
      this.grupo.controls.nombre.value ||
      this.demandados.length > 1
    ) {
      this.confirmDiscard(
        'Se eliminarán los datos del grupo y los demandados adicionales. Se conservará el primer demandado.',
        () => this.clearGroup(),
      );
    } else this.clearGroup();
  }
  groupChanged(event: Event): void {
    const checkbox = event.target as HTMLInputElement;
    this.setGroup(checkbox.checked);
    checkbox.checked = this.groupMode();
  }
  private clearGroup(): void {
    while (this.demandados.length > 1) this.demandados.removeAt(this.demandados.length - 1);
    this.grupo.reset();
    this.grupo.disable();
    this.groupMode.set(false);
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
    return (
      this.session.valid() &&
      this.allowed() &&
      !this.loading() &&
      !this.catalogError() &&
      this.form.valid &&
      (!this.groupMode() ? this.demandados.length === 1 : this.groupAllowed()) &&
      this.demandados.length >= 1
    );
  }
  private payload(): RegistroCompleto {
    const branch = this.session.admin()
      ? this.caso.controls.sucursalId.value
      : this.session.profile().sucursalId;
    if (branch === null) throw new Error('Sucursal no autorizada.');
    return {
      caso: casePayload(this.caso, branch),
      grupo: this.groupMode()
        ? {
            codigo: this.grupo.controls.codigo.value.trim(),
            nombre: this.grupo.controls.nombre.value.trim(),
          }
        : null,
      demandados: this.demandados.controls.map((form) => defendantPayload(form)),
    };
  }
  save(): void {
    if (this.submitting() || this.result() || this.uncertain() || !this.review() || !this.valid())
      return;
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
          this.result.set(response);
          this.review.set(null);
        },
        error: (failure: unknown) => {
          this.review.set(null);
          if (failure instanceof ApiError && failure.status === 0) {
            this.uncertain.set(true);
            this.error.set(
              `No se pudo confirmar el resultado. El expediente podría haberse creado. Revise los expedientes recientes de la sucursal ${payload.caso.sucursalId} antes de intentar nuevamente.`,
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
}
