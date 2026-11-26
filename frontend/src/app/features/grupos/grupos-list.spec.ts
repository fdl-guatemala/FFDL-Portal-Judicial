import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { GruposListComponent } from './grupos-list';

describe('Listado visual de grupos: comportamiento conservado', () => {
  let http: HttpTestingController;
  const groups = Array.from({ length: 26 }, (_, index) => ({
    id: index + 1, codigo: `GR-${String(index + 1).padStart(3, '0')}`,
    nombre: index === 0 ? 'Nombre de grupo muy extenso para comprobar su presentación completa' : `Grupo ${index + 1}`,
    casoId: index === 1 ? null : index + 100, version: 0,
  }));

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: Session, useExisting: TestSession }],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TestSession).select(1);
  });
  afterEach(() => http.verify());

  async function create() {
    const fixture = TestBed.createComponent(GruposListComponent);
    await fixture.whenStable();
    return fixture;
  }

  it('conserva la tabla, nombres completos y enlaces solo para grupos vinculados', async () => {
    const fixture = await create();
    http.expectOne('/api/grupos').flush(groups);
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelectorAll('tbody tr')).toHaveLength(10);
    expect(root.textContent).toContain(groups[0].nombre);
    expect(root.querySelector('tbody a')?.getAttribute('href')).toBe('/casos/registrados/100');
    expect(root.querySelectorAll('tbody tr')[1].querySelector('a')).toBeNull();
    expect(root.querySelectorAll('tbody tr')[1].textContent).toContain('Sin expediente asociado');
    expect(root.querySelector('tbody tr[tabindex], tbody button')).toBeNull();
    expect(root.querySelector('a[href="/grupos/nuevo"]')).toBeNull();
  });

  it('mantiene siguiente, anterior, tamaño de página y búsqueda por código o nombre', async () => {
    const fixture = await create();
    http.expectOne('/api/grupos').flush(groups);
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    const buttons = root.querySelectorAll<HTMLButtonElement>('app-pagination button');
    expect(buttons[0].disabled).toBe(true);
    buttons[1].click();
    await fixture.whenStable();
    expect(root.querySelector('tbody td')?.textContent).toContain('GR-011');
    buttons[0].click();
    await fixture.whenStable();
    expect(root.querySelector('tbody td')?.textContent).toContain('GR-001');
    const size = root.querySelector<HTMLSelectElement>('app-pagination select')!;
    size.value = '25';
    size.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(root.querySelectorAll('tbody tr')).toHaveLength(25);
    const search = root.querySelector<HTMLInputElement>('input[type="search"]')!;
    for (const query of ['gr-026', 'nombre de grupo']) {
      search.value = query;
      search.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      expect(fixture.componentInstance.page()).toBe(1);
      expect(root.querySelectorAll('tbody tr')).toHaveLength(1);
    }
  });

  it('mantiene separados carga, fallo de consulta, reintento y resultado vacío', async () => {
    const fixture = await create();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('app-loading')).toBeTruthy();
    http.expectOne('/api/grupos').flush({}, { status: 500, statusText: 'Error' });
    await fixture.whenStable();
    expect(root.querySelector('[role="alert"]')).toBeTruthy();
    expect(root.querySelector('.empty')).toBeNull();
    root.querySelector<HTMLButtonElement>('button.secondary')!.click();
    http.expectOne('/api/grupos').flush([]);
    await fixture.whenStable();
    expect(root.querySelector('[role="alert"]')).toBeNull();
    expect(root.querySelector('.empty')?.textContent).toContain('No hay grupos');
  });

  it('conserva el bloqueo de consulta para una sesión sin lectura', async () => {
    TestBed.inject(TestSession).authenticated.set(false);
    const fixture = await create();
    http.expectNone('/api/grupos');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('No tiene permiso');
  });
});
