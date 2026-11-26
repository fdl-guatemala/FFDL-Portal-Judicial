import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { Tabs } from './tabs';

describe('Indicador elástico de fichas', () => {
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); });

  async function render(reduced = false) {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const media = Object.assign(new EventTarget(), { matches: reduced });
    vi.stubGlobal('matchMedia', vi.fn(() => media));
    vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (this: HTMLElement) {
      let x = 10, y = 10, width = 600, height = 50;
      if (this.tagName === 'A') {
        const label = this.textContent?.trim();
        x = label === 'Datos financieros' ? 140 : 20;
        y = label === 'Documentos' ? 80 : 20;
        width = label === 'Datos financieros' ? 240 : 100;
        height = 40;
      } else if (this.classList.contains('selection-indicator')) {
        x = 20; y = 20; width = parseFloat(this.style.width) || 100; height = 40;
      }
      return { x, y, left: x, top: y, width, height, right: x + width, bottom: y + height,
        toJSON: () => ({}) } as DOMRect;
    });
    const fixture = TestBed.createComponent(Tabs);
    fixture.componentRef.setInput('tabs', [
      { key: 'general', label: 'General' },
      { key: 'finanzas', label: 'Datos financieros' },
      { key: 'documentos', label: 'Documentos' },
    ]);
    fixture.componentRef.setInput('active', 'general');
    fixture.detectChanges();
    await fixture.whenStable();
    const indicator: HTMLElement = fixture.nativeElement.querySelector('.selection-indicator');
    const animations: Animation[] = [];
    indicator.animate = vi.fn(() => {
      const animation = Object.assign(new EventTarget(), { cancel: vi.fn() }) as unknown as Animation;
      animations.push(animation);
      return animation;
    });
    return { fixture, indicator, animations, media };
  }

  it('mide anchuras y filas diferentes y conserva la selección semántica', async () => {
    const { fixture, indicator } = await render();
    expect(indicator.style.width).toBe('100px');
    expect(indicator.animate).not.toHaveBeenCalled();
    fixture.componentRef.setInput('active', 'finanzas');
    fixture.detectChanges(); await fixture.whenStable();
    expect(indicator.style.width).toBe('240px');
    expect(indicator.style.transform).toBe('translate(130px, 10px)');
    expect(indicator.animate).toHaveBeenCalledWith(expect.any(Array),
      expect.objectContaining({ duration: 260 }));
    fixture.componentRef.setInput('active', 'documentos');
    fixture.detectChanges(); await fixture.whenStable();
    expect(indicator.style.transform).toBe('translate(10px, 70px)');
    expect(fixture.nativeElement.querySelector('[aria-current="page"]').textContent).toContain('Documentos');
  });

  it('cancela movimientos anteriores al alternar y al activar movimiento reducido', async () => {
    const { fixture, animations, media } = await render();
    for (const active of ['finanzas', 'documentos', 'general']) {
      fixture.componentRef.setInput('active', active);
      fixture.detectChanges(); await fixture.whenStable();
    }
    expect(animations[0].cancel).toHaveBeenCalled();
    media.matches = true;
    media.dispatchEvent(new Event('change'));
    expect(animations.at(-1)!.cancel).toHaveBeenCalled();
  });

  it('posiciona sin animación con movimiento reducido', async () => {
    const { fixture, indicator } = await render(true);
    fixture.componentRef.setInput('active', 'finanzas');
    fixture.detectChanges(); await fixture.whenStable();
    expect(indicator.style.width).toBe('240px');
    expect(indicator.animate).not.toHaveBeenCalled();
  });
});
