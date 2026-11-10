import { provideRouter } from '@angular/router';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { OficialesPage } from './oficiales-page';

describe('OficialesPage', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [OficialesPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('carga, filtra, pagina y permanece en solo lectura', () => {
    const fixture = TestBed.createComponent(OficialesPage);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/oficiales')
      .flush(
        Array.from({ length: 11 }, (_, i) => ({
          id: i + 1,
          nombre: i === 10 ? 'Oficial especial' : 'Oficial ' + i,
        })),
      );
    fixture.detectChanges();
    page.search({ target: { value: 'especial' } } as unknown as Event);
    expect(page.filtered().map((row) => row.nombre)).toEqual(['Oficial especial']);
    page.query.set('');
    page.page.set(2);
    expect(page.rows()).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('form,button[type="submit"]')).toBeNull();
  });

  it('muestra vacío, error, reintento y cambio a sesión no autorizada', () => {
    const fixture = TestBed.createComponent(OficialesPage);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/oficiales').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay oficiales registrados');
    fixture.componentInstance.retry.next();
    http.expectOne('/api/oficiales').flush([{ id: 1, nombre: 'Oficial' }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Oficial');
    fixture.componentInstance.retry.next();
    http.expectOne('/api/oficiales').flush({}, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No se pudieron consultar los oficiales');
    TestBed.inject(TestSession).authenticated.set(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No tiene permiso');
  });
});
