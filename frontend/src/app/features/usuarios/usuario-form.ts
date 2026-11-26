import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin, catchError, of } from 'rxjs';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { SucursalApi, SucursalDto } from '../../core/services/sucursal-api';
import { UsuarioDto, UsuariosApi, RolDto, UsuarioPayload } from '../../core/services/usuarios-api';
import { Message } from '../../components/message/message';
import { Loading } from '../../components/loading/loading';

@Component({
  imports: [ReactiveFormsModule, RouterLink, Message, Loading],
  templateUrl: './usuario-form.html',
  styleUrl: './usuario-form.scss',
})
export class UsuarioFormComponent {
  private readonly rolesSucursal = new Set([
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
  ]);
  readonly session = inject(Session);
  private readonly api = inject(UsuariosApi);
  private readonly sucursalesApi = inject(SucursalApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroy = inject(DestroyRef);
  readonly id = Number(this.route.snapshot.paramMap.get('id')) || null;
  readonly editing = this.id !== null;
  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly roles = signal<RolDto[]>([]);
  readonly sucursales = signal<SucursalDto[]>([]);
  readonly existing = signal<UsuarioDto | null>(null);
  readonly form = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(100)] }),
    correo: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email, Validators.maxLength(150)] }),
    contrasena: new FormControl('', {
      nonNullable: true,
      validators: [Validators.minLength(1), Validators.maxLength(72)],
    }),
    rolId: new FormControl<number | null>(null, [Validators.required, Validators.min(1)]),
    sucursalId: new FormControl<number | null>(null),
    activo: new FormControl(true, { nonNullable: true }),
  });
  readonly title = computed(() => (this.editing ? 'Editar usuario' : 'Nuevo usuario'));
  readonly canEdit = computed(() => this.session.admin() && !this.session.readOnly());

  constructor() {
    this.form.controls.rolId.valueChanges.subscribe(() => this.updateSucursalValidator());
    const userRequest = this.id === null ? of(null) : this.api.obtener(this.id);
    forkJoin({
      roles: this.api.roles(),
      sucursales: this.sucursalesApi.list(),
      user: userRequest,
    })
      .pipe(catchError((error: unknown) => {
        this.error.set(this.message(error, 'No se pudo cargar el formulario.'));
        return of(null);
      }))
      .subscribe((result) => {
        if (!result) {
          this.loading.set(false);
          return;
        }
        this.roles.set(result.roles);
        this.sucursales.set(result.sucursales);
        this.existing.set(result.user);
        if (result.user) {
          this.form.patchValue({
            nombre: result.user.nombre,
            correo: result.user.correo,
            rolId: result.user.rolId,
            sucursalId: result.user.sucursalId,
            activo: result.user.activo,
          });
        } else {
          this.form.controls.contrasena.addValidators(Validators.required);
          this.form.controls.contrasena.updateValueAndValidity();
        }
        this.updateSucursalValidator();
        this.loading.set(false);
      });
    this.destroy.onDestroy(() => this.form.reset());
  }

  private updateSucursalValidator() {
    const role = this.roles().find((item) => item.id === this.form.controls.rolId.value);
    const control = this.form.controls.sucursalId;
    control.setValidators(this.rolesSucursal.has(role?.nombre ?? '') ? [Validators.required] : []);
    control.updateValueAndValidity({ emitEvent: false });
  }

  submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving() || !this.canEdit()) return;
    const value = this.form.getRawValue();
    const payload: UsuarioPayload = {
      nombre: value.nombre.trim(),
      correo: value.correo.trim(),
      rolId: value.rolId!,
      sucursalId: value.sucursalId,
      activo: value.activo,
      ...(value.contrasena.trim() ? { contrasena: value.contrasena } : {}),
      ...(this.existing() ? { version: this.existing()!.version } : {}),
    };
    this.saving.set(true);
    const request = this.existing()
      ? this.api.actualizar(this.existing()!.id, payload)
      : this.api.crear(payload);
    request.subscribe({
      next: (user) => {
        this.saving.set(false);
        void this.router.navigate(['/usuarios'], {
          state: { usuariosSuccess: `Usuario ${user.nombre} guardado correctamente.` },
        });
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.error.set(this.message(error, 'No se pudo guardar el usuario.'));
      },
    });
  }

  private message(error: unknown, fallback: string) {
    return error instanceof ApiError ? error.message : fallback;
  }
}
