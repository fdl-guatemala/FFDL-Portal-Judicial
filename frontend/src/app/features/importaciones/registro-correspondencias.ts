import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import { Message } from '../../components/message/message';
import { ApiError } from '../../core/http/api-error';
import {
  AnalisisHistoricoApi, DetalleGrupoCatalogo, OperacionCorrespondencia, RegistroCorrespondencia, SolicitudCorrespondencia,
} from './analisis-historico-api';

@Component({
  selector: 'app-registro-correspondencias',
  imports: [DatePipe, Message],
  templateUrl: './registro-correspondencias.html',
  styleUrl: './importaciones.scss',
})
export class RegistroCorrespondencias {
  readonly analisis = input.required<string>();
  readonly grupo = input.required<DetalleGrupoCatalogo>();
  readonly propuesta = input<{ destinationId: number; cellIds: string[] } | null>(null);
  readonly perdidaAcceso = output<unknown>();
  readonly historial = signal<RegistroCorrespondencia[]>([]);
  readonly pagina = signal(0);
  readonly leyendo = signal(false);
  readonly guardando = signal(false);
  readonly error = signal('');
  readonly estado = signal('');
  readonly pendiente = signal<Omit<SolicitudCorrespondencia, 'reason' | 'confirmed'> | null>(null);
  readonly motivo = signal('');
  readonly acciones = { PROPOSE: 'Guardar propuesta', APPROVE: 'Aprobar', REJECT: 'Rechazar', REVOKE: 'Revocar grupo' };
  readonly estados = { PROPOSED: 'Propuesta', APPROVED: 'Aprobada', REJECTED: 'Rechazada', REVOKED: 'Revocada' };
  private readonly api = inject(AnalisisHistoricoApi);
  private readonly destroyRef = inject(DestroyRef);
  private lectura?: Subscription;

  constructor() {
    effect(() => {
      const id = this.analisis();
      const grupo = this.grupo().group.number;
      this.cargar(0, id, grupo);
    });
    effect(() => {
      const propuesta = this.propuesta();
      const pendiente = this.pendiente();
      if (pendiente?.operation === 'PROPOSE' && (pendiente.destinationId !== propuesta?.destinationId ||
          pendiente.cellIds.join() !== propuesta.cellIds.join())) this.cancelar();
    });
  }

  cargar(page: number, id = this.analisis(), grupo = this.grupo().group.number) {
    this.lectura?.unsubscribe();
    this.leyendo.set(true);
    this.lectura = this.api.historialGrupo(id, grupo, page).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.leyendo.set(false))).subscribe({
      next: records => { this.pagina.set(page); this.historial.set(records); },
      error: error => this.fallo(error),
    });
  }

  iniciar(operation: OperacionCorrespondencia, registro?: RegistroCorrespondencia) {
    const fuente = registro ?? this.propuesta();
    if (!fuente || this.guardando()) return;
    this.motivo.set('');
    this.error.set('');
    this.estado.set('');
    this.pendiente.set({ requestId: crypto.randomUUID(), operation, proposalId: registro?.id ?? null,
      version: registro?.version ?? null, destinationId: fuente.destinationId, cellIds: fuente.cellIds });
  }

  cambiarMotivo(valor: string) {
    if (valor !== this.motivo()) this.pendiente.update(p => p && { ...p, requestId: crypto.randomUUID() });
    this.motivo.set(valor);
  }

  cancelar() {
    this.pendiente.set(null);
    this.motivo.set('');
  }

  confirmar() {
    const pendiente = this.pendiente();
    const reason = this.motivo().trim();
    if (!pendiente || !reason || reason.length > 300 || this.guardando()) return;
    this.error.set('');
    this.guardando.set(true);
    this.api.registrarDecision(this.analisis(), this.grupo().group.number, { ...pendiente, reason, confirmed: true })
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.guardando.set(false))).subscribe({
        next: recibo => {
          this.cancelar();
          this.estado.set(this.estados[recibo.state] + ' en el registro de laboratorio.');
          this.cargar(0);
        },
        error: error => this.fallo(error),
      });
  }

  private fallo(error: unknown) {
    const http = error instanceof ApiError ? error.response : error;
    if (http instanceof HttpErrorResponse && [401, 403, 404].includes(http.status)) {
      this.perdidaAcceso.emit(error);
      return;
    }
    if (http instanceof HttpErrorResponse && http.status === 409) {
      this.error.set('La decisión no se registró. Revise el historial, el cotejo y el alcance antes de volver a confirmar.');
      return;
    }
    this.error.set('No se pudo verificar el resultado. Puede reintentar la misma solicitud.');
  }
}
