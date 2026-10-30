import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../../components/page-header/page-header';
@Component({
  imports: [RouterLink, PageHeader],
  template: `
    <app-page-header
      title="Resumen de expedientes"
      description="Indicadores de ejemplo calculados sobre los datos accesibles al perfil seleccionado."
    />
    <p>
      Perfil: {{ store.session.profile().rol }} ·
      {{
        store.session.global()
          ? 'Todas las sucursales'
          : store.label('sucursales', store.session.profile().sucursalId)
      }}
    </p>
    <dl class="metrics">
      <div>
        <dt>Expedientes</dt>
        <dd>{{ store.cases().length }}</dd>
      </div>
      <div>
        <dt>Demandados</dt>
        <dd>{{ store.list('demandados').length }}</dd>
      </div>
      <div>
        <dt>Actuaciones</dt>
        <dd>{{ store.list('actuaciones').length }}</dd>
      </div>
      <div>
        <dt>Documentos</dt>
        <dd>{{ store.list('documentos').length }}</dd>
      </div>
    </dl>
    <h2>Expedientes por estado</h2>
    <ul>
      @for (s of states(); track s.id) {
        <li>{{ s.name }}: {{ s.count }}</li>
      } @empty {
        <li>No hay expedientes.</li>
      }
    </ul>
    <h2>Accesos rápidos</h2>
    <div class="actions">
      <a routerLink="/casos">Consultar expedientes</a>
      @if (store.session.editor()) {
        <a routerLink="/casos/nuevo">Crear caso</a
        ><a routerLink="/actuaciones/nuevo">Registrar actuación</a>
      }
      <a routerLink="/documentos">Documentos</a>
    </div>
  `,
})
export class Dashboard {
  readonly store = inject(MockStore);
  readonly states = computed(() =>
    this.store
      .list('estados')
      .map((s) => ({
        id: s.id,
        name: s['nombre'],
        count: this.store.cases().filter((c) => c['estadoId'] === s.id).length,
      })),
  );
}
