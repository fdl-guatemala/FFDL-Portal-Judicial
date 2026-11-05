import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { Session } from '../../core/services/session';

@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive],
  styleUrl: './sidebar.scss',
  template: `<nav aria-label="Navegación principal">
    <p class="nav-label">ESPACIO DE TRABAJO</p>
    <ul>
      @for (link of workspace; track link[0]) {
        @if (session.canVisit('/' + link[0])) {
          <li>
            <a
              [routerLink]="'/' + link[0]"
              routerLinkActive="active"
              ariaCurrentWhenActive="page"
              >{{ link[1] }}</a
            >
          </li>
        }
      }
    </ul>
    @if (session.reader()) {
      <p class="nav-label">DESDE EXPEDIENTES</p>
      <p class="navigation-hint">Seleccione primero un expediente.</p>
      <ul>
        @for (label of related; track label) {
          <li>
            <a routerLink="/casos">{{ label }}</a>
          </li>
        }
      </ul>
    }
    <div class="administration">
      <p class="nav-label">ADMINISTRACIÓN</p>
      <ul>
        @for (link of administration; track link[0]) {
          @if (session.canVisit('/' + link[0])) {
            <li>
              <a
                [routerLink]="'/' + link[0]"
                routerLinkActive="active"
                ariaCurrentWhenActive="page"
                >{{ link[1] }}</a
              >
            </li>
          }
        }
      </ul>
    </div>
  </nav>`,
})
export class Sidebar {
  readonly session = inject(Session);
  readonly workspace = [
    ['panel-control', 'Panel de control'],
    ['dashboard', 'Resumen'],
    ['casos', 'Casos'],
    ['actuaciones', 'Actuaciones'],
    ['grupos', 'Grupos · en integración'],
  ];
  readonly related = [
    'Demandados por expediente',
    'Actuaciones por expediente',
    'Documentos por expediente',
  ];
  readonly administration = [
    ['usuarios', 'Usuarios · en integración'],
    ['roles', 'Roles · en integración'],
    ['sucursales', 'Sucursales · en integración'],
    ['estados', 'Estados · en integración'],
    ['oficiales', 'Oficiales · en integración'],
    ['tipos-juicio', 'Tipos de juicio · en integración'],
    ['tipos-garantia', 'Tipos de garantía · en integración'],
    ['auditoria', 'Auditoría · en integración'],
  ];
}
