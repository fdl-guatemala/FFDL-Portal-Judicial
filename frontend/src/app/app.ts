import { Component, effect, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Navbar } from './components/navbar/navbar';
import { Sidebar } from './components/sidebar/sidebar';
import { NavigationEnd, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Session } from './core/services/session';

@Component({
  imports: [RouterOutlet, Navbar, Sidebar],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  readonly session = inject(Session);
  constructor() {
    effect(() => {
      if (!this.session.contextChanging())
        setTimeout(() => document.querySelector<HTMLElement>('main h1')?.focus());
    });
    inject(Router)
      .events.pipe(takeUntilDestroyed())
      .subscribe((event) => {
        if (event instanceof NavigationEnd) {
          setTimeout(() => document.querySelector<HTMLElement>('main h1')?.focus());
        }
      });
  }
}
