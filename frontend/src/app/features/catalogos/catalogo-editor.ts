import { Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ActivatedRoute, Router } from '@angular/router';
import { apiUrl, API_BASE_URL } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { CatalogosHeader } from './catalogos-header';
import { Message } from '../../components/message/message';

type CatalogType = 'oficiales' | 'tipos-juicio' | 'tipos-garantia';

const catalogInfo: Record<
  CatalogType,
  { label: string; singular: string; endpoint: string; max: number }
> = {
  oficiales: { label: 'Oficiales', singular: 'oficial', endpoint: 'oficiales', max: 100 },
  'tipos-juicio': {
    label: 'Tipos de juicio',
    singular: 'tipo de juicio',
    endpoint: 'tiposJuicio',
    max: 80,
  },
  'tipos-garantia': {
    label: 'Tipos de garantía',
    singular: 'tipo de garantía',
    endpoint: 'tiposGarantia',
    max: 80,
  },
};

@Component({
  imports: [CatalogosHeader, Message],
  template: `
    <app-catalogos-header [active]="path()" />
    <section class="form-card" aria-labelledby="editor-title">
      <h2 id="editor-title">Nuevo {{ info().singular }}</h2>
      <p class="intro">Registre un nombre para agregarlo al catálogo judicial.</p>
      @if (error()) {
        <app-message [text]="error()" [error]="true" />
      }
      @if (success()) {
        <p class="success" role="status">{{ success() }}</p>
      }
      <form (submit)="save($event)" novalidate>
        <label for="nombre">Nombre <span aria-hidden="true">*</span></label>
        <input
          id="nombre"
          name="nombre"
          type="text"
          [attr.maxlength]="info().max"
          [value]="name()"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? 'nombre-error' : null"
          (input)="name.set(value($event))"
          required
          autofocus
        />
        @if (invalid()) {
          <p id="nombre-error" class="field-error" role="alert">
            Ingrese un nombre válido.
          </p>
        }
        <div class="form-actions">
          <a class="secondary" [href]="path()">Cancelar</a>
          <button class="primary" type="submit" [disabled]="saving()">
            {{ saving() ? 'Guardando…' : 'Guardar' }}
          </button>
        </div>
      </form>
    </section>
  `,
  styles: `
    :host { display: block; color: #00234b; }
    .form-card {
      max-width: 720px;
      padding: 22px;
      border: 1px solid #dbe5f2;
      border-radius: 12px;
      background: #fff;
    }
    h2 { margin: 0; font-size: 20px; line-height: 1.3; }
    .intro { margin: 8px 0 22px; color: #526581; font-size: 13px; }
    label {
      display: block;
      margin-bottom: 6px;
      color: #526581;
      font-size: 13px;
      font-weight: 600;
    }
    input {
      width: 100%;
      min-height: 42px;
      box-sizing: border-box;
      border: 1px solid #dbe5f2;
      border-radius: 7px;
      background: #f5f7fb;
      color: #00234b;
      padding: 9px 12px;
      font-size: 13px;
    }
    input:focus-visible, button:focus-visible, a:focus-visible {
      outline: 3px solid #285e9a;
      outline-offset: 2px;
    }
    .field-error { margin: 6px 0 0; color: #8c2020; font-size: 12px; }
    .success { color: #23613b; font-size: 13px; }
    .form-actions {
      display: flex;
      justify-content: flex-end;
      gap: 10px;
      margin-top: 24px;
    }
    .primary, .secondary {
      display: inline-flex;
      align-items: center;
      min-height: 40px;
      box-sizing: border-box;
      padding: 10px 16px;
      border-radius: 7px;
      font-size: 12px;
      font-weight: 600;
      text-decoration: none;
    }
    .primary { border: 0; background: #00234b; color: #fff; cursor: pointer; }
    .primary:disabled { background: #91a0b2; cursor: default; }
    .secondary { border: 1px solid #dbe5f2; color: #00234b; background: #fff; }
    @media (max-width: 600px) {
      .form-card { padding: 16px; }
      .form-actions { justify-content: stretch; }
      .primary, .secondary { flex: 1; justify-content: center; }
    }
  `,
})
export class CatalogoEditor {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  readonly session = inject(Session);
  readonly name = signal('');
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly type = computed(() => {
    const value = this.route.snapshot.data['catalog'] as CatalogType | undefined;
    return value && value in catalogInfo ? value : 'oficiales';
  });
  readonly info = computed(() => catalogInfo[this.type()]);
  readonly path = computed(() => '/' + this.type());
  readonly invalid = computed(
    () => !this.name().trim() || this.name().trim().length > this.info().max,
  );

  value(event: Event) {
    return (event.target as HTMLInputElement).value;
  }

  save(event: Event) {
    event.preventDefault();
    if (this.saving()) return;
    const name = this.name().trim();
    if (!name || name.length > this.info().max) {
      this.error.set('Ingrese un nombre válido.');
      return;
    }
    if (!this.session.canWrite(this.type(), true)) {
      this.error.set('No tiene permiso para crear registros en este catálogo.');
      return;
    }
    this.error.set('');
    this.success.set('');
    this.saving.set(true);
    this.http
      .post(apiUrl(this.base, this.info().endpoint), { nombre: name })
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.success.set('Registro creado correctamente.');
          void this.router.navigateByUrl(this.path());
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.error.set(
            error instanceof ApiError
              ? error.message
              : 'No se pudo crear el registro. Intente nuevamente.',
          );
        },
      });
  }
}
