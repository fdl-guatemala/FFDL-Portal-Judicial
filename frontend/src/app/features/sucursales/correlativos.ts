import { Component, DestroyRef, inject, signal, viewChild } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { SucursalApi, SucursalDto } from '../../core/services/sucursal-api';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { Message } from '../../components/message/message';
interface Configuracion {
  siguiente: number;
  anterior: number;
}
@Component({
  imports: [RouterLink, ConfirmDialog, Message],
  template: `
    <h1>Correlativos por sucursal</h1>
    <section class="form-card" aria-labelledby="config-title">
      <h2 id="config-title">Reservar numeración por sucursal</h2>
      <p>
        Avance el contador para reservar un rango para importaciones históricas. Los expedientes
        existentes conservan sus correlativos.
      </p>
      <app-message [text]="error()" [error]="true" />
      @if (success()) {
        <p role="status">{{ success() }}</p>
      }
      <label for="config-sucursal">Sucursal</label>
      <select id="config-sucursal" [disabled]="saving() || !allowed()" (change)="select($event)">
        <option value="">Seleccione una sucursal</option>
        @for (branch of branches(); track branch.id) {
          <option [value]="branch.id">{{ branch.nombre }}</option>
        }
      </select>
      @if (loading()) {
        <p role="status">Consultando configuración…</p>
      }
      @if (current()) {
        <form (submit)="$event.preventDefault(); confirm()" novalidate>
          <label for="config-siguiente">Nuevo inicio de la numeración ordinaria</label>
          <input
            id="config-siguiente"
            type="number"
            [min]="current()?.siguiente ?? 1"
            max="2147483647"
            step="1"
            [value]="next()"
            [disabled]="saving() || !allowed()"
            (input)="value($event)"
          />
          <p>
            La numeración puede avanzar a un número libre. El servidor seguirá asignando
            el primer correlativo disponible en cada alta.
          </p>
          <button type="submit" [disabled]="saving() || !allowed()">
            {{ saving() ? 'Guardando…' : 'Revisar cambio' }}
          </button>
        </form>
      }
      <a routerLink="/casos/nuevo">Volver al registro de expediente</a>
      <app-confirm-dialog
        [styled]="true"
        title="Confirmar cambio de numeración"
        message="Se cambiará el siguiente correlativo de esta sucursal. Compruebe la numeración operativa antes de continuar. Los registros existentes conservarán su correlativo. ¿Desea continuar?"
        (confirmed)="save()"
        (closed)="pendingCancel()"
      />
    </section>
  `,
  styles: `
    :host {
      display: block;
      color: #00234b;
    }
    h1 {
      font-size: 30px;
      margin: 0 0 24px;
    }
    .form-card {
      max-width: 720px;
      padding: 22px;
      border: 1px solid #dbe5f2;
      border-radius: 12px;
      background: #fff;
    }
    h2 {
      font-size: 20px;
      margin: 0;
    }
    p {
      line-height: 1.5;
      color: #526581;
    }
    label {
      display: block;
      margin: 18px 0 6px;
      font-weight: 600;
    }
    input,
    select {
      width: 100%;
      min-height: 42px;
      padding: 9px 12px;
      border: 1px solid #dbe5f2;
      border-radius: 7px;
      color: #00234b;
      background: #f5f7fb;
      box-sizing: border-box;
    }
    button,
    a {
      display: inline-flex;
      align-items: center;
      min-height: 40px;
      margin: 16px 12px 0 0;
      padding: 8px 14px;
      border-radius: 7px;
    }
    button {
      background: #00234b;
      color: white;
      border: 0;
      cursor: pointer;
    }
    a {
      color: #00234b;
    }
    button:hover:not(:disabled) {
      background: #173d68;
    }
    button:disabled {
      opacity: 0.6;
    }
    :focus-visible {
      outline: 3px solid #285e9a;
      outline-offset: 2px;
    }
    @media (max-width: 600px) {
      .form-card {
        padding: 16px;
      }
    }
  `,
})
export class Correlativos {
  readonly session = inject(Session);
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly destroy = inject(DestroyRef);
  readonly branches = signal<SucursalDto[]>([]);
  readonly branch = signal<number | null>(null);
  readonly next = signal<number | null>(null);
  readonly current = signal<Configuracion | null>(null);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly dialog = viewChild.required(ConfirmDialog);
  private pending: { id: number; next: number; anterior: number } | null = null;
  allowed() {
    return this.session.canWrite('sucursales');
  }
  constructor() {
    if (this.allowed())
      inject(SucursalApi)
        .list()
        .pipe(takeUntilDestroyed())
        .subscribe({
          next: (branches) => this.branches.set(branches),
          error: () => this.error.set('No se pudieron consultar las sucursales.'),
        });
  }
  select(event: Event) {
    const id = Number((event.target as HTMLSelectElement).value);
    this.pending = null;
    this.current.set(null);
    this.next.set(null);
    this.success.set('');
    this.error.set('');
    this.branch.set(id || null);
    if (!id || !this.allowed()) return;
    this.loading.set(true);
    this.http
      .get<Configuracion>(apiUrl(this.base, 'sucursales/' + id + '/correlativo'))
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (data) => {
          if (id !== this.branch()) return;
          this.loading.set(false);
          this.current.set(data);
          this.next.set(data.siguiente);
        },
        error: () => {
          if (id === this.branch()) {
            this.loading.set(false);
            this.error.set('No se pudo consultar el contador.');
          }
        },
      });
  }
  value(event: Event) {
    this.next.set(Number((event.target as HTMLInputElement).value));
  }
  confirm() {
    const next = this.next(),
      id = this.branch(),
      current = this.current();
    if (!this.allowed() || this.saving() || !current || !id) return;
    if (!next || !Number.isInteger(next) || next < 1 || next > 2147483647) {
      this.error.set('Ingrese un entero entre 1 y 2147483647.');
      return;
    }
    if (next < current.siguiente) {
      this.error.set('La numeración solo puede avanzar.');
      return;
    }
    this.pending = { id, next, anterior: current.siguiente };
    this.dialog().open();
  }
  pendingCancel() {
    this.pending = null;
  }
  save() {
    const pending = this.pending;
    this.pending = null;
    if (
      !pending ||
      !this.allowed() ||
      this.saving() ||
      pending.id !== this.branch() ||
      pending.next !== this.next()
    )
      return;
    this.saving.set(true);
    this.error.set('');
    this.http
      .put<Configuracion>(apiUrl(this.base, 'sucursales/' + pending.id + '/correlativo'), {
        siguiente: pending.next,
        anterior: pending.anterior,
      })
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (data) => {
          this.saving.set(false);
          this.current.set(data);
          this.success.set('Configuración guardada y auditada.');
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.error.set(
            error instanceof ApiError
              ? typeof error.response.error?.error === 'string'
                ? error.response.error.error
                : error.message
              : 'No se pudo confirmar la configuración. Vuelva a consultar antes de reintentar.',
          );
        },
      });
  }
}
