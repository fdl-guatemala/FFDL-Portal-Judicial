import { Component, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Session } from '../../core/services/session';
@Component({
  selector: 'app-navbar',
  imports: [RouterLink],
  template: ` <header class="navbar">
    <a routerLink="/dashboard">webJudicial</a
    ><span>Prototipo · datos ficticios · cambios solo en memoria</span>
    <label for="demo-profile">Perfil de demostración</label
    ><select id="demo-profile" [value]="session.profile().id" (change)="select($event)">
      @for (p of session.profiles; track p.id) {
        <option [value]="p.id">
          {{ p.rol }} · {{ p.sucursalId ? 'Sucursal ' + p.sucursalId : 'Global' }}
        </option>
      }</select
    ><a routerLink="/login">Inicio de sesión</a>
  </header>`,
})
export class Navbar {
  readonly session = inject(Session);
  private readonly router = inject(Router);
  select(event: Event) {
    this.session.select(Number((event.target as HTMLSelectElement).value));
    void this.router.navigate(['/dashboard']);
  }
}
