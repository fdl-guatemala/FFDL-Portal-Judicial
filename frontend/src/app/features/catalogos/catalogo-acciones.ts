import {
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { finalize, takeUntil } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { Session } from '../../core/services/session';
import { Entity } from '../../core/models/prototype';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';

@Component({
  selector: 'app-catalogo-acciones',
  imports: [RouterLink, ConfirmDialog],
  template: `
    <div class="actions">
      @if (session.canWrite(catalog())) {
        <a
          [routerLink]="['/' + catalog(), registro().id, 'editar']"
          [attr.aria-label]="'Editar ' + registro().nombre"
          >Editar</a
        >
      }
      @if (canDelete()) {
        <button
          type="button"
          class="danger"
          [disabled]="busy()"
          [attr.aria-label]="'Eliminar ' + registro().nombre"
          (click)="ask()"
        >
          {{ busy() ? 'Eliminando…' : 'Eliminar' }}
        </button>
      }
    </div>
    @if (error()) {
      <p role="alert">{{ error() }}</p>
    }
    @if (canDelete()) {
      <app-confirm-dialog
        [styled]="true"
        [danger]="true"
        [titleId]="'eliminar-' + catalog() + '-' + registro().id"
        title="¿Eliminar registro?"
        confirmLabel="Eliminar registro"
        [message]="message()"
        (confirmed)="remove()"
        (closed)="pending.set(false)"
      />
    }
  `,
  styles: `
    .actions {
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
      align-items: center;
    }
    a,
    button {
      font: inherit;
      font-weight: 600;
      border: 1px solid #dfe6ef;
      border-radius: 7px;
      padding: 8px 12px;
      background: #fff;
      color: #00234b;
      text-decoration: none;
      cursor: pointer;
    }
    a:hover,
    button:hover:not(:disabled) {
      background: #edf3fa;
    }
    .danger {
      color: #8c2020;
      border-color: #8c2020;
    }
    a:focus-visible,
    button:focus-visible {
      outline: 3px solid #285e9a;
      outline-offset: 2px;
    }
    button:disabled {
      opacity: 0.65;
      cursor: default;
    }
    p {
      color: #8c2020;
      white-space: normal;
      max-width: 35em;
    }
  `,
})
export class CatalogoAcciones {
  readonly catalog = input.required<Entity>();
  readonly endpoint = input.required<string>();
  readonly registro = input.required<{ id: number; nombre: string }>();
  readonly deleted = output<void>();
  readonly session = inject(Session);
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly destroy = inject(DestroyRef);
  private readonly dialog = viewChild.required(ConfirmDialog);
  readonly canDelete = computed(
    () => this.session.admin() && this.session.canWrite(this.catalog()),
  );
  readonly busy = signal(false);
  readonly pending = signal(false);
  readonly error = signal('');
  readonly message = computed(
    () =>
      `Está por eliminar «${this.registro().nombre}». ` +
      'Esta acción es permanente y no podrá deshacerse desde el portal. ' +
      'Si el registro está asociado con expedientes, el sistema impedirá eliminarlo.',
  );

  ask() {
    if (!this.canDelete() || this.busy() || this.pending()) return;
    this.error.set('');
    this.pending.set(true);
    this.dialog().open();
  }
  remove() {
    if (!this.pending()) return;
    this.pending.set(false);
    if (!this.canDelete() || this.busy()) return;
    this.busy.set(true);
    this.http
      .delete(apiUrl(this.base, `${this.endpoint()}/${this.registro().id}`))
      .pipe(
        takeUntil(this.session.contextChanges),
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: () => this.deleted.emit(),
        error: (error: unknown) =>
          this.error.set(
            error instanceof ApiError && error.status === 409
              ? 'No se puede eliminar este registro: está asociado con expedientes judiciales o existen referencias históricas ambiguas. Debe conservarse para mantener la integridad de la información.'
              : error instanceof ApiError
                ? error.message
                : 'No se pudo confirmar la eliminación. Vuelva a consultar antes de reintentar.',
          ),
      });
  }
}
