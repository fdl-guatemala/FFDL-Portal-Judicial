import { Directive, DestroyRef, ElementRef, afterNextRender, inject, signal } from '@angular/core';

@Directive({
  selector: '[appDesplazamientoTabla]',
  exportAs: 'desplazamientoTabla',
})
export class DesplazamientoTabla {
  readonly disponible = signal(false);

  constructor() {
    const elemento = inject(ElementRef<HTMLElement>).nativeElement;
    const destroy = inject(DestroyRef);
    afterNextRender(() => {
      const medir = () => this.disponible.set(elemento.scrollWidth > elemento.clientWidth);
      medir();
      if (typeof ResizeObserver === 'undefined') return;
      const observador = new ResizeObserver(medir);
      observador.observe(elemento);
      const tabla = elemento.querySelector('table');
      if (tabla) observador.observe(tabla);
      destroy.onDestroy(() => observador.disconnect());
    });
  }
}
