import { TestBed } from '@angular/core/testing';
import { Pagination } from './pagination';

describe('Pie de tabla de expedientes', () => {
  function mount(total = 28) {
    const f = TestBed.createComponent(Pagination);
    f.componentRef.setInput('total', total);
    f.componentRef.setInput('integrated', true);
    f.componentRef.setInput('size', 5);
    f.componentRef.setInput('sizes', [5, 10, 25, 50]);
    f.detectChanges();
    return f;
  }
  it('muestra el rango real y botones compactos dentro del pie blanco', () => {
    const f = mount(),
      root = f.nativeElement as HTMLElement;
    expect(root.querySelector('.table-footer [role=status]')?.textContent).toContain(
      'Mostrando 1–5 de 28 expedientes',
    );
    expect(root.querySelector('button')?.disabled).toBe(true);
    (root.querySelectorAll('button')[1] as HTMLButtonElement).click();
    f.detectChanges();
    expect(f.componentInstance.page()).toBe(2);
    expect(root.querySelector('[role=status]')?.textContent).toContain(
      'Mostrando 6–10 de 28 expedientes',
    );
  });
  it('limita el final del rango al total y reinicia al cambiar tamaño', () => {
    const f = mount();
    f.componentInstance.page.set(6);
    f.detectChanges();
    const root = f.nativeElement as HTMLElement;
    expect(root.querySelector('[role=status]')?.textContent).toContain('26–28');
    expect((root.querySelectorAll('button')[1] as HTMLButtonElement).disabled).toBe(true);
    const select = root.querySelector('select')!;
    select.value = '10';
    select.dispatchEvent(new Event('change'));
    f.detectChanges();
    expect(f.componentInstance.page()).toBe(1);
    expect(f.componentInstance.size()).toBe(10);
  });
  it('muestra el tamaño inicial aunque no sea la primera opción', () => {
    const f = TestBed.createComponent(Pagination);
    f.componentRef.setInput('total', 80);
    f.componentRef.setInput('integrated', true);
    f.componentRef.setInput('sizes', [25, 50, 100]);
    f.componentRef.setInput('size', 50);
    f.detectChanges();
    const select = f.nativeElement.querySelector('select') as HTMLSelectElement;
    expect(select.value).toBe('50');
  });
  it('un conjunto vacío no anuncia registros inexistentes', () => {
    const f = mount(0);
    expect((f.nativeElement as HTMLElement).textContent).toContain(
      'Mostrando 0–0 de 0 expedientes',
    );
  });
  it('conserva el modo previo de paginación para otros módulos', () => {
    const f = TestBed.createComponent(Pagination);
    f.componentRef.setInput('total', 15);
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Página 1 de 2');
    expect(f.componentInstance.sizes()).toEqual([10, 25, 50]);
  });
});
