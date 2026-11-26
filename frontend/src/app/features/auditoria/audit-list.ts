import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { ApiError } from '../../core/http/api-error';
import { AuditoriaApi, AuditoriaDto } from '../../core/services/auditoria-api';

@Component({
  imports: [DatePipe, Loading, Message, RouterLink],
  templateUrl: './audit-list.html',
  styleUrl: './audit-list.scss',
})
export class AuditList {
  private readonly api = inject(AuditoriaApi);
  private readonly router = inject(Router);

  readonly rows = signal<AuditoriaDto[]>([]);
  readonly query = signal('');
  readonly tableFilter = signal('');
  readonly recordFilter = signal('');
  readonly loading = signal(true);
  readonly error = signal('');

  readonly filtered = computed(() => {
    const query = this.query().trim().toLowerCase();
    return this.rows().filter((entry) => {
      if (!query) return true;
      return `${entry.usuarioId} ${entry.accion} ${entry.tabla} ${entry.registroId}`
        .toLowerCase()
        .includes(query);
    });
  });

  constructor() {
    this.load();
  }

  load() {
    this.loading.set(true);
    this.error.set('');
    const tabla = this.tableFilter().trim();
    const rawRecord = this.recordFilter().trim();
    const registroId = rawRecord ? Number(rawRecord) : undefined;
    this.api
      .listar({
        tabla: tabla || undefined,
        registroId:
          registroId !== undefined && Number.isInteger(registroId) && registroId > 0
            ? registroId
            : undefined,
      })
      .pipe(
        catchError((error: unknown) => {
          this.error.set(this.message(error, 'No se pudo cargar el historial de auditoría.'));
          return of<AuditoriaDto[]>([]);
        }),
        finalize(() => this.loading.set(false)),
      )
      .subscribe((rows) => this.rows.set(rows));
  }

  applyFilters() {
    this.load();
  }

  value(event: Event) {
    return (event.target as HTMLInputElement).value;
  }

  verDetalle(id: number) {
    void this.router.navigate(['/auditoria', id]);
  }

  accionClase(accion: string) {
    const normalized = accion.toUpperCase();
    if (['CREAR', 'INSERT'].includes(normalized)) return 'create';
    if (['ELIMINAR', 'DELETE'].includes(normalized)) return 'delete';
    return 'update';
  }

  private message(error: unknown, fallback: string) {
    return error instanceof ApiError ? error.message : fallback;
  }
}
