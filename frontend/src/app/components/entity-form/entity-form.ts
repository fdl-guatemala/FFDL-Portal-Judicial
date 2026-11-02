import { Component, computed, inject, signal, viewChild } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { Feature, Field, Option, Value } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../page-header/page-header';
import { FormField } from '../form-field/form-field';
import { FormActions } from '../form-actions/form-actions';
import { ConfirmDialog } from '../confirm-dialog/confirm-dialog';
import { Message } from '../message/message';
@Component({
  imports: [ReactiveFormsModule, PageHeader, FormField, FormActions, ConfirmDialog, Message],
  template: `
    <app-page-header
      [title]="(id ? 'Editar ' : 'Crear ') + feature.singular"
      description="Operación simulada. Los cambios se perderán al recargar."
    />
    @if (allowed()) {
      <app-message [text]="error()" [error]="true" />
      @if (feature.key === 'usuarios') {
        <p>
          La contraseña se usa únicamente para validar la interfaz y se descarta al guardar. No
          ingrese credenciales reales.
        </p>
      }
      @if (feature.key === 'documentos') {
        <label for="demo-file">Seleccionar archivo (solo metadatos)</label
        ><input id="demo-file" type="file" (change)="fileSelected($event)" />
        <p>El archivo no se sube ni se almacena. Visualización y descarga pendientes de integración.</p>
      }
      <form [formGroup]="form" (ngSubmit)="requestSave()" novalidate>
        <div class="form-grid">
          @for (f of editableFields; track f.key) {
            <app-form-field [field]="f" [control]="form.controls[f.key]" [options]="options(f)" />
          }
        </div>
        <app-form-actions [cancelLink]="'/' + feature.key" />
      </form>
      <app-confirm-dialog (confirmed)="save()" />
    } @else {
      <app-message
        text="Registro inexistente, fuera de su sucursal o sin permiso de escritura para el perfil seleccionado."
        [error]="true"
      />
    }
  `,
})
export class EntityForm {
  readonly store = inject(MockStore);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly feature = this.route.snapshot.data['feature'] as Feature;
  readonly id = Number(this.route.snapshot.paramMap.get('id')) || undefined;
  readonly existing = this.id ? this.store.find(this.feature.key, this.id) : undefined;
  readonly editableFields = this.feature.fields.filter((f) => !f.readonly);
  readonly error = signal('');
  readonly confirm = viewChild(ConfirmDialog);
  readonly allowed = computed(
    () =>
      this.store.canWrite(this.feature.key, !this.id) &&
      (!this.id || !!this.store.find(this.feature.key, this.id)),
  );
  readonly form = new FormGroup(this.createControls());
  private readonly changes = toSignal(this.form.valueChanges, { initialValue: this.form.value });
  private createControls() {
    const controls: Record<string, FormControl<Value>> = {};
    for (const f of this.editableFields) {
      const validators: ValidatorFn[] = [];
      if (f.required)
        validators.push(Validators.required, (c) =>
          typeof c.value === 'string' && !c.value.trim() ? { required: true } : null,
        );
      if (f.max) validators.push(Validators.maxLength(f.max));
      if (f.min !== undefined) validators.push(Validators.min(f.min));
      if (f.type === 'email') validators.push(Validators.email);
      if (f.type === 'number')
        validators.push((c) =>
          c.value === null ||
          c.value === '' ||
          (f.step === 1
            ? Number.isInteger(Number(c.value))
            : /^-?\d{1,10}(\.\d{1,2})?$/.test(String(c.value)))
            ? null
            : { [f.step === 1 ? 'integer' : 'money']: true },
        );
      let value: Value = this.existing?.[f.key] ?? (f.type === 'checkbox' ? false : null);
      if (f.key === 'casoId' && !this.id)
        value = Number(this.route.snapshot.queryParamMap.get('casoId')) || null;
      if (f.key === 'demandadoId' && !this.id)
        value = Number(this.route.snapshot.queryParamMap.get('demandadoId')) || null;
      if (f.key === 'sucursalId' && !this.store.session.global())
        value = this.store.session.profile().sucursalId;
      controls[f.key] = new FormControl<Value>(value, validators);
    }
    return controls;
  }
  options(field: Field): Option[] {
    const current = this.changes();
    if (!field.relation) return [];
    return this.store
      .list(field.relation)
      .filter((r) =>
        field.relation === 'demandados'
          ? r['casoId'] === current['casoId']
          : field.key === 'sucursalId' &&
              this.feature.key === 'casos' &&
              !this.store.session.global()
            ? r.id === this.store.session.profile().sucursalId
            : true,
      )
      .map((r) => ({ value: r.id, label: this.store.label(field.relation!, r.id) }));
  }
  requestSave() {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Revise los campos indicados antes de guardar.');
      return;
    }
    this.error.set('');
    this.confirm()?.open();
  }
  save() {
    if (!this.allowed() || this.form.invalid) return;
    try {
      const value = this.form.getRawValue();
      const saved = this.store.save(this.feature.key, value, this.id);
      this.form.controls['contrasena']?.reset();
      void this.router.navigate(['/', this.feature.key, saved.id]);
    } catch (error: unknown) {
      this.error.set(
        error instanceof Error ? error.message : 'No fue posible simular el guardado.',
      );
    }
  }
  fileSelected(event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (file)
      this.form.patchValue({
        nombre: file.name,
        ruta: `simulado/${file.name}`,
        tipo: file.type || 'application/octet-stream',
        tamanoBytes: file.size,
      });
  }
}
