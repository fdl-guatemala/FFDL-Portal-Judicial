import { NgOptimizedImage } from '@angular/common';
import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/services/session';

@Component({
  selector: 'app-navbar',
  imports: [RouterLink, NgOptimizedImage],
  styleUrl: './navbar.scss',
  template: `<header class="navbar">
    <a routerLink="/dashboard" class="brand" aria-label="FFDL de Guatemala · Portal Judicial">
      <span class="brand-logo">
        <img ngSrc="/brand/ffdl-logo-header.png" fill disableOptimizedSrcset priority alt="FFDL de Guatemala" />
      </span>
      <span>PORTAL JUDICIAL</span>
    </a>
    <span class="branch">{{ session.branchLabel() }}</span>
    <span class="identity">{{ session.profile().nombre }} · {{ session.profile().rol }}</span>
    <button type="button" (click)="session.logout()">Cerrar sesión</button>
  </header>`,
})
export class Navbar {
  readonly session = inject(Session);
}
