import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map, startWith } from 'rxjs';
import { Session } from '../../core/services/session';
import { catalogues } from '../../core/services/permissions';
import { Entity } from '../../core/models/prototype';
import { CatalogosHeader } from './catalogos-header';

@Component({
  imports: [CatalogosHeader, RouterOutlet],
  template: `
    <app-catalogos-header [active]="activePath()" [canCreate]="canCreate()"
      [createPath]="activePath() + '/nuevo'" />
    <router-outlet />
  `,
  styles: ':host { display: block; min-width: 0; }',
})
export class CatalogosShell {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly session = inject(Session);
  private readonly context = toSignal(this.router.events.pipe(
    filter(event => event instanceof NavigationEnd),
    map(() => this.readContext()),
    startWith(this.readContext()),
  ));
  readonly activePath = computed(() => '/' + (this.context()?.key ?? ''));
  readonly canCreate = computed(() => {
    const context = this.context();
    return !!context && context.list && context.key !== 'estados'
      && catalogues.includes(context.key)
      && this.session.canWrite(context.key as Entity, true);
  });

  private readContext() {
    let leaf = this.route.snapshot;
    while (leaf.firstChild) leaf = leaf.firstChild;
    return { key: String(leaf.data['catalogKey'] ?? ''), list: leaf.routeConfig?.path === '' };
  }
}
