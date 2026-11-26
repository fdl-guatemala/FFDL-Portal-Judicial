import { Component, DestroyRef, inject, signal } from '@angular/core';
import { NgOptimizedImage } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize, map } from 'rxjs';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { Session } from '../../core/services/session';
import { ApiError } from '../../core/http/api-error';
import { FormField } from '../../components/form-field/form-field';
import { Message } from '../../components/message/message';

@Component({
  imports: [ReactiveFormsModule, NgOptimizedImage, FormField, Message],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  readonly session = inject(Session);
  private readonly destroyRef = inject(DestroyRef);
  readonly error = signal('');
  readonly loading = signal(false);
  readonly expired = toSignal(
    this.route.queryParamMap.pipe(map((params) => params.get('reason') === 'expired')),
    { initialValue: false },
  );
  readonly form = new FormGroup({
    mantenerSesion: new FormControl(false, { nonNullable: true }),
    correo: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email, Validators.maxLength(150)],
    }),
    contrasena: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(72)],
    }),
  });

  retryRecovery(): void {
    this.session.retryRecovery(this.route.snapshot.queryParamMap.get('returnUrl'));
  }

  submit() {
    if (this.loading() || this.session.logoutPending()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Revise el correo y la contraseña.');
      return;
    }
    this.error.set('');
    this.loading.set(true);
    this.session
      .login(this.form.getRawValue())
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.loading.set(false);
          this.form.controls.contrasena.reset();
        }),
      )
      .subscribe({
        next: () =>
          void this.router.navigateByUrl(
            this.session.destination(this.route.snapshot.queryParamMap.get('returnUrl')),
            { replaceUrl: true },
          ),
        error: (error: unknown) =>
          this.error.set(
            error instanceof ApiError
              ? error.status === 401
                ? 'Correo o contraseña incorrectos.'
                : error.status === 0
                  ? 'No se pudo conectar. Comprueba tu conexión e intenta nuevamente.'
                  : error.status === 403
                    ? 'No fue posible iniciar sesión. Verifica tus credenciales e intenta nuevamente.'
                    : 'No fue posible iniciar sesión. Intenta nuevamente más tarde.'
              : 'No fue posible iniciar sesión. Intente nuevamente.',
          ),
      });
  }
}
