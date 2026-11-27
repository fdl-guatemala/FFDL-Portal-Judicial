import { Component, DestroyRef, ElementRef, inject, signal, viewChild } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { forkJoin, Subscription } from 'rxjs';
import { Message } from '../../components/message/message';
import { Session } from '../../core/services/session';
import {
  ActuacionPendiente, AnalisisHistoricoApi, DecisionActuacionPendiente, DetalleActuacionPendiente,
  RevisionActuacionPendiente,
} from './analisis-historico-api';

@Component({
  selector: 'app-revision-actuaciones-pendientes',
  imports: [DatePipe, Message],
  styleUrl: './importaciones.scss',
  templateUrl: './revision-actuaciones-pendientes.html',
})
export class RevisionActuacionesPendientes {
  private readonly api = inject(AnalisisHistoricoApi);
  private readonly destroy = inject(DestroyRef);
  private readonly session = inject(Session);
  private readonly heading = viewChild<ElementRef<HTMLHeadingElement>>('detalleTitulo');
  private current?: Subscription;
  private retry?: DecisionActuacionPendiente;
  readonly available = signal(false);
  readonly open = signal(false);
  readonly busy = signal(false);
  readonly message = signal('');
  readonly error = signal('');
  readonly items = signal<ActuacionPendiente[]>([]);
  readonly page = signal(0);
  readonly detail = signal<DetalleActuacionPendiente | null>(null);
  readonly review = signal<RevisionActuacionPendiente | null>(null);
  readonly historyPage = signal(0);
  readonly reason = signal('');
  readonly confirmed = signal(false);
  readonly reasons = [
    ['AUTORIA_INSUFICIENTE', 'Autoría insuficiente'],
    ['VINCULO_INSUFICIENTE', 'Vínculo con expediente insuficiente'],
    ['EVIDENCIA_CONTRADICTORIA', 'Evidencia contradictoria'],
  ] as const;
  readonly labels: Record<string, string> = {
    AUTHOR_UNKNOWN: 'Autoría histórica desconocida',
    ASSOCIATION_UNVERIFIED: 'Expediente sin asociación acreditada',
    SOURCE_CONTENT_UNVERIFIED: 'Contenido histórico sin verificar',
    POSSIBLE_DUPLICATE: 'Posible duplicado',
    PARENT_CASE_BLOCKED: 'Expediente con bloqueos',
    FOLLOWUP_REVIEW_REQUIRED: 'Requiere revisión',
    PENDING_CASE_UNVERIFIED: 'Falta acreditar el expediente',
    PENDING_AUTHOR_UNVERIFIED: 'Falta acreditar la autoría vigente',
    PENDING_CONTENT_UNVERIFIED: 'La fecha o la descripción de origen requiere verificación',
    PENDING_POSSIBLE_DUPLICATE: 'Requiere descartar un posible duplicado',
    PENDING_PROOF_REJECTED: 'Se rechazó esta evidencia. Hace falta una acreditación nueva.',
  };

  constructor() {
    this.session.contextChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      this.reset();
      this.loadCapability();
    });
    this.loadCapability();
  }

  toggle() {
    if (this.open()) {
      this.current?.unsubscribe();
      this.open.set(false);
      this.clearDetail();
      this.items.set([]);
      this.busy.set(false);
      this.error.set('');
      this.message.set('');
    } else {
      this.open.set(true);
      this.load(0);
    }
  }

  load(page: number) {
    this.clearDetail();
    this.start();
    this.current = this.api.listaPendientes(page).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: items => {
        this.items.set(items);
        this.page.set(page);
        this.busy.set(false);
      },
      error: (error: unknown) => this.failed(error),
    });
  }

  select(id: string, page = 0, focus = true) {
    this.clearDetail();
    this.start();
    this.current = forkJoin({
      detail: this.api.detallePendiente(id),
      review: this.api.revisionPendiente(id, page),
    }).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: ({ detail, review }) => {
        this.detail.set(detail);
        this.review.set(review);
        this.historyPage.set(page);
        this.busy.set(false);
        if (focus) requestAnimationFrame(() => this.heading()?.nativeElement.focus());
      },
      error: (error: unknown) => this.failed(error),
    });
  }

  decide(decision: DecisionActuacionPendiente['decision']) {
    const detail = this.detail();
    const review = this.review();
    if (this.busy() || !detail || !review?.writeAllowed || !this.confirmed()) return;
    const proofId = review.proof?.id ?? null;
    const fingerprint = review.proof?.fingerprint ?? null;
    const reason = decision === 'RECHAZAR' ? this.reason() : null;
    if (decision === 'MIGRAR' ? !proofId || !!review.blocker : !reason) return;
    const previous = this.retry;
    const request = previous?.decision === decision && previous.proofId === proofId && previous.fingerprint === fingerprint && previous.reason === reason
      ? previous : { requestId: crypto.randomUUID(), decision, proofId, fingerprint, reason, confirmed: true as const };
    this.retry = request;
    this.start();
    this.current = this.api.decidirPendiente(detail.pending.id, request).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: event => {
        this.select(detail.pending.id, 0, false);
        this.message.set(event.decision === 'MIGRAR'
          ? 'Actuación registrada en el laboratorio.' : 'Evidencia rechazada. La actuación sigue pendiente.');
      },
      error: (error: unknown) => this.failed(error),
    });
  }

  private loadCapability() {
    if (!this.session.canVisit('/importaciones/excel-abogado')) return;
    this.current?.unsubscribe();
    this.current = this.api.revisionPendientesDisponible().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: result => this.available.set(result.enabled),
      error: () => this.available.set(false),
    });
  }

  private start() {
    this.current?.unsubscribe();
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
  }

  private clearDetail() {
    this.detail.set(null);
    this.review.set(null);
    this.confirmed.set(false);
    this.reason.set('');
    this.retry = undefined;
  }

  private reset() {
    this.current?.unsubscribe();
    this.available.set(false);
    this.open.set(false);
    this.items.set([]);
    this.busy.set(false);
    this.error.set('');
    this.message.set('');
    this.clearDetail();
  }

  private failed(error: unknown) {
    this.busy.set(false);
    if (error instanceof HttpErrorResponse && [401, 403, 404].includes(error.status)) {
      this.items.set([]);
      this.clearDetail();
      this.error.set('La actuación ya no está disponible en el contexto actual.');
      return;
    }
    this.error.set(error instanceof HttpErrorResponse && error.status === 409
      ? 'La evidencia o el estado cambió. Abra de nuevo la actuación para revisar el resultado.'
      : 'No se pudo confirmar la operación. Puede consultar el historial o reintentar la misma decisión.');
  }
}
