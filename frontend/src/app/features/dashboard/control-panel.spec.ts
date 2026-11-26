import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ControlPanel } from './control-panel';
import { registrationFixture } from '../casos/registro/registro.testing';
import { CasoDto } from '../../core/models/expediente-api';

describe('Presentación del Panel de control', () => {
  let fixture: ComponentFixture<ControlPanel>;
  let http: HttpTestingController;
  const resources = ['casos', 'demandados', 'actuaciones', 'documentos', 'sucursales'];

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ControlPanel);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const root = () => fixture.nativeElement as HTMLElement;
  const settle = async () => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  function flush(cases: CasoDto[] = []) {
    http.expectOne('/api/casos').flush(cases);
    http.expectOne('/api/demandados').flush(registrationFixture.demandados);
    http.expectOne('/api/actuaciones').flush([]);
    http.expectOne('/api/documentos').flush([]);
    http.expectOne('/api/sucursales').flush([
      { id: 1, codigo: 'CEN', nombre: 'Sucursal de nombre extenso para comprobar el espacio disponible' },
      { id: 2, codigo: 'SUR', nombre: 'Sur' },
    ]);
  }

  it('conserva el aviso de carga y no convierte los indicadores en controles', async () => {
    expect(root().querySelector('[role="status"]')?.textContent).toContain('Cargando');
    expect(root().querySelector('.metrics')?.getAttribute('aria-busy')).toBe('true');
    expect(root().querySelectorAll('.card')).toHaveLength(4);
    expect(root().querySelector('.card a, .card button, .card[tabindex]')).toBeNull();
    flush();
    await settle();
    expect(root().querySelector('[role="status"]')).toBeNull();
    expect(root().querySelector('.metrics')?.getAttribute('aria-busy')).toBe('false');
  });

  it('presenta cantidades grandes sin alterar conteos ni anchos calculados', async () => {
    const cases = Array.from({ length: 1234 }, (_, index) => ({
      ...registrationFixture.caso, id: index + 1, sucursalId: index < 1000 ? 1 : 2,
    }));
    flush(cases);
    await settle();
    expect(root().querySelector('.metric-count')?.textContent).toBe('1,234');
    expect(fixture.componentInstance.kpis()[0].count).toBe(1234);
    const branches = root().querySelectorAll('.branch');
    expect(branches).toHaveLength(2);
    expect(branches[0].querySelector('.branch-name')?.textContent).toContain('nombre extenso');
    expect(branches[0].querySelector('.branch-count')?.textContent).toBe('1,000');
    expect(branches[0].querySelector<HTMLElement>('.bar')?.style.width).toBe('100%');
    expect(parseFloat(branches[1].querySelector<HTMLElement>('.bar')!.style.width)).toBeCloseTo(23.4);
    expect(branches[0].querySelector('.track')?.getAttribute('aria-hidden')).toBe('true');
  });

  it('conserva los cinco pendientes, su orden, descripciones, estados y destinos', async () => {
    flush(Array.from({ length: 6 }, (_, index) => ({
      ...registrationFixture.caso, id: index + 1, correlativo: index + 100,
      ultimaGestion: index === 5 ? '2026-11-10' : null,
      demandaPresentada: index === 4,
    })));
    await settle();
    const links = root().querySelectorAll<HTMLAnchorElement>('.pending');
    expect(links).toHaveLength(5);
    expect(links[0].getAttribute('href')).toBe('/casos/6');
    expect(links[4].getAttribute('href')).toBe('/casos/2');
    expect(links[0].textContent).toContain('Caso 105');
    expect(links[0].querySelector('small')?.textContent).toBe('2026-11-10');
    expect(links[0].querySelector('.badge')?.textContent).toBe('Revisar');
    expect(links[1].querySelector('.badge.done')?.textContent).toBe('Hecho');
    expect(links[1].querySelector('small')?.textContent).toBe('Demanda presentada');
    expect(links[0].textContent).toContain('Ver expediente');
  });

  it('presenta la ausencia real de registros con los textos existentes', async () => {
    for (const resource of resources) http.expectOne(`/api/${resource}`).flush([]);
    await settle();
    expect([...root().querySelectorAll('.metric-count')].map((node) => node.textContent)).toEqual(['0', '0', '0', '0']);
    expect(root().querySelectorAll('.empty')).toHaveLength(2);
    expect(root().textContent).toContain('No hay sucursales con expedientes visibles.');
    expect(root().textContent).toContain('No hay expedientes pendientes.');
    expect(root().querySelector('.pending')).toBeNull();
  });

  it('documenta sin corregir que las consultas fallidas siguen convirtiéndose en listas vacías', async () => {
    for (const resource of resources) {
      http.expectOne(`/api/${resource}`).flush({}, { status: 500, statusText: 'Server Error' });
    }
    await settle();
    expect(fixture.componentInstance.loading()).toBe(false);
    expect(fixture.componentInstance.error()).toBe('');
    expect(root().querySelectorAll('.empty')).toHaveLength(2);
  });

  it('conserva el mensaje de error existente y su anuncio accesible', async () => {
    flush();
    fixture.componentInstance.error.set('No fue posible cargar los indicadores autorizados.');
    await settle();
    expect(root().querySelector('[role="alert"]')?.textContent).toContain('No fue posible cargar');
  });
});
