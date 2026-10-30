import { Component, computed, inject } from '@angular/core';
import { JsonPipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../../components/page-header/page-header';
import { Message } from '../../components/message/message';
@Component({
  imports: [JsonPipe, RouterLink, PageHeader, Message],
  template: `
    <app-page-header title="Detalle de auditoría"
      ><a routerLink="/auditoria">Volver al historial</a></app-page-header
    >
    @if (entry(); as a) {
      <dl class="details">
        <div>
          <dt>Fecha</dt>
          <dd>{{ a.fecha }}</dd>
        </div>
        <div>
          <dt>Usuario ID</dt>
          <dd>{{ a.usuarioId }}</dd>
        </div>
        <div>
          <dt>Acción</dt>
          <dd>{{ a.accion }}</dd>
        </div>
        <div>
          <dt>Tabla</dt>
          <dd>{{ a.tabla }}</dd>
        </div>
        <div>
          <dt>Registro</dt>
          <dd>{{ a.registroId }}</dd>
        </div>
      </dl>
      <h2>Valor anterior</h2>
      <pre>{{ a.valorAnterior | json }}</pre>
      <h2>Valor nuevo</h2>
      <pre>{{ a.valorNuevo | json }}</pre>
    } @else {
      <app-message text="Registro no encontrado o acceso denegado." [error]="true" />
    }
  `,
})
export class AuditDetail {
  private readonly store = inject(MockStore);
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly entry = computed(() =>
    this.store.session.admin()
      ? this.store.audit().find((a) => a.id === Number(this.params().get('id')))
      : undefined,
  );
}
