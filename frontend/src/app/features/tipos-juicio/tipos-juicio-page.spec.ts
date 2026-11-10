import { provideRouter } from '@angular/router';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { TiposJuicioPage } from './tipos-juicio-page';

describe('TiposJuicioPage', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [TiposJuicioPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('carga, busca, pagina y no incluye controles de escritura', () => {
    const fixture = TestBed.createComponent(TiposJuicioPage);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/tiposJuicio')
      .flush(
        Array.from({ length: 11 }, (_, i) => ({
          id: i + 1,
          nombre: i === 10 ? 'Ejecutivo' : 'Ordinario ' + i,
        })),
      );
    fixture.detectChanges();
    page.search({ target: { value: 'ejecutivo' } } as unknown as Event);
    expect(page.filtered().map((row) => row.nombre)).toEqual(['Ejecutivo']);
    page.query.set('');
    page.page.set(2);
    expect(page.rows()).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('form,button[type="submit"]')).toBeNull();
  });

  it('muestra vacío, error, reintento y denegación tras cerrar sesión', () => {
    const fixture = TestBed.createComponent(TiposJuicioPage);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/tiposJuicio').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay tipos de juicio registrados');
    fixture.componentInstance.retry.next();
    http.expectOne('/api/tiposJuicio').flush([{ id: 1, nombre: 'Ejecutivo' }]);
    fixture.detectChanges();
    fixture.componentInstance.retry.next();
    http.expectOne('/api/tiposJuicio').flush({}, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(
      'No se pudieron consultar los tipos de juicio',
    );
    TestBed.inject(TestSession).authenticated.set(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No tiene permiso');
  });
});
