import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { ApiError } from '../../core/http/api-error';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { Session } from '../../core/services/session';
import { SucursalApi } from '../../core/services/sucursal-api';

@Component({
  imports: [ReactiveFormsModule, RouterLink, Loading, Message],
  templateUrl: './sucursal-form.html',
  styleUrl: './sucursal-form.scss',
})
export class SucursalFormComponent {
  readonly session = inject(Session);
  private readonly api = inject(SucursalApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroy = inject(DestroyRef);
  readonly id = Number(this.route.snapshot.paramMap.get('id')) || null;
  readonly editing = this.id !== null;
  readonly loading = signal(this.editing);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly form = new FormGroup({
    codigo: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(10)],
    }),
    nombre: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
  });
  readonly title = computed(() => (this.editing ? 'Editar sucursal' : 'Nueva sucursal'));
  readonly canEdit = computed(() => this.session.canWrite('sucursales'));

  constructor() {
    if (!this.editing) return;
    this.api
      .get(this.id!)
      .pipe(
        catchError((error: unknown) => {
          this.error.set(this.message(error, 'No se pudo cargar la sucursal.'));
          return of(null);
        }),
      )
      .subscribe((branch) => {
        if (branch) this.form.patchValue({ codigo: branch.codigo, nombre: branch.nombre });
        this.loading.set(false);
      });
    this.destroy.onDestroy(() => this.form.reset());
  }

  submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving() || !this.canEdit()) return;
    const value = this.form.getRawValue();
    const payload = {
      codigo: value.codigo.trim(),
      nombre: value.nombre.trim(),
    };
    if (!payload.codigo || !payload.nombre) {
      this.form.controls.codigo.updateValueAndValidity();
      this.form.controls.nombre.updateValueAndValidity();
      return;
    }
    this.saving.set(true);
    const request = this.editing ? this.api.update(this.id!, payload) : this.api.create(payload);
    request.subscribe({
      next: () => {
        this.saving.set(false);
        void this.router.navigate(['/sucursales']);
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.error.set(this.message(error, 'No se pudo guardar la sucursal.'));
      },
    });
  }

  private message(error: unknown, fallback: string) {
    return error instanceof ApiError ? error.message : fallback;
  }
}
