import { Component, DestroyRef, ElementRef, afterNextRender, afterRenderEffect, inject, input, viewChild, viewChildren } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/services/session';
import { HorizontalIndicatorMotion } from '../../components/tabs/indicator-motion';

interface CatalogTab {
  label: string;
  path: string;
}

@Component({
  selector: 'app-catalogos-header',
  imports: [RouterLink],
  template: `
    <header class="catalog-header">
      <nav class="breadcrumb" aria-label="Ruta de navegación">
        Portal judicial <span aria-hidden="true">/</span> Catálogos
      </nav>
      <h1 tabindex="-1">Catálogos judiciales</h1>
      <div class="catalog-actions">
        @if (canCreate()) {
          <a class="primary" [routerLink]="createPath()">+ Nuevo registro</a>
        }
      </div>
      <nav #navigation class="catalog-tabs" aria-label="Catálogos judiciales">
        @for (tab of tabs; track tab.path) {
          @if (session.canVisit(tab.path)) {
          <a
            #tabLink
            [routerLink]="tab.path"
            [class.active]="active() === tab.path"
            [attr.aria-current]="active() === tab.path ? 'page' : null"
          >
            <span>{{ tab.label }}</span>
          </a>
          }
        }
        <span #indicator class="catalog-indicator" aria-hidden="true"></span>
      </nav>
    </header>
  `,
  styles: `
    :host {
      display: block;
      color: #00234b;
    }
    .catalog-header {
      margin: 0 0 24px;
    }
    .breadcrumb {
      display: flex;
      gap: 8px;
      padding: 0;
      margin: 0 0 12px;
      color: #526581;
      font-size: 12px;
    }
    h1 {
      margin: 0 0 22px;
      color: #00234b;
      font-size: 30px;
      font-weight: 700;
      line-height: 1.2;
      letter-spacing: -0.6px;
    }
    .primary {
      display: inline-flex;
      align-items: center;
      min-height: 40px;
      margin: 0 0 20px;
      padding: 10px 16px;
      border-radius: 7px;
      background: #00234b;
      color: #fff;
      font-size: 12px;
      font-weight: 600;
      text-decoration: none;
    }
    .catalog-actions {
      min-height: 60px;
    }
    .primary:hover {
      background: #173d68;
    }
    .primary:focus-visible {
      outline: 3px solid #285e9a;
      outline-offset: 2px;
    }
    .catalog-tabs {
      position: relative;
      display: flex;
      gap: 4px;
      overflow-x: auto;
      border-bottom: 1px solid #dbe5f2;
      padding: 0;
      scrollbar-width: thin;
    }
    .catalog-tabs a {
      flex: 0 0 auto;
      min-height: 44px;
      padding: 11px 16px;
      border-bottom: 3px solid transparent;
      color: #526581;
      font-size: 13px;
      font-weight: 600;
      text-decoration: none;
      white-space: nowrap;
    }
    .catalog-tabs a:hover {
      color: #00234b;
      background: #f5f7fb;
    }
    .catalog-tabs a.active {
      color: #00234b;
    }
    .catalog-indicator {
      position: absolute;
      left: 0;
      bottom: 0;
      height: 3px;
      background: #ffde6a;
      pointer-events: none;
      visibility: hidden;
      transform-origin: left center;
    }
    .catalog-tabs a:focus-visible {
      outline: 3px solid #285e9a;
      outline-offset: -3px;
    }
    @media (max-width: 600px) {
      h1 {
        font-size: 26px;
        margin-bottom: 16px;
      }
      .catalog-tabs a {
        min-height: 42px;
        padding-inline: 13px;
      }
    }
  `,
})
export class CatalogosHeader {
  readonly session = inject(Session);
  readonly active = input.required<string>();
  readonly canCreate = input(false);
  readonly createPath = input('');
  private readonly navigation = viewChild.required<ElementRef<HTMLElement>>('navigation');
  private readonly indicator = viewChild.required<ElementRef<HTMLElement>>('indicator');
  private readonly links = viewChildren<ElementRef<HTMLElement>>('tabLink');
  private readonly motion = new HorizontalIndicatorMotion();
  private observer?: ResizeObserver;

  constructor() {
    afterRenderEffect(() => {
      this.active();
      const links = this.links();
      this.positionIndicator(true);
      this.observer?.disconnect();
      this.observer?.observe(this.navigation().nativeElement);
      links.forEach(link => this.observer?.observe(link.nativeElement));
    });
    const destroy = inject(DestroyRef);
    afterNextRender(() => {
      const nav = this.navigation().nativeElement;
      const align = () => this.positionIndicator(false);
      this.observer = typeof ResizeObserver === 'undefined' ? undefined : new ResizeObserver(align);
      this.observer?.observe(nav);
      this.links().forEach(link => this.observer?.observe(link.nativeElement));
      window.addEventListener('resize', align);
      nav.addEventListener('scroll', align, { passive: true });
      destroy.onDestroy(() => {
        this.observer?.disconnect();
        window.removeEventListener('resize', align);
        nav.removeEventListener('scroll', align);
        this.motion.cancel();
      });
    });
  }

  private positionIndicator(animate: boolean) {
    const nav = this.navigation().nativeElement;
    this.motion.position(nav, nav.querySelector<HTMLElement>('a.active > span'),
      this.indicator().nativeElement, animate);
  }
  readonly tabs: CatalogTab[] = [
    { label: 'Estados', path: '/estados' },
    { label: 'Tipos de juicio', path: '/tipos-juicio' },
    { label: 'Tipos de garantía', path: '/tipos-garantia' },
    { label: 'Oficiales', path: '/oficiales' },
    { label: 'Juzgados', path: '/juzgados' },
    { label: 'Categorías de documento', path: '/categorias-documentos' },
  ];
}
