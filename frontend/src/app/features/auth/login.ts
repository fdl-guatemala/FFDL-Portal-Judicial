import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { PageHeader } from '../../components/page-header/page-header';
import { FormField } from '../../components/form-field/form-field';
import { Message } from '../../components/message/message';
@Component({
  imports: [ReactiveFormsModule, PageHeader, FormField, Message],
  template: `
    <app-page-header
      title="Inicio de sesión"
      description="Acceso simulado al prototipo. Use datos de ejemplo; no ingrese credenciales reales."
    />
    <app-message [text]="error()" [error]="true" />
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <app-form-field
        [field]="{ key: 'correo', label: 'Correo', type: 'email', required: true, max: 150 }"
        [control]="form.controls.correo"
      />
      <app-form-field
        [field]="{
          key: 'contrasena',
          label: 'Contraseña',
          type: 'password',
          required: true,
          max: 72,
        }"
        [control]="form.controls.contrasena"
      />
      <button type="submit">Entrar en demostración</button>
    </form>
    <p>
      Se valida únicamente el formato. No se verifica identidad ni se generan tokens. La contraseña
      se descarta al continuar.
    </p>
  `,
})
export class Login {
  private readonly router = inject(Router);
  readonly error = signal('');
  readonly form = new FormGroup({
    correo: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email, Validators.maxLength(150)],
    }),
    contrasena: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(72)],
    }),
  });
  submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Revise el correo y la contraseña.');
      return;
    }
    this.form.reset();
    void this.router.navigate(['/dashboard']);
  }
}
