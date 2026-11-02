import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { Session } from '../../core/services/session';
@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive],
  template: ` <nav aria-label="Navegación principal">
    <ul>
      @for (link of links; track link[0]) {
        @if (link[0] !== 'usuarios' || session.admin()) {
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
      @if (session.admin()) {
        <li>
          <a routerLink="/auditoria" routerLinkActive="active" ariaCurrentWhenActive="page"
            >Auditoría</a
          >
        </li>
      }
    </ul>
  </nav>`,
})
export class Sidebar {
  readonly session = inject(Session);
  readonly links = [
    ['dashboard', 'Resumen'],
    ['panel-control', 'Panel de control'],
    ['casos', 'Casos'],
    ['demandados', 'Demandados'],
    ['actuaciones', 'Actuaciones'],
    ['documentos', 'Documentos'],
    ['usuarios', 'Usuarios'],
    ['roles', 'Roles'],
    ['sucursales', 'Sucursales'],
    ['grupos', 'Grupos'],
    ['estados', 'Estados'],
    ['oficiales', 'Oficiales'],
    ['tipos-juicio', 'Tipos de juicio'],
    ['tipos-garantia', 'Tipos de garantía'],
  ];
}
