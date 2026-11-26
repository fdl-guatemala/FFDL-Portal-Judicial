import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { NavigationEnd, PRIMARY_OUTLET, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map, startWith } from 'rxjs';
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
        @if (session.canVisit('/importaciones/excel-abogado')) {
          <li class="catalog-group" (keydown.escape)="closeImports($event)">
            <button #importToggle type="button" class="catalog-toggle"
              [class.active]="activeImport() !== null"
              [attr.aria-expanded]="importsOpen()"
              aria-controls="sidebar-imports"
              (click)="importsOpen.set(!importsOpen())">
              <span>Importaciones</span>
              <span class="catalog-chevron" [class.open]="importsOpen()" aria-hidden="true">›</span>
            </button>
            <ul id="sidebar-imports" class="catalog-submenu" [hidden]="!importsOpen()">
              @for (link of visibleImports(); track link[0]) {
                <li><a [routerLink]="link[0]" routerLinkActive="active"
                  [routerLinkActiveOptions]="{ paths: 'exact', queryParams: 'ignored', matrixParams: 'ignored', fragment: 'ignored' }"
                  ariaCurrentWhenActive="page">{{ link[1] }}</a></li>
              }
            </ul>
          </li>
        }
        @if (visibleCatalogs().length) {
          <li #catalogGroup class="catalog-group"
            (pointerenter)="onCatalogPointerEnter($event)"
            (pointerleave)="leaveCatalog()"
            (focusin)="catalogFocusIn($event)"
            (focusout)="catalogFocusOut($event)"
            (keydown.escape)="closeCatalog($event)">
            <button #catalogToggle type="button" class="catalog-toggle"
              [class.active]="activeCatalog() !== null"
              [attr.aria-expanded]="catalogOpen()"
              aria-controls="sidebar-catalogs"
              (click)="toggleCatalog()">
              <span>Catálogo judicial</span>
              <span class="catalog-chevron" [class.open]="catalogOpen()" aria-hidden="true">›</span>
            </button>
            <ul id="sidebar-catalogs" class="catalog-submenu" [hidden]="!catalogOpen()">
              @for (link of visibleCatalogs(); track link[0]) {
                <li><a [routerLink]="'/' + link[0]" routerLinkActive="active"
                  ariaCurrentWhenActive="page">{{ link[1] }}</a></li>
              }
            </ul>
          </li>
        }
        @if (session.canVisit('/auditoria')) {
          <li><a routerLink="/auditoria" routerLinkActive="active"
            ariaCurrentWhenActive="page">Auditoría</a></li>
        }
      </ul>
    </div>
  </nav>`,
})
export class Sidebar {
  readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly url = toSignal(this.router.events.pipe(
    filter(event => event instanceof NavigationEnd), map(event => event.urlAfterRedirects),
    startWith(this.router.url),
  ), { requireSync: true });
  private readonly catalogGroup = viewChild<ElementRef<HTMLElement>>('catalogGroup');
  private readonly catalogToggle = viewChild<ElementRef<HTMLButtonElement>>('catalogToggle');
  private readonly importToggle = viewChild<ElementRef<HTMLButtonElement>>('importToggle');
  readonly importsOpen = signal(false);
  readonly imports = [
    ['/importaciones/excel-abogado', 'Excel del abogado'],
    ['/importaciones/revision', 'Revisión de migración'],
  ] as const;
  readonly visibleImports = computed(() => this.imports.filter(link => this.session.canVisit(link[0])));
  readonly activeImport = computed(() => {
    const path = this.url().split(/[?#]/, 1)[0];
    return this.visibleImports().find(link => link[0] === path)?.[0] ?? null;
  });
  private readonly expanded = signal(false);
  private readonly hovered = signal(false);
  private readonly focusInside = signal(false);
  private readonly suppressHover = signal(false);
  readonly catalogs = [
    ['estados', 'Estados'],
    ['tipos-juicio', 'Tipos de juicio'],
    ['tipos-garantia', 'Tipos de garantía'],
    ['oficiales', 'Oficiales'],
    ['juzgados', 'Juzgados'],
    ['categorias-documentos', 'Categorías de documento'],
  ] as const;
  readonly visibleCatalogs = computed(() => this.catalogs.filter(link => this.session.canVisit('/' + link[0])));
  readonly activeCatalog = computed(() => {
    const first = this.router.parseUrl(this.url()).root.children[PRIMARY_OUTLET]?.segments[0]?.path;
    return this.visibleCatalogs().find(link => link[0] === first)?.[0] ?? null;
  });
  readonly catalogOpen = computed(() => this.expanded()
    || (!this.suppressHover() && (this.hovered() || this.focusInside())));

  constructor() {
    effect(() => this.importsOpen.set(this.activeImport() !== null));
    effect(() => {
      this.expanded.set(this.activeCatalog() !== null);
      this.hovered.set(false);
      this.focusInside.set(false);
      this.suppressHover.set(false);
    });
  }

  closeImports(event: Event) {
    if (!this.importsOpen()) return;
    event.preventDefault();
    event.stopPropagation();
    this.importsOpen.set(false);
    this.importToggle()?.nativeElement.focus();
  }

  onCatalogPointerEnter(event: PointerEvent) {
    if (event.pointerType === 'mouse'
        && window.matchMedia?.('(hover: hover) and (pointer: fine)').matches) this.hovered.set(true);
  }

  leaveCatalog() {
    this.hovered.set(false);
    this.suppressHover.set(false);
  }

  toggleCatalog() {
    const open = !this.expanded();
    this.expanded.set(open);
    this.hovered.set(false);
    this.focusInside.set(false);
    this.suppressHover.set(!open);
  }

  catalogFocusIn(event: FocusEvent) {
    if (event.target !== this.catalogToggle()?.nativeElement) this.focusInside.set(true);
  }

  catalogFocusOut(event: FocusEvent) {
    if (!(event.relatedTarget instanceof Node)
        || !this.catalogGroup()?.nativeElement.contains(event.relatedTarget)) this.focusInside.set(false);
  }

  closeCatalog(event: Event) {
    if (!this.catalogOpen()) return;
    event.preventDefault();
    event.stopPropagation();
    this.expanded.set(false);
    this.hovered.set(false);
    this.focusInside.set(false);
    this.suppressHover.set(true);
    this.catalogToggle()?.nativeElement.focus();
  }
  readonly workspace = [
    ['panel-control', 'Panel de control'],
    ['dashboard', 'Resumen'],
    ['casos', 'Casos'],
    ['actuaciones', 'Actuaciones'],
    ['grupos', 'Grupos'],
    ['reportes', 'Reportes'],
  ];
  readonly administration = [
    ['usuarios', 'Usuarios y roles'],
    ['legacy-financiero', 'Importación financiera'],
    ['sucursales', 'Sucursales'],
  ];
}
