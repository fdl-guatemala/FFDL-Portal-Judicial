import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { ExpedientesTable } from './expedientes-table';
import { RegistroResultado } from '../registro/resultado';
import { registrationFixture } from '../registro/registro.testing';

describe('Tabla compacta y navegación real', () => {
  function mount() {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const f = TestBed.createComponent(ExpedientesTable);
    f.componentRef.setInput('fields', [
      { key: 'sucursalId', label: 'Sucursal' },
      { key: 'correlativo', label: 'Correlativo' },
      { key: 'demandados', label: 'Demandados' },
      { key: 'estadoId', label: 'Estado' },
    ]);
    f.componentRef.setInput('rows', [
      {
        id: 80,
        sucursalId: 'Central',
        correlativo: 10,
        demandados: 'Persona A, Persona B',
        estadoId: 'En proceso',
        estadoFinal: false,
      },
      {
        id: 81,
        sucursalId: 'Norte',
        correlativo: 10,
        demandados: 'Persona C',
        estadoId: 'Archivado',
        estadoFinal: true,
      },
    ]);
    f.detectChanges();
    return f;
  }
  it('clic o toque en cualquier celda abre el ID real sin duplicar casos por demandado', () => {
    const f = mount(),
      router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const rows = f.nativeElement.querySelectorAll('tbody tr') as NodeListOf<HTMLTableRowElement>;
    expect(rows.length).toBe(2);
    rows[0].querySelectorAll('td')[2].click();
    expect(navigate).toHaveBeenCalledExactlyOnceWith(['/casos/registrados', 80]);
    expect(rows[0].textContent).toContain('Persona A, Persona B');
  });
  it.each(['Enter', ' '])('abre la fila con %s y evita desplazamiento por Espacio', (key) => {
    const f = mount(),
      navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const row = f.nativeElement.querySelectorAll('tbody tr')[1] as HTMLTableRowElement;
    const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
    row.focus();
    row.dispatchEvent(event);
    expect(document.activeElement).toBe(row);
    expect(row.tabIndex).toBe(0);
    expect(row.getAttribute('aria-label')).toContain('ID 81');
    expect(navigate).toHaveBeenCalledExactlyOnceWith(['/casos/registrados', 81]);
    expect(event.defaultPrevented).toBe(true);
  });
  it('conserva el enlace nativo y no duplica la navegación al pulsarlo', () => {
    const f = mount(),
      router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const native = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    const link = f.nativeElement.querySelector('a') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe('/casos/registrados/80');
    link.click();
    expect(navigate).not.toHaveBeenCalled();
    expect(native).toHaveBeenCalledTimes(1);
  });
  it('no intercepta combinaciones modificadas sobre la fila', () => {
    const f = mount(),
      navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    f.nativeElement
      .querySelector('tbody td')
      .dispatchEvent(new MouseEvent('click', { bubbles: true, ctrlKey: true }));
    expect(navigate).not.toHaveBeenCalled();
  });
  it('presenta etiquetas con los nombres reales sin inferir estados por esFinal', () => {
    const f = mount();
    const badges = f.nativeElement.querySelectorAll('.state-badge') as NodeListOf<HTMLElement>;
    expect([...badges].map((b) => b.textContent?.trim())).toEqual(['En proceso', 'Archivado']);
    expect(badges[0].classList.contains('state-process')).toBe(true);
    expect(badges[1].classList.contains('state-process')).toBe(false);
    expect(f.nativeElement.querySelector('caption')?.textContent).toContain('una fila por caso');
    expect(f.nativeElement.querySelectorAll('th[scope="col"]').length).toBe(4);
  });
  it('un estado ausente muestra Sin información sin asignarle estado ni color de cancelado', () => {
    const f = mount();
    f.componentRef.setInput('rows', [
      {
        id: 90,
        sucursalId: 'Central',
        correlativo: 2,
        demandados: '',
        estadoId: null,
        estadoFinal: null,
      },
    ]);
    f.detectChanges();
    const badge = f.nativeElement.querySelector('.state-badge') as HTMLElement;
    expect(badge.textContent?.trim()).toBe('Sin información');
    expect(badge.classList.contains('state-cancelled')).toBe(false);
    expect(badge.textContent).not.toContain('Cancelado');
  });
  it.each([
    ['En proceso', 'state-process'],
    ['Presentada', 'state-presented'],
    ['Cancelado', 'state-cancelled'],
  ])('representa %s con su etiqueta y conserva el nombre recibido', (name, className) => {
    const f = mount();
    f.componentRef.setInput('fields', [{ key: 'estadoId', label: 'Estado' }]);
    f.componentRef.setInput('rows', [
      { id: 80, sucursalId: 'Central', correlativo: 10, estadoId: name },
    ]);
    f.detectChanges();
    const badge = (f.nativeElement as HTMLElement).querySelector('.state-badge')!;
    expect(badge.textContent?.trim()).toBe(name);
    expect(badge.classList.contains(className)).toBe(true);
    expect(badge.getAttribute('href')).toBe('/casos/registrados/80');
  });
});

describe('Ficha real con varios demandados', () => {
  it('identifica todos los demandados por nombre e ID, sin repartir ni agregar importes', () => {
    const f = TestBed.createComponent(RegistroResultado);
    f.componentRef.setInput('data', {
      ...registrationFixture,
      demandados: [
        registrationFixture.demandados[0],
        {
          ...registrationFixture.demandados[0],
          id: 91,
          nombre: 'Segunda persona',
          totalCobrar: null,
        },
      ],
    });
    f.detectChanges();
    const root = f.nativeElement as HTMLElement;
    expect(root.querySelector('#result-person-90')?.textContent).toBe('Persona real');
    expect(root.querySelector('#result-person-91')?.textContent).toBe('Segunda persona');
    expect(root.querySelectorAll('section[aria-labelledby^="result-person-"]').length).toBe(2);
    expect(root.textContent).toContain('Desconocido');
  });
});
