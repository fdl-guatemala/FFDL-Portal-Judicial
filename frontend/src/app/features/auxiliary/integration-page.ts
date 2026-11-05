import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Session } from '../../core/services/session';
import { PageHeader } from '../../components/page-header/page-header';

@Component({
  imports: [PageHeader, RouterLink],
  template: `
    <app-page-header [title]="section()" />
    <section class="integration-card" aria-labelledby="integration-title">
      <span class="integration-badge">Integración pendiente</span>
      <h2 id="integration-title">Funcionalidad en integración</h2>
      <p>
        @if (section() === 'Panel de control') {
          Los indicadores del panel aún no están disponibles. Puede consultar los expedientes en el
          resumen con información del sistema.
        } @else {
          Esta pantalla estará disponible cuando finalice su integración con el sistema.
        }
      </p>
      @if (session.reader()) {
        <p>
          Para consultar demandados, registrar o editar actuaciones y consultar los metadatos de
          documentos, seleccione un expediente y abra la pestaña correspondiente. Las operaciones
          disponibles dependen de sus permisos.
        </p>
        <div class="integration-actions">
          <a class="primary" routerLink="/casos">Seleccionar expediente</a>
          <a routerLink="/dashboard">Ir al resumen</a>
          @if (session.canWrite('casos', true)) {
            <a routerLink="/casos/nuevo">Registrar expediente</a>
          }
        </div>
      }
    </section>
  `,
  styleUrl: './integration-page.scss',
})
export class IntegrationPage {
  readonly session = inject(Session);
  private readonly data = toSignal(inject(ActivatedRoute).data);
  readonly section = computed(() => {
    const title: unknown = this.data()?.['integrationSection'];
    return typeof title === 'string' ? title : 'Portal Judicial';
  });
}
