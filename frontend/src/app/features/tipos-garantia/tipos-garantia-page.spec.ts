import { provideRouter } from '@angular/router';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { TiposGarantiaPage } from './tipos-garantia-page';

describe('TiposGarantiaPage', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [TiposGarantiaPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('carga, filtra, pagina y no ofrece escritura', () => {
    const fixture = TestBed.createComponent(TiposGarantiaPage);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/tiposGarantia')
      .flush(
        Array.from({ length: 11 }, (_, i) => ({
          id: i + 1,
          nombre: i === 10 ? 'Hipotecaria' : 'Prendaria ' + i,
        })),
      );
    fixture.detectChanges();
    page.search({ target: { value: 'hipotecaria' } } as unknown as Event);
    expect(page.filtered().map((row) => row.nombre)).toEqual(['Hipotecaria']);
    page.query.set('');
    page.page.set(2);
    expect(page.rows()).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('form,button[type="submit"]')).toBeNull();
  });

  it('muestra vacío, error, reintento y denegación tras cerrar sesión', () => {
    const fixture = TestBed.createComponent(TiposGarantiaPage);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/tiposGarantia').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay tipos de garantía registrados');
    fixture.componentInstance.retry.next();
    http.expectOne('/api/tiposGarantia').flush([{ id: 1, nombre: 'Hipotecaria' }]);
    fixture.detectChanges();
    fixture.componentInstance.retry.next();
    http.expectOne('/api/tiposGarantia').flush({}, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(
      'No se pudieron consultar los tipos de garantía',
    );
    TestBed.inject(TestSession).authenticated.set(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No tiene permiso');
  });
});
