import { Component, DestroyRef, ElementRef, afterNextRender, afterRenderEffect, inject, input, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { INDICATOR_DURATION, INDICATOR_EASING, INDICATOR_STEPS } from './indicator-motion';
export interface Tab {
  key: string;
  label: string;
}
@Component({
  selector: 'app-tabs',
  imports: [RouterLink],
  template: ` <nav #navigation class="tabs" aria-label="Secciones del expediente">
    <span #indicator class="selection-indicator" aria-hidden="true"></span>
    @for (tab of tabs(); track tab.key) {
      <a
        [routerLink]="[]"
        [queryParams]="{ tab: tab.key }"
        queryParamsHandling="merge"
        [class.active]="active() === tab.key"
        [attr.aria-current]="active() === tab.key ? 'page' : null"
        >{{ tab.label }}</a
      >
    }
  </nav>`,
  styles: `
    .tabs { position: relative; isolation: isolate; }
    .selection-indicator {
      position: absolute; top: 0; left: 0; visibility: hidden;
      background: #fff5d7; border-radius: 7px; pointer-events: none;
      transform-origin: left center;
    }
    .tabs a { position: relative; }
  `,
})
export class Tabs {
  readonly tabs = input.required<Tab[]>();
  readonly active = input.required<string>();
  private readonly navigation = viewChild.required<ElementRef<HTMLElement>>('navigation');
  private readonly indicator = viewChild.required<ElementRef<HTMLElement>>('indicator');
  private initialized = false;
  private animation?: Animation;
  private geometry?: { x: number; y: number; width: number; height: number };

  constructor() {
    afterRenderEffect(() => {
      this.active();
      this.tabs();
      this.positionIndicator(true);
    });
    const destroy = inject(DestroyRef);
    afterNextRender(() => {
      const nav = this.navigation().nativeElement;
      const observer = typeof ResizeObserver === 'undefined' ? undefined
        : new ResizeObserver(() => this.positionIndicator(false));
      observer?.observe(nav);
      nav.querySelectorAll('a').forEach(link => observer?.observe(link));
      const resize = () => this.positionIndicator(false);
      window.addEventListener('resize', resize);
      destroy.onDestroy(() => {
        observer?.disconnect();
        window.removeEventListener('resize', resize);
        this.animation?.cancel();
      });
    });
  }

  private positionIndicator(animate: boolean) {
    const nav = this.navigation().nativeElement;
    const target = nav.querySelector<HTMLElement>('a.active');
    const indicator = this.indicator().nativeElement;
    if (!target) {
      this.animation?.cancel();
      indicator.style.visibility = 'hidden';
      this.initialized = false;
      return;
    }
    const bounds = nav.getBoundingClientRect();
    const next = target.getBoundingClientRect();
    if (!next.width || !next.height) return;
    const previous = indicator.getBoundingClientRect();
    const x = next.left - bounds.left - nav.clientLeft + nav.scrollLeft;
    const y = next.top - bounds.top - nav.clientTop + nav.scrollTop;
    // ResizeObserver may report the layout already measured after selection.
    // Do not cancel an in-flight animation unless its destination really changed.
    const geometry = { x, y, width: next.width, height: next.height };
    if (!animate && this.initialized && this.geometry
        && Object.entries(geometry).every(([key, value]) =>
          Math.abs(value - this.geometry![key as keyof typeof geometry]) < 0.5)) return;
    this.geometry = geometry;
    const oldX = previous.left - bounds.left - nav.clientLeft + nav.scrollLeft;
    const oldY = previous.top - bounds.top - nav.clientTop + nav.scrollTop;
    this.animation?.cancel();
    indicator.style.width = `${next.width}px`;
    indicator.style.height = `${next.height}px`;
    indicator.style.transform = `translate(${x}px, ${y}px)`;
    indicator.style.visibility = 'visible';
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)');
    if (animate && this.initialized && reduced && !reduced.matches && typeof indicator.animate === 'function') {
      const animation = indicator.animate([
        { transform: `translate(${oldX}px, ${oldY}px) scaleX(${previous.width / next.width})`, offset: 0 },
        ...INDICATOR_STEPS.map(step => ({
          transform: `translate(${x}px, ${y}px) scaleX(${step.scale})`, offset: step.offset,
        })),
      ], { duration: INDICATOR_DURATION, easing: INDICATOR_EASING });
      this.animation = animation;
      const stop = () => { if (reduced.matches) animation.cancel(); };
      reduced.addEventListener('change', stop);
      const cleanup = () => reduced.removeEventListener('change', stop);
      animation.addEventListener('finish', cleanup, { once: true });
      animation.addEventListener('cancel', cleanup, { once: true });
    }
    this.initialized = true;
  }
}
