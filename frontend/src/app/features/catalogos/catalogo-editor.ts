import { Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiUrl, API_BASE_URL } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { CatalogosHeader } from './catalogos-header';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { toObservable, toSignal, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, finalize, switchMap } from 'rxjs';
import { Message } from '../../components/message/message';

type CatalogType =
  | 'oficiales'
  | 'tipos-juicio'
  | 'tipos-garantia'
  | 'juzgados'
  | 'categorias-documentos';

const catalogInfo: Record<
  CatalogType,
  { label: string; singular: string; endpoint: string; max: number }
> = {
  juzgados: { label: 'Juzgados', singular: 'juzgado', endpoint: 'juzgados', max: 150 },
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
  'categorias-documentos': {
    label: 'Categorías de documento',
    singular: 'categoría de documento',
    endpoint: 'categorias-documentos',
    max: 100,
  },
};

@Component({
  imports: [CatalogosHeader, Message, RouterLink, ConfirmDialog],
  host: { '(window:beforeunload)': 'beforeUnload($event)' },
  template: `
    <app-catalogos-header [active]="path()" />
    <section class="form-card" aria-labelledby="editor-title">
      <h2 id="editor-title">{{ editing() ? 'Editar' : 'Nuevo' }} {{ info().singular }}</h2>
      <p class="intro">
        {{
          editing()
            ? 'Actualice el nombre del registro. Sus relaciones se conservarán.'
            : 'Registre un nombre para agregarlo al catálogo judicial.'
        }}
      </p>
      @if (error()) {
        <app-message [text]="error()" [error]="true" />
      }
      @if (success()) {
        <p class="success" role="status">{{ success() }}</p>
      }
      @if (loading()) {
        <p role="status">Cargando registro…</p>
      }
      @if (editing()) {
        <label for="identificador">Identificador</label>
        <input id="identificador" [value]="id()" readonly aria-readonly="true" />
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
          [disabled]="loading() || saving() || !allowed() || (editing() && !etag())"
          required
        />
        @if (invalid()) {
          <p id="nombre-error" class="field-error" role="alert">Ingrese un nombre válido.</p>
        }
        <div class="form-actions">
          <a class="secondary" [routerLink]="path()">Cancelar</a>
          <button
            class="primary"
            type="submit"
            [disabled]="
              saving() || loading() || !allowed() || uncertain() || (editing() && !etag())
            "
          >
            {{ saving() ? 'Guardando…' : 'Guardar' }}
          </button>
        </div>
      </form>
      @if (editing() && error() && !saving()) {
        <button class="secondary" type="button" (click)="reload()">Volver a consultar</button>
      }
      <app-confirm-dialog
        [styled]="true"
        [title]="dialogTitle()"
        [confirmLabel]="
          dialogTitle() === 'Confirmar modificación' ? 'Confirmar modificación' : 'Confirmar'
        "
        [message]="dialogMessage()"
        (confirmed)="confirmed()"
        (closed)="dismissed()"
      />
    </section>
  `,
  styles: `
    :host {
      display: block;
      color: #00234b;
    }
    .form-card {
      max-width: 720px;
      padding: 22px;
      border: 1px solid #dbe5f2;
      border-radius: 12px;
      background: #fff;
    }
    h2 {
      margin: 0;
      font-size: 20px;
      line-height: 1.3;
    }
    .intro {
      margin: 8px 0 22px;
      color: #526581;
      font-size: 13px;
    }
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
    input:focus-visible,
    button:focus-visible,
    a:focus-visible {
      outline: 3px solid #285e9a;
      outline-offset: 2px;
    }
    input[readonly] {
      margin-bottom: 18px;
    }
    .primary:hover:not(:disabled) {
      background: #173d68;
    }
    .secondary:hover {
      background: #edf3fa;
    }
    .field-error {
      margin: 6px 0 0;
      color: #8c2020;
      font-size: 12px;
    }
    .success {
      color: #23613b;
      font-size: 13px;
    }
    .form-actions {
      display: flex;
      justify-content: flex-end;
      gap: 10px;
      margin-top: 24px;
    }
    .primary,
    .secondary {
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
    .primary {
      border: 0;
      background: #00234b;
      color: #fff;
      cursor: pointer;
    }
    .primary:disabled {
      background: #91a0b2;
      cursor: default;
    }
    .secondary {
      border: 1px solid #dbe5f2;
      color: #00234b;
      background: #fff;
    }
    @media (max-width: 600px) {
      .form-card {
        padding: 16px;
      }
      .form-actions {
        justify-content: stretch;
      }
      .primary,
      .secondary {
        flex: 1;
        justify-content: center;
      }
    }
  `,
})
export class CatalogoEditor {
  private readonly route = inject(ActivatedRoute);
  private readonly destroy = inject(DestroyRef);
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

  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly id = computed(() => this.params().get('id'));
  readonly editing = computed(() => this.id() !== null);
  readonly allowed = computed(() => this.session.canWrite(this.type(), !this.editing()));
  readonly loading = signal(false);
  readonly etag = signal('');
  readonly original = signal('');
  readonly uncertain = signal(false);
  readonly dirty = computed(() => this.name() !== this.original());
  readonly confirm = viewChild.required(ConfirmDialog);
  readonly dialogTitle = signal('Confirmar modificación');
  readonly dialogMessage = signal('');
  private action: (() => void) | null = null;
  private discardResolve: ((allowed: boolean) => void) | null = null;
  private readonly refresh = signal(0);
  private readonly scope = computed(() => ({
    id: this.id(),
    allowed: this.allowed(),
    user: this.session.profile(),
    revision: this.session.preview()?.revision,
    refresh: this.refresh(),
  }));

  constructor() {
    toObservable(this.scope)
      .pipe(
        switchMap((scope) => {
          this.dismissed();
          this.name.set('');
          this.original.set('');
          this.etag.set('');
          this.error.set('');
          this.uncertain.set(false);
          this.loading.set(false);
          if (!scope.allowed) {
            this.error.set('No tiene permiso para escribir en este catálogo.');
            return EMPTY;
          }
          if (scope.id === null) return EMPTY;
          if (!/^[1-9]\d*$/.test(scope.id) || Number(scope.id) > 2147483647) {
            this.error.set('El identificador no es válido.');
            return EMPTY;
          }
          this.loading.set(true);
          return this.http
            .get<{ id: number; nombre: string }>(
              apiUrl(this.base, this.info().endpoint + '/' + scope.id),
              { observe: 'response' },
            )
            .pipe(
              catchError((error: unknown) => {
                this.loading.set(false);
                this.error.set(
                  error instanceof ApiError ? error.message : 'No se pudo consultar el registro.',
                );
                return EMPTY;
              }),
            );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((response) => {
        this.loading.set(false);
        this.name.set(response.body?.nombre ?? '');
        this.original.set(this.name());
        this.etag.set(response.headers.get('ETag') ?? '');
        if (!this.etag())
          this.error.set('No se pudo verificar la revisión del registro. Vuelva a consultar.');
      });
  }

  value(event: Event) {
    return (event.target as HTMLInputElement).value;
  }

  save(event: Event) {
    event.preventDefault();
    if (this.saving() || this.loading() || this.uncertain()) return;
    if (this.invalid()) {
      this.error.set('Ingrese un nombre válido.');
      return;
    }
    if (!this.allowed()) {
      this.error.set('No tiene permiso para escribir en este catálogo.');
      return;
    }
    if (this.editing() && !this.etag()) return;
    const nombre = this.name().trim();
    if (this.editing()) {
      this.ask(
        'Confirmar modificación',
        `Nombre actual: ${this.original()}. Nuevo nombre: ${nombre}. Esta información puede estar asociada a expedientes judiciales. La modificación podría reflejarse en todos los expedientes relacionados. ¿Desea continuar?`,
        () => {
          if (nombre === this.name().trim()) this.persist(nombre);
        },
      );
    } else this.persist(nombre);
  }

  private persist(nombre: string) {
    if (!this.allowed() || this.saving()) return;
    const scope = this.scope();
    this.error.set('');
    this.success.set('');
    this.saving.set(true);
    const request = this.editing()
      ? this.http.put(
          apiUrl(this.base, this.info().endpoint + '/' + this.id()),
          { nombre },
          { headers: { 'If-Match': this.etag() } },
        )
      : this.http.post(apiUrl(this.base, this.info().endpoint), { nombre });
    request
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.saving.set(false)),
      )
      .subscribe({
        next: () => {
          this.saving.set(false);
          if (scope !== this.scope()) return;
          this.original.set(this.name());
          this.success.set(
            this.editing()
              ? 'Registro actualizado correctamente.'
              : 'Registro creado correctamente.',
          );
          void this.router.navigateByUrl(this.path(), {
            state: { catalogSuccess: this.success() },
          });
        },
        error: (error: unknown) => {
          this.saving.set(false);
          if (scope !== this.scope()) return;
          const status = error instanceof ApiError ? error.status : 0;
          this.uncertain.set(status === 0 || status >= 500);
          this.error.set(
            status === 412 || status === 428
              ? 'El registro cambió o no se pudo verificar su revisión. Conserve sus cambios y vuelva a consultar.'
              : error instanceof ApiError
                ? error.message
                : 'No se pudo confirmar el guardado. Consulte el listado antes de reintentar.',
          );
        },
      });
  }

  private ask(title: string, message: string, action: () => void) {
    if (this.action || this.discardResolve) return;
    this.dialogTitle.set(title);
    this.dialogMessage.set(message);
    this.action = action;
    this.confirm().open();
  }
  confirmed() {
    const action = this.action;
    this.action = null;
    action?.();
  }
  dismissed() {
    this.action = null;
    this.discardResolve?.(false);
    this.discardResolve = null;
  }
  canLeave(): boolean | Promise<boolean> {
    if (this.saving()) return false;
    if (!this.dirty()) return true;
    if (this.action || this.discardResolve) return false;
    return new Promise<boolean>((resolve) => {
      this.ask(
        'Descartar cambios',
        'Tiene cambios sin guardar. ¿Desea descartarlos y salir?',
        () => {
          this.discardResolve = null;
          resolve(true);
        },
      );
      this.discardResolve = resolve;
    });
  }
  beforeUnload(event: BeforeUnloadEvent) {
    if (this.dirty() || this.saving()) {
      event.preventDefault();
      event.returnValue = '';
    }
  }
  reload() {
    if (this.dirty())
      this.ask(
        'Volver a consultar',
        'Se descartará su borrador para cargar el registro actual. ¿Desea continuar?',
        () => this.refresh.update((value) => value + 1),
      );
    else this.refresh.update((value) => value + 1);
  }
}
