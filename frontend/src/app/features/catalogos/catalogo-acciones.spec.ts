import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { Entity } from '../../core/models/prototype';
import { CatalogoAcciones } from './catalogo-acciones';

describe('Acciones de catálogos', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    });
    Object.defineProperty(HTMLDialogElement.prototype, 'showModal', {
      configurable: true,
      value() {},
    });
  });
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  function crear(catalog: Entity = 'juzgados', endpoint = 'juzgados') {
    const fixture = TestBed.createComponent(CatalogoAcciones);
    fixture.componentRef.setInput('catalog', catalog);
    fixture.componentRef.setInput('endpoint', endpoint);
    fixture.componentRef.setInput('registro', { id: 9, nombre: 'Registro real' });
    fixture.detectChanges();
    return fixture;
  }
  for (const [catalog, endpoint] of [
    ['juzgados', 'juzgados'],
    ['oficiales', 'oficiales'],
    ['tipos-juicio', 'tiposJuicio'],
    ['tipos-garantia', 'tiposGarantia'],
  ] as const) {
    for (const rol of [
      'Admin',
      'Asistente',
      'Asesor legal',
      'Gerente de sucursal',
      'Gerencia general',
      'Auditoria',
      'Jefe de operaciones',
    ]) {
      it(`${catalog}: acciones autorizadas para ${rol}`, () => {
        const session = TestBed.inject(TestSession);
        session.profile.set({ ...session.profile(), rol, sucursalId: 1 });
        const fixture = crear(catalog, endpoint);
        const editor = ['Admin', 'Asistente', 'Asesor legal'].includes(rol);
        expect(!!fixture.nativeElement.querySelector('a')).toBe(editor);
        expect(!!fixture.nativeElement.querySelector('button.danger')).toBe(rol === 'Admin');
        if (rol !== 'Admin') {
          fixture.componentInstance.ask();
          fixture.componentInstance.remove();
          TestBed.inject(HttpTestingController).expectNone('/api/' + endpoint + '/9');
        }
      });
    }
  }
  it('confirmar elimina una sola vez y solo anuncia éxito después de la API', () => {
    const fixture = crear();
    const action = fixture.componentInstance;
    const deleted = vi.fn();
    action.deleted.subscribe(deleted);
    action.ask();
    TestBed.inject(HttpTestingController).expectNone('/api/juzgados/9');
    expect(action.message()).toContain('Registro real');
    action.remove();
    action.remove();
    action.ask();
    const request = TestBed.inject(HttpTestingController).expectOne('/api/juzgados/9');
    expect(request.request.method).toBe('DELETE');
    expect(action.busy()).toBe(true);
    expect(deleted).not.toHaveBeenCalled();
    request.flush(null, { status: 204, statusText: 'No Content' });
    expect(deleted).toHaveBeenCalledOnce();
    expect(action.busy()).toBe(false);
  });
  it('cancelar no elimina', () => {
    const action = crear().componentInstance;
    action.ask();
    action.pending.set(false);
    action.remove();
    TestBed.inject(HttpTestingController).expectNone('/api/juzgados/9');
  });
  for (const status of [400, 401, 403, 404, 409, 500]) {
    it(`conserva el registro ante HTTP ${status}`, () => {
      const action = crear().componentInstance;
      const deleted = vi.fn();
      action.deleted.subscribe(deleted);
      action.ask();
      action.remove();
      TestBed.inject(HttpTestingController)
        .expectOne('/api/juzgados/9')
        .flush({}, { status, statusText: 'Error' });
      expect(action.registro().nombre).toBe('Registro real');
      expect(deleted).not.toHaveBeenCalled();
      expect(action.error()).not.toBe('');
      expect(action.busy()).toBe(false);
      if (status === 409) expect(action.error()).toContain('expedientes judiciales');
    });
  }
  it('vista previa Admin no permite eliminar y salir de contexto cancela respuestas', () => {
    const session = TestBed.inject(TestSession);
    session.readOnly.set(true);
    const fixture = crear();
    expect(fixture.nativeElement.querySelector('button.danger')).toBeNull();
    fixture.componentInstance.ask();
    fixture.componentInstance.remove();
    TestBed.inject(HttpTestingController).expectNone('/api/juzgados/9');
  });
});
