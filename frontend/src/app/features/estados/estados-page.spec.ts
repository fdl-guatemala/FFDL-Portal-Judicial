import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { EstadosPage } from './estados-page';

describe('EstadosPage', () => {
  beforeEach(() => TestBed.configureTestingModule({
    imports: [EstadosPage],
    providers: [provideHttpClient(), provideHttpClientTesting(), { provide: Session, useExisting: TestSession }],
  }));
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('carga, busca, pagina y no ofrece escritura', () => {
    const fixture = TestBed.createComponent(EstadosPage);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/estados').flush(Array.from({ length: 11 }, (_, i) => ({ id: i + 1, nombre: i === 10 ? 'Cerrado' : 'Activo ' + i, esFinal: i === 10 })));
    fixture.detectChanges();
    page.search({ target: { value: 'cerrado' } } as unknown as Event);
    expect(page.filtered().map((row) => row.nombre)).toEqual(['Cerrado']);
    page.query.set('');
    page.size.set(10);
    page.page.set(2);
    expect(page.rows()).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    expect(fixture.nativeElement.querySelector('button[type="submit"]')).toBeNull();
  });

  it('muestra vacío, error y permite reintentar', () => {
    const fixture = TestBed.createComponent(EstadosPage);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/estados').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay estados registrados');
    fixture.componentInstance.retry.next();
    http.expectOne('/api/estados').flush([{ id: 1, nombre: 'Activo', esFinal: false }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Activo');
    fixture.componentInstance.retry.next();
    http.expectOne('/api/estados').flush({}, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No se pudieron consultar los estados');
    TestBed.inject(TestSession).authenticated.set(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No tiene permiso');
  });
});
