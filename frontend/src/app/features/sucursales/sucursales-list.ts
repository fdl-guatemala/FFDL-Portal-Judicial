import { Component, computed, DestroyRef, inject, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { SucursalApi, SucursalDto } from '../../core/services/sucursal-api';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';

@Component({
  imports: [RouterLink, ConfirmDialog, Loading, Message],
  templateUrl: './sucursales-list.html',
  styleUrl: './sucursales-list.scss',
})
export class SucursalesListComponent {
  readonly session = inject(Session);
  private readonly api = inject(SucursalApi);
  private readonly router = inject(Router);
  private readonly destroy = inject(DestroyRef);
  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly query = signal('');
  readonly sucursales = signal<SucursalDto[]>([]);
  readonly pending = signal<SucursalDto | null>(null);
  readonly dialog = viewChild.required(ConfirmDialog);
  readonly canEdit = computed(() => this.session.canWrite('sucursales'));
  readonly filtered = computed(() => {
    const query = this.query().trim().toLocaleLowerCase('es-GT');
    if (!query) return this.sucursales();
    return this.sucursales().filter((branch) =>
      `${branch.codigo} ${branch.nombre}`.toLocaleLowerCase('es-GT').includes(query),
    );
  });

  constructor() {
    this.load();
  }

  load() {
    this.loading.set(true);
    this.error.set('');
    this.api
      .list()
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (branches) => this.sucursales.set(branches),
        error: (error: unknown) =>
          this.error.set(
            error instanceof ApiError
              ? error.message
              : 'No se pudieron consultar las sucursales.',
          ),
      });
  }

  search(event: Event) {
    this.query.set((event.target as HTMLInputElement).value);
  }

  applyFilters() {
    this.query.update((value) => value.trim());
  }

  goCorrelativos() {
    void this.router.navigate(['/sucursales/correlativos']);
  }

  edit(branch: SucursalDto) {
    void this.router.navigate(['/sucursales', branch.id, 'editar']);
  }

  askDelete(branch: SucursalDto) {
    if (!this.canEdit() || this.saving()) return;
    this.error.set('');
    this.pending.set(branch);
    this.dialog().open();
  }

  remove() {
    const branch = this.pending();
    this.pending.set(null);
    if (!branch || !this.canEdit() || this.saving()) return;
    this.saving.set(true);
    this.api
      .delete(branch.id)
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.saving.set(false)),
      )
      .subscribe({
        next: () => this.load(),
        error: (error: unknown) =>
          this.error.set(
            error instanceof ApiError
              ? error.message
              : 'No se pudo eliminar la sucursal. Vuelva a consultar antes de reintentar.',
          ),
      });
  }

  cancelDelete() {
    this.pending.set(null);
  }
}
