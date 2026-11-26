import { DatePipe, JsonPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { ApiError } from '../../core/http/api-error';
import { AuditoriaApi, AuditoriaDto } from '../../core/services/auditoria-api';
import { compareAudit } from './audit-comparison';

@Component({
  imports: [DatePipe, JsonPipe, RouterLink, Loading, Message],
  templateUrl: './audit-detail.html',
  styleUrl: './audit-detail.scss',
})
export class AuditDetail {
  private readonly api = inject(AuditoriaApi);
  private readonly route = inject(ActivatedRoute);

  readonly entry = signal<AuditoriaDto | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly onlyChanges = signal(true);
  readonly showOriginal = signal(false);
  readonly comparison = computed(() => {
    const audit = this.entry();
    return audit ? compareAudit(audit.valorAnterior, audit.valorNuevo, audit.accion) : null;
  });
  readonly visibleChanges = computed(() => this.comparison()?.rows.filter(row =>
    !this.onlyChanges() || row.kind !== 'Sin cambios') ?? []);
  readonly id = computed(() => Number(this.route.snapshot.paramMap.get('id')));

  constructor() {
    const id = this.id();
    if (!Number.isInteger(id) || id <= 0) {
      this.loading.set(false);
      this.error.set('El identificador de auditoría no es válido.');
      return;
    }
    this.api
      .obtener(id)
      .pipe(
        catchError((error: unknown) => {
          this.error.set(this.message(error, 'No se pudo cargar el registro de auditoría.'));
          return of(null);
        }),
        takeUntilDestroyed(),
      )
      .subscribe((entry) => {
        this.entry.set(entry);
        this.loading.set(false);
      });
  }

  private message(error: unknown, fallback: string) {
    return error instanceof ApiError ? error.message : fallback;
  }

  toggleOriginal(event: Event) {
    this.showOriginal.set((event.target as HTMLDetailsElement).open);
  }
}
