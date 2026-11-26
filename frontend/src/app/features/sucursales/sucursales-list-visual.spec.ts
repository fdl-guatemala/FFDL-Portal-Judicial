import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { SucursalesListComponent } from './sucursales-list';

describe('Presentación del listado de sucursales', () => {
  let http: HttpTestingController;
  const branches = [{ id: 1, codigo: 'CEN', nombre: 'Sucursal con nombre extenso que debe mostrarse completo' },
    { id: 2, codigo: 'SUR', nombre: 'Sur' }];
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(),
      provideHttpClientTesting(), { provide: Session, useExisting: TestSession }] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TestSession).select(1);
  });
  afterEach(() => http.verify());

  it('conserva búsqueda y resultados completos sin incorporar paginación', async () => {
    const fixture = TestBed.createComponent(SucursalesListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush(branches);
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain(branches[0].nombre);
    expect(root.querySelectorAll('tbody tr')).toHaveLength(2);
    expect(root.querySelector('app-pagination')).toBeNull();
    expect(root.querySelector('tbody tr[tabindex]')).toBeNull();
    const search = root.querySelector<HTMLInputElement>('input[type="search"]')!;
    search.value = 'sur'; search.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(root.querySelectorAll('tbody tr')).toHaveLength(1);
    search.value = 'sin coincidencias'; search.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(root.querySelector('.empty')?.textContent).toContain('No hay resultados para la búsqueda.');
  });

  it('mantiene destinos y cancelación de eliminación sin solicitudes de escritura', async () => {
    const fixture = TestBed.createComponent(SucursalesListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush(branches);
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(root.querySelector('.primary')?.getAttribute('href')).toBe('/sucursales/nuevo');
    root.querySelector<HTMLButtonElement>('.header-actions button')!.click();
    expect(navigate).toHaveBeenCalledWith(['/sucursales/correlativos']);
    root.querySelector<HTMLButtonElement>('tbody .secondary')!.click();
    expect(navigate).toHaveBeenCalledWith(['/sucursales', 1, 'editar']);
    const open = vi.spyOn(fixture.componentInstance.dialog(), 'open').mockImplementation(() => undefined);
    root.querySelector<HTMLButtonElement>('tbody .danger')!.click();
    expect(open).toHaveBeenCalledOnce();
    fixture.componentInstance.cancelDelete();
    expect(fixture.componentInstance.pending()).toBeNull();
    http.expectNone(request => request.method !== 'GET');
  });

  it('conserva la alerta existente al fallar la consulta', async () => {
    const fixture = TestBed.createComponent(SucursalesListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush({}, { status: 500, statusText: 'Error' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')?.textContent)
      .toContain('No se pudieron consultar las sucursales.');
  });
});
