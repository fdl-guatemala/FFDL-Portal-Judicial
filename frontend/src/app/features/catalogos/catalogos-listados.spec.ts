import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { JuzgadosPage } from '../juzgados/juzgados-page';
import { OficialesPage } from '../oficiales/oficiales-page';
import { TiposJuicioPage } from '../tipos-juicio/tipos-juicio-page';
import { TiposGarantiaPage } from '../tipos-garantia/tipos-garantia-page';
import { permittedDestination, writeEntity } from '../../core/services/permissions';

type ListaCatalogo = Pick<
  JuzgadosPage,
  'query' | 'page' | 'size' | 'rows' | 'deleted' | 'notice' | 'retry'
>;

describe('Conservación de listados de catálogos', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  for (const [component, endpoint] of [
    [JuzgadosPage, 'juzgados'],
    [OficialesPage, 'oficiales'],
    [TiposJuicioPage, 'tiposJuicio'],
    [TiposGarantiaPage, 'tiposGarantia'],
  ] as const) {
    it(`${endpoint}: conserva búsqueda, tamaño y página al regresar del editor`, () => {
      const fixture = TestBed.createComponent<ListaCatalogo>(component);
      const http = TestBed.inject(HttpTestingController);
      const datos = Array.from({ length: 12 }, (_, i) => ({ id: i + 1, nombre: 'Registro ' + i }));
      fixture.detectChanges();
      http.expectOne('/api/' + endpoint).flush(datos);
      fixture.componentInstance.query.set('Registro');
      fixture.componentInstance.page.set(2);
      fixture.componentInstance.size.set(10);
      fixture.destroy();
      const vuelta = TestBed.createComponent<ListaCatalogo>(component);
      vuelta.detectChanges();
      http.expectOne('/api/' + endpoint).flush(datos);
      expect(vuelta.componentInstance.query()).toBe('Registro');
      expect(vuelta.componentInstance.page()).toBe(2);
      expect(vuelta.componentInstance.size()).toBe(10);
      expect(vuelta.componentInstance.rows()).toHaveLength(2);
      vuelta.componentInstance.retry.next();
      http.expectOne('/api/' + endpoint).flush(datos.slice(0, 3));
      expect(vuelta.componentInstance.page()).toBe(1);
      expect(vuelta.componentInstance.query()).toBe('Registro');
    });
    it(`${endpoint}: refresca solo después de eliminar y ajusta la última página`, () => {
      const fixture = TestBed.createComponent<ListaCatalogo>(component);
      const http = TestBed.inject(HttpTestingController);
      fixture.detectChanges();
      http
        .expectOne('/api/' + endpoint)
        .flush(Array.from({ length: 11 }, (_, i) => ({ id: i + 1, nombre: 'Registro ' + i })));
      fixture.componentInstance.page.set(2);
      fixture.componentInstance.deleted();
      http
        .expectOne('/api/' + endpoint)
        .flush(Array.from({ length: 10 }, (_, i) => ({ id: i + 1, nombre: 'Registro ' + i })));
      expect(fixture.componentInstance.page()).toBe(1);
      expect(fixture.componentInstance.notice()).toContain('eliminado correctamente');
    });
  }
  it('Estados no permite escritura ni destinos de creación o edición para ningún rol', () => {
    const session = TestBed.inject(TestSession);
    for (const rol of [
      'Admin',
      'Asistente',
      'Asesor legal',
      'Gerente de sucursal',
      'Gerencia general',
      'Auditoria',
      'Jefe de operaciones',
    ]) {
      const user = { ...session.profile(), rol, sucursalId: 1 };
      expect(writeEntity(user, 'estados', true)).toBe(false);
      expect(writeEntity(user, 'estados')).toBe(false);
      expect(permittedDestination('/estados/nuevo', user)).toBe(false);
      expect(permittedDestination('/estados/1/editar', user)).toBe(false);
      expect(permittedDestination('/estados', user)).toBe(true);
      expect(permittedDestination('/juzgados/1/editar', user)).toBe(
        ['Admin', 'Asistente', 'Asesor legal'].includes(rol),
      );
    }
  });
});
